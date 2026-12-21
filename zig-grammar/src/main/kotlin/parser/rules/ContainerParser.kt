package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_BRACE = TokenSet.of(TokenKind.RightBrace)
private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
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
 * Parses a container type (`[extern | packed] (struct | enum | union | opaque) [(...)] { ... }`).
 */
internal fun ParserState.parseContainerType() {
	val mark = start()
	if (current() in CONTAINER_LAYOUT_KEYWORDS) {
		bump()
	}

	val kind = when (current()) {
		TokenKind.StructKeyword -> {
			bump()
			if (current() == TokenKind.LeftParen) {
				parseBackingType()
			}
			NodeKind.StructType
		}

		TokenKind.EnumKeyword -> {
			bump()
			if (current() == TokenKind.LeftParen) {
				parseBackingType()
			}
			NodeKind.EnumType
		}

		TokenKind.UnionKeyword -> {
			bump()
			if (current() == TokenKind.LeftParen) {
				parseUnionTag()
			}
			NodeKind.UnionType
		}

		TokenKind.OpaqueKeyword -> {
			bump()
			NodeKind.OpaqueType
		}

		else -> {
			reportError(DiagnosticCode.ParserError.ExpectedExpression)
			finish(mark, NodeKind.PlaceholderExpression)
			return
		}
	}

	inBraces {
		parseContainerMembers(stop = RIGHT_BRACE)
	}
	finish(mark, kind)
}

private fun ParserState.parseBackingType() = node(NodeKind.BackingType) {
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
}

private fun ParserState.parseUnionTag() = node(NodeKind.UnionTag) {
	inParentheses {
		if (eat(TokenKind.EnumKeyword)) {
			if (current() == TokenKind.LeftParen) {
				parseBackingType()
			}
		} else {
			withBarrier(RIGHT_PAREN) {
				parseExpression()
			}
		}
	}
}