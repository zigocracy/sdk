package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val BITWISE_OR = TokenSet.of(TokenKind.BitwiseOr)
private val ALIGN_EXPR_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.RightParen)

/**
 * Parses a capture payload clause (`|ident|` or `|_|`, and optionally `|*ident|` when
 * [allowPointer] is `true`).
 */
internal fun ParserState.parsePayload(allowPointer: Boolean = false) = node(NodeKind.Payload) {
	bump() // '|'
	if (allowPointer) {
		eat(TokenKind.Asterisk)
	}
	if (current() == TokenKind.BlankIdentifier) {
		bump()
	} else {
		withBarrier(BITWISE_OR) {
			expect(TokenKind.Identifier)
		}
	}
	expect(TokenKind.BitwiseOr)
}

/**
 * Parses a label declaration (`name:`) at the start of a block, loop, or switch.
 */
internal fun ParserState.parseLabelDeclaration() = node(NodeKind.LabelDeclaration) {
	bump() // Identifier
	bump() // ':'
}

/**
 * Parses a label reference (`:name`) inside a `break` or `continue` expression.
 */
internal fun ParserState.parseLabelReference() = node(NodeKind.LabelReference) {
	bump() // ':'
	expect(TokenKind.Identifier)
}

/**
 * Returns `true` when the next tokens begin a labeled block (`name: {`).
 */
internal fun ParserState.isLabeledBlockStart(): Boolean =
	current() == TokenKind.Identifier &&
		peek(1) == TokenKind.Colon &&
		peek(2) == TokenKind.LeftBrace

/**
 * Parses an alignment clause (`align(expr)` or bit-aligned `align(expr:bit_offset:host_size)`).
 */
internal fun ParserState.parseAlignment() = node(NodeKind.Alignment) {
	bump() // 'align'
	inParentheses {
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
	}
}

/**
 * Parses an address-space clause (`addrspace(expr)`).
 */
internal fun ParserState.parseAddrSpace() = node(NodeKind.AddrSpace) {
	bump() // 'addrspace'
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
}

/**
 * Parses a link-section clause (`linksection(expr)`).
 */
internal fun ParserState.parseLinkSection() = node(NodeKind.LinkSection) {
	bump() // 'linksection'
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
}

/**
 * Parses a calling-convention clause (`callconv(expr)`).
 */
internal fun ParserState.parseCallConv() = node(NodeKind.CallConv) {
	bump() // 'callconv'
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
}

/**
 * Parses [block] inside `(...)`, emitting synthetic `(` and `)` without running [block] if the
 * opening parenthesis is missing.
 */
internal inline fun ParserState.inParentheses(block: () -> Unit) {
	if (!eat(TokenKind.LeftParen)) {
		expect(TokenKind.LeftParen)
		expect(TokenKind.RightParen)
		return
	}
	block()
	expect(TokenKind.RightParen)
}

/**
 * Consumes a separating `,` in a comma-separated list, or inserts a synthetic `,` when another
 * element in [elementStart] immediately follows without a separator.
 */
internal fun ParserState.eatOrExpectComma(elementStart: TokenSet) {
	if (!eat(TokenKind.Comma) && current() in elementStart) {
		expect(TokenKind.Comma)
	}
}