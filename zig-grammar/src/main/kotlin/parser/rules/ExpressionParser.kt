package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val RIGHT_BRACKET = TokenSet.of(TokenKind.RightBracket)
private val BITWISE_OR = TokenSet.of(TokenKind.BitwiseOr)
private val COMMA = TokenSet.of(TokenKind.Comma)
private val SLICE_START_BARRIER = TokenSet.of(TokenKind.Range, TokenKind.RightBracket)
private val SLICE_END_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.RightBracket)
private val ARRAY_LEN_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.RightBracket)
private val ALIGN_EXPR_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.RightParen)

/**
 * Parses an expression, recording a [NodeKind.PlaceholderExpression] if no expression can start
 * at the current token.
 */
internal fun ParserState.parseExpression() {
	parseBinaryExpression(enclosingOp = null)
}

private fun ParserState.parseBinaryExpression(enclosingOp: TokenKind?) {
	val mark = start()
	parsePrefixExpression()

	while (true) {
		val isDoubleAmpersand = isDoubleAmpersand()
		val nextOp = if (isDoubleAmpersand) TokenKind.AndKeyword else current() ?: break
		val nextGroup = PrecedenceGroup.of(nextOp) ?: break

		if (enclosingOp != null && !shouldBindRight(enclosingOp, nextOp, nextGroup)) break

		consumeBinaryOperator(nextOp, isDoubleAmpersand)
		if (nextOp == TokenKind.CatchKeyword && current() == TokenKind.BitwiseOr) {
			parsePayload()
		}

		parseBinaryExpression(enclosingOp = nextOp)
		finish(mark, NodeKind.BinaryExpression)
	}
}

private fun ParserState.isDoubleAmpersand(): Boolean =
	current() == TokenKind.BitwiseAnd &&
		peek(1) == TokenKind.BitwiseAnd &&
		!hasLayoutTriviaBefore(1)

private fun ParserState.shouldBindRight(
	enclosingOp: TokenKind,
	nextOp: TokenKind,
	nextGroup: PrecedenceGroup,
): Boolean {
	val enclosingGroup = PrecedenceGroup.of(enclosingOp) ?: return true
	return when (enclosingGroup.relationTo(nextGroup)) {
		PrecedenceRelation.BindRight -> true
		PrecedenceRelation.BindLeft -> false
		PrecedenceRelation.Unchainable -> {
			reportErrorAtCurrent(DiagnosticCode.ParserError.UnchainableOperator(nextOp))
			false
		}

		PrecedenceRelation.Ambiguous -> {
			reportErrorAtCurrent(DiagnosticCode.ParserError.AmbiguousPrecedence(enclosingOp, nextOp))
			false
		}
	}
}

private fun ParserState.consumeBinaryOperator(op: TokenKind, isDoubleAmpersand: Boolean) {
	if (isDoubleAmpersand) {
		reportErrorOver(DiagnosticCode.ParserError.InvalidLogicalAnd) {
			bump()
			bump()
		}
		return
	}

	val next = peek(1)
	if (next != null && next !in activeBarriers && hasLayoutTriviaBefore(0) != hasLayoutTriviaBefore(1)) {
		reportErrorAtCurrent(DiagnosticCode.ParserError.MismatchedBinaryOperatorWhitespace(op))
	}
	bump()
}

private fun ParserState.parsePayload() = node(NodeKind.Payload) {
	bump() // '|'
	if (current() == TokenKind.BlankIdentifier) {
		bump()
	} else {
		withBarrier(BITWISE_OR) {
			expect(TokenKind.Identifier)
		}
	}
	expect(TokenKind.BitwiseOr)
}

private fun ParserState.parsePrefixExpression() {
	if (current() in PREFIX_EXPR_OPS) {
		node(NodeKind.UnaryExpression) {
			bump()
			parsePrefixExpression()
		}
	} else {
		parseTypeExpression()
	}
}

/**
 * Parses a Zig type expression, recording a [NodeKind.PlaceholderExpression] if no type can start
 * at the current token.
 */
internal fun ParserState.parseTypeExpression() {
	when {
		current() == TokenKind.QuestionMark -> node(NodeKind.OptionalType) {
			bump() // '?'
			parseTypeExpression()
		}

		current() == TokenKind.AnyframeKeyword && peek(1) == TokenKind.SkinnyArrow -> node(NodeKind.AnyframeType) {
			bump() // 'anyframe'
			bump() // '->'
			parseTypeExpression()
		}

		current() == TokenKind.Asterisk || current() == TokenKind.Repeat -> node(NodeKind.PointerType) {
			bump() // '*' or '**'
			parsePointerModifiers()
			parseTypeExpression()
		}

		current() == TokenKind.LeftBracket -> parseBracketType()

		else -> parseErrorUnionExpression()
	}
}

