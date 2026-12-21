package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val CONDITION_BARRIER = TokenSet.of(
	TokenKind.RightParen,
	TokenKind.LeftBrace,
	TokenKind.BitwiseOr,
)
private val STATEMENT_BRANCH_BARRIER = TokenSet.of(
	TokenKind.Semicolon,
	TokenKind.ElseKeyword,
)
private val ELSE_BARRIER = TokenSet.of(TokenKind.ElseKeyword)

/**
 * Selects how the body and `else` branch of a control-flow construct (`if`, `while`, `for`) are
 * parsed depending on its syntactic position.
 */
internal enum class BranchMode {
	Statement,
	Expression,
	TypeExpression,
}

/**
 * Parses an `if` construct (`if (cond) [|*x|] body [else [|e|] body]`) in [mode].
 */
internal fun ParserState.parseIf(mode: BranchMode) = node(NodeKind.IfExpression) {
	bump() // 'if'
	parseCondition()
	if (current() == TokenKind.BitwiseOr) {
		parsePayload(allowPointer = true)
	}
	parseBranchWithOptionalElse(mode)
}

private fun ParserState.parseBranchWithOptionalElse(
	mode: BranchMode,
	allowElsePayload: Boolean = true,
) {
	when (mode) {
		BranchMode.Statement -> if (isBlockStart()) {
			parseBlock()
			eatElseClause(allowElsePayload) { parseStatement() }
		} else {
			val thenMark = start()
			withBarrier(STATEMENT_BRANCH_BARRIER) {
				parseAssignExpression()
			}
			if (!eatElseClause(allowElsePayload) { parseStatement() }) {
				expect(TokenKind.Semicolon)
				finish(thenMark, NodeKind.ExpressionStatement)
			}
		}

		BranchMode.Expression -> {
			withBarrier(ELSE_BARRIER) {
				parseExpression()
			}
			eatElseClause(allowElsePayload) { parseExpression() }
		}

		BranchMode.TypeExpression -> {
			withBarrier(ELSE_BARRIER) {
				parseTypeExpression()
			}
			eatElseClause(allowElsePayload) { parseTypeExpression() }
		}
	}
}

private inline fun ParserState.eatElseClause(
	allowPayload: Boolean,
	parseBody: () -> Unit,
): Boolean {
	if (!eat(TokenKind.ElseKeyword)) return false
	if (allowPayload && current() == TokenKind.BitwiseOr) {
		parsePayload()
	}
	parseBody()
	return true
}

private fun ParserState.parseCondition() {
	if (eat(TokenKind.LeftParen)) {
		withBarrier(RIGHT_PAREN) {
			parseExpression()
		}
		expect(TokenKind.RightParen)
	} else {
		expect(TokenKind.LeftParen)
		if (current() in EXPRESSION_START && current() != TokenKind.LeftBrace) {
			withBarrier(CONDITION_BARRIER) {
				parseExpression(allowInitializer = false)
			}
		}
		expect(TokenKind.RightParen)
	}
}