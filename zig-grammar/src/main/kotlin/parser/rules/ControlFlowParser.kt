package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind

private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val RIGHT_BRACE = TokenSet.of(TokenKind.RightBrace)
private val FOR_ITEM_BARRIER = TokenSet.of(TokenKind.Comma, TokenKind.RightParen)
private val RANGE_BARRIER = TokenSet.of(TokenKind.Range)
private val ELLIPSIS_BARRIER = TokenSet.of(TokenKind.Ellipsis)
private val SWITCH_PRONG_START = EXPRESSION_START + TokenSet.of(TokenKind.ElseKeyword)
private val SWITCH_PRONG_BARRIER = TokenSet.of(TokenKind.Comma, TokenKind.RightBrace)
private val SWITCH_CASE_BARRIER = SWITCH_PRONG_BARRIER + TokenSet.of(TokenKind.FatArrow)
private val LABELED_LOOP_TARGETS = TokenSet.of(
	TokenKind.InlineKeyword,
	TokenKind.WhileKeyword,
	TokenKind.ForKeyword,
)
private val LABELED_TARGETS = LABELED_LOOP_TARGETS + TokenSet.of(
	TokenKind.LeftBrace,
	TokenKind.SwitchKeyword,
)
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
	parseControlExpression()
	if (current() == TokenKind.BitwiseOr) {
		parsePayload(allowPointer = true)
	}
	parseBranchWithOptionalElse(mode)
}

/**
 * Returns `true` when the next tokens begin a labeled block, loop, or `switch`
 * (`name: {`, `name: while`, `name: switch`, ...).
 */
internal fun ParserState.isLabeledStart(): Boolean =
	current() == TokenKind.Identifier && peek(1) == TokenKind.Colon && peek(2) in LABELED_TARGETS

/**
 * Returns `true` when the next tokens begin a labeled loop (`name: while`, `name: inline while`, ...).
 */
internal fun ParserState.isLabeledLoopStart(): Boolean =
	current() == TokenKind.Identifier && peek(1) == TokenKind.Colon && peek(2) in LABELED_LOOP_TARGETS

/**
 * Parses a labeled block or control-flow construct starting with `name:` in [mode].
 */
internal fun ParserState.parseLabeled(mode: BranchMode) {
	val mark = start()
	parseLabelDeclaration()
	when (current()) {
		TokenKind.LeftBrace -> finishBlock(mark)
		TokenKind.InlineKeyword -> finishInlineLoop(mark, mode)
		TokenKind.WhileKeyword -> finishWhile(mark, mode)
		TokenKind.ForKeyword -> finishFor(mark, mode)
		TokenKind.SwitchKeyword -> finishSwitch(mark)
		else -> Unit
	}
}

/**
 * Parses an `inline` loop (`inline while ...` or `inline for ...`) in [mode].
 */
internal fun ParserState.parseInlineLoop(mode: BranchMode) {
	val mark = start()
	finishInlineLoop(mark, mode)
}

/**
 * Parses a `while` loop (`while (cond) [|*x|] [: (step)] body [else [|e|] body]`) in [mode].
 */
internal fun ParserState.parseWhile(mode: BranchMode) {
	val mark = start()
	finishWhile(mark, mode)
}

/**
 * Parses a `for` loop (`for (inputs...) |captures...| body [else body]`) in [mode].
 */
internal fun ParserState.parseFor(mode: BranchMode) {
	val mark = start()
	finishFor(mark, mode)
}

/**
 * Parses a `switch` expression (`switch (target) { prongs... }`).
 */
internal fun ParserState.parseSwitch() {
	val mark = start()
	finishSwitch(mark)
}

private fun ParserState.finishInlineLoop(mark: SyntaxStreamBuilder.StartMark, mode: BranchMode) {
	bump() // 'inline'
	when (current()) {
		TokenKind.WhileKeyword -> finishWhile(mark, mode)
		TokenKind.ForKeyword -> finishFor(mark, mode)
		else -> {
			reportError(DiagnosticCode.ParserError.ExpectedExpression)
			finish(mark, NodeKind.PlaceholderExpression)
		}
	}
}