private fun ParserState.parseBracketType() {
	val mark = start()
	bump() // '['

	val isPointer = when (current()) {
		TokenKind.RightBracket -> true
		TokenKind.Colon -> {
			bump() // ':'
			withBarrier(RIGHT_BRACKET) {
				parseExpression()
			}
			true
		}

		TokenKind.Asterisk -> {
			bump() // '*'
			if (eat(TokenKind.Colon)) {
				withBarrier(RIGHT_BRACKET) {
					parseExpression()
				}
			}
			true
		}

		else -> {
			withBarrier(ARRAY_LEN_BARRIER) {
				parseExpression()
			}
			if (eat(TokenKind.Colon)) {
				withBarrier(RIGHT_BRACKET) {
					parseExpression()
				}
			}
			false
		}
	}

	expect(TokenKind.RightBracket)
	if (isPointer) {
		parsePointerModifiers()
	}
	parseTypeExpression()
	finish(mark, if (isPointer) NodeKind.PointerType else NodeKind.ArrayType)
}

private fun ParserState.parsePointerModifiers() {
	while (true) {
		when (current()) {
			TokenKind.AllowzeroKeyword,
			TokenKind.ConstKeyword,
			TokenKind.VolatileKeyword -> bump()

			TokenKind.AlignKeyword -> parseAlignment()
			TokenKind.AddrspaceKeyword -> parseAddrSpace()
			else -> break
		}
	}
}

private fun ParserState.parseAlignment() = node(NodeKind.Alignment) {
	bump() // 'align'
	if (!eat(TokenKind.LeftParen)) {
		expect(TokenKind.LeftParen)
		expect(TokenKind.RightParen)
		return@node
	}

	withBarrier(ALIGN_EXPR_BARRIER) {
		parseExpression()
	}
	if (eat(TokenKind.Colon)) {
		withBarrier(ALIGN_EXPR_BARRIER) {
			parseExpression()
		}
		expect(TokenKind.Colon)
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
	expect(TokenKind.RightParen)
}

private fun ParserState.parseAddrSpace() = node(NodeKind.AddrSpace) {
	bump() // 'addrspace'
	if (!eat(TokenKind.LeftParen)) {
		expect(TokenKind.LeftParen)
		expect(TokenKind.RightParen)
		return@node
	}

	withBarrier(RIGHT_PAREN) {
		parseExpression()
	}
	expect(TokenKind.RightParen)
}

private fun ParserState.parseErrorUnionExpression() {
	val mark = start()
	parseSuffixExpression()

	if (eat(TokenKind.ExclamationMark)) {
		parseTypeExpression()
		finish(mark, NodeKind.ErrorUnionExpression)
	}
}

private fun ParserState.parseSuffixExpression() {
	val mark = start()
	parsePrimaryExpression()

	while (true) {
		when (current()) {
			TokenKind.Dot -> {
				bump() // '.'
				expect(TokenKind.Identifier)
				finish(mark, NodeKind.FieldAccessExpression)
			}

			TokenKind.PtrDereference -> {
				bump() // '.*'
				finish(mark, NodeKind.DereferenceExpression)
			}

			TokenKind.OptionalUnwrap -> {
				bump() // '.?'
				finish(mark, NodeKind.OptionalUnwrapExpression)
			}

			TokenKind.LeftParen -> {
				parseArgumentList()
				finish(mark, NodeKind.CallExpression)
			}

			TokenKind.LeftBracket -> parseIndexOrSliceSuffix(mark)

			else -> break
		}
	}
}

private fun ParserState.parseIndexOrSliceSuffix(mark: SyntaxStreamBuilder.StartMark) {
	bump() // '['
	withBarrier(SLICE_START_BARRIER) {
		parseExpression()
	}

	if (eat(TokenKind.Range)) {
		if (current() != TokenKind.Colon && current() != TokenKind.RightBracket && current() in EXPRESSION_START) {
			withBarrier(SLICE_END_BARRIER) {
				parseExpression()
			}
		}
		if (eat(TokenKind.Colon)) {
			withBarrier(RIGHT_BRACKET) {
				parseExpression()
			}
		}
		expect(TokenKind.RightBracket)
		finish(mark, NodeKind.SliceExpression)
	} else {
		expect(TokenKind.RightBracket)
		finish(mark, NodeKind.IndexExpression)
	}
}

private fun ParserState.parseArgumentList() = node(NodeKind.ArgumentList) {
	if (!eat(TokenKind.LeftParen)) {
		expect(TokenKind.LeftParen)
		expect(TokenKind.RightParen)
		return@node
	}

	repeatUntil(stop = RIGHT_PAREN) {
		if (current() !in EXPRESSION_START) return@repeatUntil
		withBarrier(COMMA) {
			parseExpression()
		}
		if (!eat(TokenKind.Comma) && !atEnd() && current() !in activeBarriers) {
			expect(TokenKind.Comma)
		}
	}
	expect(TokenKind.RightParen)
}

private fun ParserState.parsePrimaryExpression() {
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

		TokenKind.Dot -> node(NodeKind.DotIdentifierExpression) {
			bump() // '.'
			expect(TokenKind.Identifier)
		}

		TokenKind.ErrorKeyword -> node(NodeKind.ErrorAccessExpression) {
			bump() // 'error'
			expect(TokenKind.Dot)
			expect(TokenKind.Identifier)
		}

		TokenKind.UnreachableKeyword -> node(NodeKind.UnreachableExpression) {
			bump()
		}

		TokenKind.AnyframeKeyword -> node(NodeKind.AnyframeType) {
			bump()
		}

		TokenKind.BuiltinIdentifier -> node(NodeKind.BuiltinCallExpression) {
			bump()
			parseArgumentList()
		}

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