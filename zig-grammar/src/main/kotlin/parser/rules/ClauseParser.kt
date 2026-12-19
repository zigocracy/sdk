package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val BITWISE_OR = TokenSet.of(TokenKind.BitwiseOr)
private val ALIGN_EXPR_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.RightParen)

/**
 * Parses a capture payload clause (`|ident|` or `|_|`).
 */
internal fun ParserState.parsePayload() = node(NodeKind.Payload) {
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
 * element follows before EOF or an active barrier.
 */
internal fun ParserState.eatOrExpectComma() {
	if (!eat(TokenKind.Comma) && !atEnd() && current() !in activeBarriers) {
		expect(TokenKind.Comma)
	}
}