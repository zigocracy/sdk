package com.zigocracy.sdk.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.enum
import com.github.ajalt.clikt.parameters.types.path
import com.zigocracy.sdk.cli.diagnostics.GnuDiagnosticsFormatter
import com.zigocracy.sdk.cli.diagnostics.RichDiagnosticsFormatter
import com.zigocracy.sdk.cli.syntax_highlight.DarkSyntaxHighlightTheme
import com.zigocracy.sdk.cli.syntax_highlight.LightSyntaxHighlightTheme
import com.zigocracy.sdk.engine.parse.ParseMode
import com.zigocracy.sdk.engine.parse.ParseResult
import com.zigocracy.sdk.engine.parse.collectSyntaxDiagnostics
import com.zigocracy.sdk.engine.parse.parseContent
import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.OsFileSystem
import com.zigocracy.sdk.engine.vfs.VfsPath
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.walk

internal class CheckSyntaxCommand : CliktCommand(name = "check-syntax") {
	override fun help(context: Context): String =
		"Check Zig and ZON files for syntax errors and report them."

	private val targets by argument(name = "paths", help = "Files or directories to check (defaults to `.`)")
		.path(mustExist = true, canBeFile = true, canBeDir = true)
		.multiple(default = listOf(Path.of(".")))

	private val lang by option(
		"--lang",
		help = "Language mode: 'auto', 'zig', or 'zon'"
	).enum<LangMode> { it.name.lowercase() }.default(LangMode.Auto)

	enum class LangMode { Auto, Zig, Zon; }

	private val themeMode by option(
		"--theme",
		help = "Specify terminal visual scheme preference (light or dark)"
	).enum<ThemeMode> { it.name.lowercase() }.default(ThemeMode.Dark)

	enum class ThemeMode { Light, Dark; }

	private val errorFormat by option(
		"--error-style",
		help = "Format for reporting syntax errors (e.g., 'gnu', 'rich', 'rich-5')"
	).convert { input ->
		val normalized = input.lowercase().trim()
		when {
			normalized == "gnu" -> ErrorFormat.Gnu
			normalized == "rich" -> ErrorFormat.Rich(3)
			normalized.startsWith("rich-") -> {
				val sizeStr = normalized.removePrefix("rich-")
				val size = sizeStr.toIntOrNull()
					?: fail("Invalid context size '$sizeStr' for rich format. Expected a number.")
				ErrorFormat.Rich(size)
			}

			else -> fail("Unknown error style '$input'. Expected 'gnu', 'rich', or 'rich-N'.")
		}
	}.default(ErrorFormat.Rich(3))

	sealed class ErrorFormat(val contextSize: Int) {
		object Gnu : ErrorFormat(contextSize = 0)
		class Rich(contextSize: Int) : ErrorFormat(contextSize)
	}

	override fun run() {
		val formatter = when (errorFormat) {
			is ErrorFormat.Gnu -> GnuDiagnosticsFormatter
			is ErrorFormat.Rich -> RichDiagnosticsFormatter(errorFormat.contextSize)
		}

		val theme = when (themeMode) {
			ThemeMode.Dark -> DarkSyntaxHighlightTheme
			ThemeMode.Light -> LightSyntaxHighlightTheme
		}

		val directoryExtensions = when (lang) {
			LangMode.Auto -> setOf("zig", "zon")
			LangMode.Zig -> setOf("zig")
			LangMode.Zon -> setOf("zon")
		}

		val files = targets.flatMap { path ->
			try {
				if (path.isDirectory()) {
					path.walk().filter {
						it.isRegularFile() && it.extension in directoryExtensions
					}.toList()
				} else {
					listOf(path)
				}
			} catch (e: java.nio.file.FileSystemException) {
				val reason = when (e) {
					is java.nio.file.AccessDeniedException -> "Access denied"
					is java.nio.file.NoSuchFileException -> "No such file or directory"
					is java.nio.file.FileSystemLoopException -> "Circular file system loop detected"
					else -> "File system error"
				}
				echo("⚠ Warning: Cannot scan path '$path' ($reason)")
				emptyList()
			} catch (e: Exception) {
				val reason = e.localizedMessage ?: e::class.simpleName ?: "Unknown error"
				echo("⚠ Warning: Unexpected failure while scanning '$path' ($reason)")
				emptyList()
			}
		}
			.distinctBy { it.toAbsolutePath().normalize().toString() }

		if (files.isEmpty()) {
			val expected = directoryExtensions.joinToString(" or ") { ".$it" }
			echo("No $expected files found in the provided paths")
			throw ProgramResult(2)
		}

		val allowedExtensions = if (lang == LangMode.Auto) setOf("zig", "zon") else null
		val vfs = DefaultVfs(OsFileSystem())
		val snapshot = vfs.createSnapshot()
		var totalErrors = 0

		for (path in files) {
			if (allowedExtensions != null && path.extension !in allowedExtensions) {
				echo("  ✗ Error: Invalid extension '.${path.extension}'. Expected '.zig' or '.zon' (or pass --lang zig|zon)")
				totalErrors++
				continue
			}

			val vfsPath = VfsPath.System.of(path)
			val fileId = vfs.intern(vfsPath)
			val mode = when (lang) {
				LangMode.Auto -> ParseMode.forPath(vfsPath)
				LangMode.Zon -> ParseMode.Zon
				LangMode.Zig -> ParseMode.Zig
			}

			when (val result = parseContent(snapshot, fileId, mode)) {
				is ParseResult.NotFound -> {
					echo("  ✗ Error: File not found '$path'")
					totalErrors++
				}

				is ParseResult.IsDirectory -> {
					echo("  ✗ Error: Path is a directory '$path'")
					totalErrors++
				}

				is ParseResult.TooLarge -> {
					echo("  ✗ Error: File '$path' exceeds size limit (${result.sizeBytes} bytes > ${result.maxBytes} bytes)")
					totalErrors++
				}

				is ParseResult.InvalidUtf8 -> {
					echo("  ✗ Error: File '$path' is not valid UTF-8")
					totalErrors++
				}

				is ParseResult.IoError -> {
					echo("  ✗ Error: Failed to read file (${result.message})")
					totalErrors++
				}

				is ParseResult.Ok -> {
					try {
						val content = result.content
						val diagnostics = collectSyntaxDiagnostics(content)
						if (diagnostics.isNotEmpty()) {
							totalErrors += diagnostics.size
							formatter.report(terminal, path, content, diagnostics, theme)
						}
					} catch (e: Exception) {
						val reason = e.localizedMessage ?: e::class.simpleName ?: "Unknown failure"
						echo("  ✗ Failed to analyze file '$path' ($reason)")
						totalErrors++
					}
				}
			}
		}

		if (totalErrors > 0) {
			echo("Found $totalErrors errors.")
			throw ProgramResult(1)
		} else {
			echo("All files are syntactically correct!")
		}
	}
}