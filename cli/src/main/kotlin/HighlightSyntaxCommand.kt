package com.zigocracy.sdk.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.enum
import com.github.ajalt.clikt.parameters.types.path
import com.zigocracy.sdk.cli.syntax_highlight.DarkSyntaxHighlightTheme
import com.zigocracy.sdk.cli.syntax_highlight.HighlightPrinter
import com.zigocracy.sdk.cli.syntax_highlight.LightSyntaxHighlightTheme
import com.zigocracy.sdk.engine.parse.ParseMode
import com.zigocracy.sdk.engine.parse.ParseResult
import com.zigocracy.sdk.engine.parse.collectSyntaxDiagnostics
import com.zigocracy.sdk.engine.parse.parseContent
import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.OsFileSystem
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.zig.syntax.traverseFromRoot
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.walk

internal class HighlightSyntaxCommand : CliktCommand(name = "highlight-syntax") {
	override fun help(context: Context): String =
		"Print Zig and ZON source files with full syntax highlighting like a cat tool."

	private val targets by argument(name = "paths", help = "The Zig or ZON files or directories to highlight")
		.path(mustExist = true, canBeFile = true, canBeDir = true)
		.multiple(required = true)

	private val themeMode by option(
		"--theme",
		help = "Specify terminal visual scheme preference (light or dark)"
	).enum<ThemeMode> { it.name.lowercase() }.default(ThemeMode.Dark)

	enum class ThemeMode { Light, Dark }

	override fun run() {
		val theme = when (themeMode) {
			ThemeMode.Dark -> DarkSyntaxHighlightTheme
			ThemeMode.Light -> LightSyntaxHighlightTheme
		}

		val allowedExtensions = setOf("zig", "zon")
		val files = targets.flatMap { path ->
			try {
				if (path.isDirectory()) {
					path.walk().filter {
						it.isRegularFile() && it.extension in allowedExtensions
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
			echo("No .zig or .zon files found in the provided paths")
			throw ProgramResult(2)
		}

		val vfs = DefaultVfs(OsFileSystem())
		val snapshot = vfs.createSnapshot()
		var hadErrors = false

		for (path in files) {
			if (path.extension !in allowedExtensions) {
				echo("  ✗ Error: Invalid extension '.${path.extension}'. Expected '.zig' or '.zon'")
				hadErrors = true
				continue
			}

			val vfsPath = VfsPath.System.of(path)
			val fileId = vfs.intern(vfsPath)
			when (val result = parseContent(snapshot, fileId, ParseMode.forPath(vfsPath))) {
				is ParseResult.NotFound -> {
					echo("  ✗ Error: File not found '$path'")
					hadErrors = true
				}
				is ParseResult.IsDirectory -> {
					echo("  ✗ Error: Path is a directory '$path'")
					hadErrors = true
				}
				is ParseResult.TooLarge -> {
					echo("  ✗ Error: File '$path' exceeds size limit (${result.sizeBytes} bytes > ${result.maxBytes} bytes)")
					hadErrors = true
				}
				is ParseResult.InvalidUtf8 -> {
					echo("  ✗ Error: File '$path' is not valid UTF-8")
					hadErrors = true
				}
				is ParseResult.IoError -> {
					echo("  ✗ Error: Failed to read file (${result.message})")
					hadErrors = true
				}
				is ParseResult.Ok -> {
					try {
						val content = result.content
						val highlighter = HighlightPrinter(
							terminal = terminal,
							content = content,
							diagnostics = collectSyntaxDiagnostics(content),
							theme = theme
						)

						content.stream.traverseFromRoot(highlighter)
					} catch (e: Exception) {
						val reason = e.localizedMessage ?: e::class.simpleName ?: "Unknown failure"
						echo("  ✗ Failed to analyze file ($reason)")
						hadErrors = true
					}
				}
			}
		}

		if (hadErrors) {
			throw ProgramResult(1)
		}
	}
}