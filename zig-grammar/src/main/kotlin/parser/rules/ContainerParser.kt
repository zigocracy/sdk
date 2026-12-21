package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_BRACE = TokenSet.of(TokenKind.RightBrace)
private val COMMA = TokenSet.of(TokenKind.Comma)
private val ERROR_MEMBER_START = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.Identifier,
)

/**
 * Parses an error set type (`error { [///] Name, ... }`).
 */
internal fun ParserState.parseErrorSetType() = node(NodeKind.ErrorSetType) {
	bump() // 'error'
	inBraces {
		repeatUntil(stop = RIGHT_BRACE, syncOn = ERROR_MEMBER_START) {
			if (current() !in ERROR_MEMBER_START) return@repeatUntil
			withBarrier(COMMA) {
				parseErrorSetMember()
			}
			eatOrExpectComma(ERROR_MEMBER_START)
		}
	}
}

private fun ParserState.parseErrorSetMember() = node(NodeKind.ErrorSetMember) {
	while (current() == TokenKind.DocComment) {
		bump()
	}
	expect(TokenKind.Identifier)
}

/**
 * Parses an `opaque` container type (`opaque { ContainerMembers }`).
 */
internal fun ParserState.parseOpaqueType() = node(NodeKind.OpaqueType) {
	bump() // 'opaque'
	inBraces {
		parseContainerMembers(stop = RIGHT_BRACE)
	}
}