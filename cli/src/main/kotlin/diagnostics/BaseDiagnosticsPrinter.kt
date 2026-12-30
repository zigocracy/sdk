package com.zigocracy.sdk.cli.diagnostics

import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.rendering.TextStyles.reset
import com.github.ajalt.mordant.terminal.Terminal
import com.zigocracy.sdk.cli.syntax_highlight.SyntaxHighlightTheme
import com.zigocracy.sdk.cli.syntax_highlight.TokenStyleApplier
import com.zigocracy.sdk.engine.parse.ParsedContent
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.DiagnosticSeverity
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.syntax.TokenEvent
import com.zigocracy.sdk.zig.text.LineMap
import java.nio.file.Path

internal abstract class BaseDiagnosticsPrinter(
	protected val terminal: Terminal,
	protected val path: Path,
	protected val content: ParsedContent,
	protected val diagnostics: List<SyntaxDiagnostic>,
	protected val theme: SyntaxHighlightTheme,
) {
	fun printAll() {
		val lineMap = content.lineMap
		for (diag in diagnostics) {
			val coordinates = lineMap.getCoordinates(diag.startOffset)
			onDiagnosticFound(diag, coordinates)
			terminal.println()
		}
	}

	protected abstract fun onDiagnosticFound(diagnostic: SyntaxDiagnostic, coordinates: LineMap.Coordinates)

	protected fun buildSeverity(diagnosticCode: DiagnosticCode): String {
		val (style, text) = when (diagnosticCode.severity) {
			DiagnosticSeverity.Error -> (red + bold) to "error"
			DiagnosticSeverity.Warning -> (yellow + bold) to "warning"
		}
		return style(text)
	}

	protected fun buildNote(noteContent: String?): String? {
		if (noteContent == null) return null
		val notePrefix = (cyan + bold)("note")
		return "$notePrefix: $noteContent"
	}

	protected fun buildHelp(helpContent: String?): String? {
		if (helpContent == null) return null
		val helpPrefix = (green + bold)("help")
		return "$helpPrefix: $helpContent"
	}

	protected fun buildSourceLine(lineIndex: Int): String {
		val lineMap = content.lineMap
		val lineRange = lineMap.getLineRange(lineIndex)
		val events = content.stream.events
		var trackerOffset = 0

		return buildString {
			for (index in events.indices) {
				val event = events[index]
				if (event is TokenEvent) {
					val tokenEnd = trackerOffset + event.width

					if (tokenEnd > lineRange.first && trackerOffset <= lineRange.last) {
						val rawTokenText =
							content.text
								.substring(trackerOffset, tokenEnd)
								.replace("\n", "")
								.replace("\r", "")

						val formattedToken = TokenStyleApplier.applyStyles(
							rawText = rawTokenText,
							event = event,
							tokenStartOffset = trackerOffset,
							diagnostics = diagnostics,
							theme = theme
						)
						append(formattedToken)
					}

					trackerOffset = tokenEnd
					if (trackerOffset > lineRange.last) break
				}
			}
			append(reset(" "))
		}
	}
}