private fun ParserState.finishWhile(mark: SyntaxStreamBuilder.StartMark, mode: BranchMode) {
	bump() // 'while'
	parseControlExpression()
	if (current() == TokenKind.BitwiseOr) {
		parsePayload(allowPointer = true)
	}
	if (current() == TokenKind.Colon) {
		parseContinueClause()
	}
	parseBranchWithOptionalElse(mode)
	finish(mark, NodeKind.WhileExpression)
}

private fun ParserState.finishFor(mark: SyntaxStreamBuilder.StartMark, mode: BranchMode) {
	bump() // 'for'
	parseForInputs()
	parsePayload(allowPointer = true, allowMultiple = true)
	parseBranchWithOptionalElse(mode, allowElsePayload = false)
	finish(mark, NodeKind.ForExpression)
}

private fun ParserState.finishSwitch(mark: SyntaxStreamBuilder.StartMark) {
	bump() // 'switch'
	parseControlExpression()
	inBraces {
		repeatUntil(stop = RIGHT_BRACE, syncOn = SWITCH_PRONG_START) {
			if (current() !in SWITCH_PRONG_START) return@repeatUntil
			withBarrier(SWITCH_PRONG_BARRIER) {
				parseSwitchProng()
			}
			eatOrExpectComma(SWITCH_PRONG_START)
		}
	}
	finish(mark, NodeKind.SwitchExpression)
}

private fun ParserState.parseSwitchProng() = node(NodeKind.SwitchProng) {
	eat(TokenKind.InlineKeyword)
	parseSwitchCases()
	expect(TokenKind.FatArrow)
	if (current() == TokenKind.BitwiseOr) {
		parsePayload(allowPointer = true, allowMultiple = true)
	}
	parseAssignExpression(allowDestructuring = false)
}

private fun ParserState.parseSwitchCases() {
	if (eat(TokenKind.ElseKeyword)) return
	do {
		withBarrier(SWITCH_CASE_BARRIER) {
			parseSwitchItem()
		}
	} while (eat(TokenKind.Comma) && current() in EXPRESSION_START)
}

private fun ParserState.parseSwitchItem() {
	val mark = start()
	withBarrier(ELLIPSIS_BARRIER) {
		parseExpression()
	}
	if (eat(TokenKind.Ellipsis)) {
		parseExpression()
		finish(mark, NodeKind.SwitchRange)
	}
}

private fun ParserState.parseForInputs() {
	if (eat(TokenKind.LeftParen)) {
		if (current() == TokenKind.RightParen) {
			emitPlaceholder(NodeKind.PlaceholderExpression, DiagnosticCode.ParserError.ExpectedExpression)
		} else {
			repeatUntil(stop = RIGHT_PAREN, syncOn = EXPRESSION_START) {
				if (current() !in EXPRESSION_START) return@repeatUntil
				withBarrier(FOR_ITEM_BARRIER) {
					parseForItem { parseExpression() }
				}
				eatOrExpectComma(EXPRESSION_START)
			}
		}
		expect(TokenKind.RightParen)
	} else {
		expect(TokenKind.LeftParen)
		if (current() in EXPRESSION_START && current() != TokenKind.LeftBrace) {
			withBarrier(CONDITION_BARRIER) {
				parseForItem(allowBraceEnd = false) { parseTypeExpression() }
			}
		}
		expect(TokenKind.RightParen)
	}
}

private inline fun ParserState.parseForItem(
	allowBraceEnd: Boolean = true,
	parseBound: () -> Unit,
) {
	val mark = start()
	withBarrier(RANGE_BARRIER) {
		parseBound()
	}
	if (eat(TokenKind.Range)) {
		if (current() in EXPRESSION_START && (allowBraceEnd || current() != TokenKind.LeftBrace)) {
			parseBound()
		}
		finish(mark, NodeKind.ForRange)
	}
}

private fun ParserState.parseContinueClause() = node(NodeKind.ContinueClause) {
	bump() // ':'
	inParentheses {
		withBarrier(RIGHT_PAREN) {
			parseAssignExpression()
		}
	}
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
				parseAssignExpression(allowDestructuring = false)
			}
			eatElseClause(allowElsePayload) {
				parseAssignExpression(allowDestructuring = false)
			}
		}

		BranchMode.TypeExpression -> {
			withBarrier(ELSE_BARRIER) {
				parseTypeExpression()
			}
			eatElseClause(allowElsePayload) { parseTypeExpression() }
		}
	}
}

@IgnorableReturnValue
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

private fun ParserState.parseControlExpression() {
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