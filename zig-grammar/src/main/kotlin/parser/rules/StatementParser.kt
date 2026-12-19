package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val BLOCK_END = TokenSet.of(TokenKind.RightBrace)
private val SEMICOLON = TokenSet.of(TokenKind.Semicolon)

/**
 * Parses a brace-delimited block of statements (`{ Statement* }`).
 */
internal fun ParserState.parseBlock() = node(NodeKind.Block) {
	bump() // '{'
	repeatUntil(stop = BLOCK_END, syncOn = STATEMENT_SYNC) {
		parseBlockStatement()
	}
	expect(TokenKind.RightBrace)
}

private fun ParserState.parseAssignExpression() {
	val mark = start()
	withBarrier(ASSIGN_OPS) {
		parseExpression()
	}
	if (current() in ASSIGN_OPS) {
		bump()
		parseExpression()
		finish(mark, NodeKind.Assignment)
	}
}

private fun ParserState.parseBlockStatement() {
	when (current()) {
		TokenKind.ConstKeyword, TokenKind.VarKeyword -> parseLocalVarDeclaration()
		TokenKind.LeftBrace -> parseBlock()
		in EXPRESSION_START -> node(NodeKind.ExpressionStatement) {
			withBarrier(SEMICOLON) {
				parseAssignExpression()
			}
			expect(TokenKind.Semicolon)
		}

		else -> return
	}
}