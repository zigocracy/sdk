package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)

/**
 * Parses an expression, recording a [NodeKind.PlaceholderExpression] if no expression can start
 * at the current token.
 */
internal fun ParserState.parseExpression() {
	when (current()) {
		TokenKind.Identifier, TokenKind.BlankIdentifier -> node(NodeKind.IdentifierExpression) {
			bump()
		}

		TokenKind.IntegerLiteral,
		TokenKind.FloatLiteral,
		TokenKind.CharLiteral,
		TokenKind.StringLiteral -> node(NodeKind.LiteralExpression) {
			bump()
		}

		TokenKind.MultilineStringPart -> node(NodeKind.LiteralExpression) {
			while (current() == TokenKind.MultilineStringPart) {
				bump()
			}
		}

		TokenKind.LeftParen -> parseGroupedExpression()

		else -> emitPlaceholder(
			NodeKind.PlaceholderExpression,
			DiagnosticCode.ParserError.ExpectedExpression,
		)
	}
}

private fun ParserState.parseGroupedExpression() = node(NodeKind.GroupedExpression) {
	bump() // '('
	withBarrier(RIGHT_PAREN) {
		parseExpression()
	}
	expect(TokenKind.RightParen)
}