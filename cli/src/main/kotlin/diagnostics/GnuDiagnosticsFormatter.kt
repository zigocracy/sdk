package com.zigocracy.sdk.cli.diagnostics

import com.github.ajalt.mordant.terminal.Terminal
import com.zigocracy.sdk.cli.syntax_highlight.SyntaxHighlightTheme
import com.zigocracy.sdk.engine.parse.ParsedContent
import com.zigocracy.sdk.zig.ZigVersion
import com.zigocracy.sdk.zig.diagnostics.EnglishDiagnosticLocalizer
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.text.LineMap
import java.nio.file.Path

internal object GnuDiagnosticsFormatter : DiagnosticsFormatter {

	override fun report(
		terminal: Terminal,
		path: Path,
		content: ParsedContent,
		diagnostics: List<SyntaxDiagnostic>,
		theme: SyntaxHighlightTheme,
	) {
		val printer = GnuStreamPrinter(terminal, path, content, diagnostics, theme)
		printer.printAll()
	}
}

internal class GnuStreamPrinter(
	terminal: Terminal,
	path: Path,
	content: ParsedContent,
	diagnostics: List<SyntaxDiagnostic>,
	theme: SyntaxHighlightTheme,
) : BaseDiagnosticsPrinter(terminal, path, content, diagnostics, theme) {

	override fun onDiagnosticFound(diagnostic: SyntaxDiagnostic, coordinates: LineMap.Coordinates) {
		val severity = buildSeverity(diagnostic.code)
		// TODO: Pass the active project ZigVersion instead of LATEST_STABLE.
		val presentation = EnglishDiagnosticLocalizer.localize(diagnostic.code, ZigVersion.LATEST_STABLE)

		terminal.println("$path:${coordinates.line}:${coordinates.column}: $severity: ${presentation.message}")
		terminal.println(buildSourceLine(lineIndex = coordinates.line - 1))
		buildNote(presentation.note)?.let { note ->
			terminal.println(note)
		}
		buildHelp(presentation.help)?.let { help ->
			terminal.println(help)
		}
	}
}