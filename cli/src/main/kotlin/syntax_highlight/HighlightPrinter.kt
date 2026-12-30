package com.zigocracy.sdk.cli.syntax_highlight

import com.github.ajalt.mordant.terminal.Terminal
import com.zigocracy.sdk.engine.parse.ParsedContent
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.syntax.NodeEvent
import com.zigocracy.sdk.zig.syntax.SyntaxStreamVisitor
import com.zigocracy.sdk.zig.syntax.TokenEvent

internal class HighlightPrinter(
	private val terminal: Terminal,
	private val content: ParsedContent,
	private val diagnostics: List<SyntaxDiagnostic>,
	private val theme: SyntaxHighlightTheme,
) : SyntaxStreamVisitor {
	private var currentTextOffset = 0

	override fun enterNode(index: Int, event: NodeEvent) = true

	override fun visitToken(index: Int, event: TokenEvent) {
		val tokenEnd = currentTextOffset + event.width
		val rawTokenText = content.text.substring(currentTextOffset, tokenEnd)

		val formattedToken = TokenStyleApplier.applyStyles(
			rawText = rawTokenText,
			event = event,
			tokenStartOffset = currentTextOffset,
			diagnostics = diagnostics,
			theme = theme
		)
		terminal.print(formattedToken)

		currentTextOffset = tokenEnd
	}
}