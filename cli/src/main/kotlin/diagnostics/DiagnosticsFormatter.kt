package com.zigocracy.sdk.cli.diagnostics

import com.github.ajalt.mordant.terminal.Terminal
import com.zigocracy.sdk.cli.syntax_highlight.SyntaxHighlightTheme
import com.zigocracy.sdk.engine.parse.ParsedContent
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import java.nio.file.Path

internal interface DiagnosticsFormatter {
	fun report(
		terminal: Terminal,
		path: Path,
		content: ParsedContent,
		diagnostics: List<SyntaxDiagnostic>,
		theme: SyntaxHighlightTheme,
	)
}