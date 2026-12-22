package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val RIGHT_BRACKET = TokenSet.of(TokenKind.RightBracket)
private val LEFT_BRACKET = TokenSet.of(TokenKind.LeftBracket)
private val LEFT_PAREN = TokenSet.of(TokenKind.LeftParen)
private val COMMA = TokenSet.of(TokenKind.Comma)
private val COLON_OR_RIGHT_PAREN = TokenSet.of(TokenKind.Colon, TokenKind.RightParen)
private val ASM_CLOBBER_BARRIER = RIGHT_PAREN + COMMA
private val ASM_OPERAND_BARRIER = COLON_OR_RIGHT_PAREN + COMMA
private val ASM_SYMBOL_BARRIER = TokenSet.of(TokenKind.StringLiteral, TokenKind.LeftParen) + ASM_OPERAND_BARRIER

/**
 * Parses an inline assembly expression (`asm [volatile] (template [: outputs [: inputs [: clobbers]]])`).
 */
internal fun ParserState.parseAsmExpression() = node(NodeKind.AsmExpression) {
	bump() // 'asm'
	eat(TokenKind.VolatileKeyword)
	inParentheses {
		withBarrier(COLON_OR_RIGHT_PAREN) {
			parseExpression()
		}
		if (!eat(TokenKind.Colon)) return@inParentheses
		parseAsmOperandList { parseAsmOutput() }

		if (!eat(TokenKind.Colon)) return@inParentheses
		parseAsmOperandList { parseAsmInput() }

		if (current() == TokenKind.Colon) {
			parseAsmClobbers()
		}
	}
}

private inline fun ParserState.parseAsmOperandList(parseOperand: () -> Unit) {
	repeatUntil(stop = COLON_OR_RIGHT_PAREN, syncOn = LEFT_BRACKET) {
		if (current() != TokenKind.LeftBracket) return@repeatUntil
		withBarrier(ASM_OPERAND_BARRIER) {
			parseOperand()
		}
		eatOrExpectComma(LEFT_BRACKET)
	}
}

private fun ParserState.parseAsmOutput() = node(NodeKind.AsmOutput) {
	parseAsmOperandHeader()
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			if (eat(TokenKind.SkinnyArrow)) {
				parseTypeExpression()
			} else {
				expect(TokenKind.Identifier)
			}
		}
	}
}

private fun ParserState.parseAsmInput() = node(NodeKind.AsmInput) {
	parseAsmOperandHeader()
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
	}
}

private fun ParserState.parseAsmOperandHeader() {
	withBarrier(ASM_SYMBOL_BARRIER) {
		inBrackets {
			withBarrier(RIGHT_BRACKET) {
				if (current() == TokenKind.BlankIdentifier) {
					bump()
				} else {
					expect(TokenKind.Identifier)
				}
			}
		}
	}
	withBarrier(LEFT_PAREN) {
		expect(TokenKind.StringLiteral)
	}
}

private fun ParserState.parseAsmClobbers() = node(NodeKind.AsmClobbers) {
	bump() // ':'
	do {
		withBarrier(ASM_CLOBBER_BARRIER) {
			parseExpression()
		}
	} while (eat(TokenKind.Comma) && current() in EXPRESSION_START)
}