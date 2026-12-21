package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind

private val BLOCK_END = TokenSet.of(TokenKind.RightBrace)
private val SEMICOLON = TokenSet.of(TokenKind.Semicolon)
private val ASSIGN_LHS_BARRIER = ASSIGN_OPS + TokenSet.of(TokenKind.Comma)

/**
 * Parses a brace-delimited block of statements (`[label:] { Statement* }`).
 *
 * When [allowLabel] is `false`, a leading `label:` is not consumed.
 */
internal fun ParserState.parseBlock(allowLabel: Boolean = true) {
	val mark = start()
	if (allowLabel && current() == TokenKind.Identifier && peek(1) == TokenKind.Colon) {
		parseLabelDeclaration()
	}
	finishBlock(mark)
}

/**
 * Finishes a [NodeKind.Block] after an optional [NodeKind.LabelDeclaration] has been parsed at [mark].
 */
internal fun ParserState.finishBlock(mark: SyntaxStreamBuilder.StartMark) {
	inBraces {
		repeatUntil(stop = BLOCK_END, syncOn = STATEMENT_SYNC) {
			parseStatement(blockLevel = true)
		}
	}
	finish(mark, NodeKind.Block)
}

/**
 * Parses a statement.
 *
 * When [blockLevel] is `true`, block-only statements (`const`/`var` declarations, destructuring
 * bindings, `defer`, `errdefer`) are enabled.
 */
internal fun ParserState.parseStatement(blockLevel: Boolean = false) {
	when {
		blockLevel && current() in VAR_KEYWORDS -> parseVarDeclOrDestructuring()
		blockLevel && current() == TokenKind.DeferKeyword -> parseDeferStatement()
		blockLevel && current() == TokenKind.ErrdeferKeyword -> parseErrdeferStatement()
		current() == TokenKind.IfKeyword -> parseIf(BranchMode.Statement)
		current() == TokenKind.WhileKeyword -> parseWhile(BranchMode.Statement)
		current() == TokenKind.ForKeyword -> parseFor(BranchMode.Statement)
		current() == TokenKind.SwitchKeyword -> parseSwitch()
		current() == TokenKind.InlineKeyword -> parseInlineLoop(BranchMode.Statement)
		isLabeledStart() -> parseLabeled(BranchMode.Statement)
		current() == TokenKind.ComptimeKeyword -> parseComptimeStatement(blockLevel)
		current() == TokenKind.NosuspendKeyword -> parseNosuspendStatement()
		current() == TokenKind.SuspendKeyword -> parseSuspendStatement()
		current() == TokenKind.LeftBrace -> parseBlock()
		!blockLevel || current() in EXPRESSION_START -> parseExpressionStatement(allowVarBindings = blockLevel)
	}
}

private fun ParserState.parseComptimeStatement(allowVarDecl: Boolean = true) {
	val mark = start()
	bump() // 'comptime'
	when {
		isBlockStart() -> {
			parseBlock()
			finish(mark, NodeKind.ComptimeExpression)
		}

		allowVarDecl && current() in VAR_KEYWORDS -> parseVarDeclOrDestructuring(comptimeMark = mark)

		else -> {
			withBarrier(SEMICOLON) {
				parseAssignExpression(allowVarBindings = allowVarDecl)
			}
			finish(mark, NodeKind.ComptimeExpression)
			expect(TokenKind.Semicolon)
			finish(mark, NodeKind.ExpressionStatement)
		}
	}
}

private fun ParserState.parseNosuspendStatement() {
	val mark = start()
	bump() // 'nosuspend'
	if (isBlockStart()) {
		parseBlock()
		finish(mark, NodeKind.NosuspendExpression)
	} else {
		withBarrier(SEMICOLON) {
			parseAssignExpression()
		}
		finish(mark, NodeKind.NosuspendExpression)
		expect(TokenKind.Semicolon)
		finish(mark, NodeKind.ExpressionStatement)
	}
}

private fun ParserState.parseSuspendStatement() = node(NodeKind.SuspendStatement) {
	bump() // 'suspend'
	parseBlockOrAssignStatement()
}

private fun ParserState.parseDeferStatement() = node(NodeKind.DeferStatement) {
	bump() // 'defer'
	parseBlockOrAssignStatement()
}

private fun ParserState.parseErrdeferStatement() = node(NodeKind.ErrdeferStatement) {
	bump() // 'errdefer'
	if (current() == TokenKind.BitwiseOr) {
		parsePayload()
	}
	parseBlockOrAssignStatement()
}

private fun ParserState.parseExpressionStatement(allowVarBindings: Boolean = false) =
	node(NodeKind.ExpressionStatement) {
		withBarrier(SEMICOLON) {
			parseAssignExpression(allowVarBindings = allowVarBindings)
		}
		expect(TokenKind.Semicolon)
	}

internal fun ParserState.isBlockStart(): Boolean =
	current() == TokenKind.LeftBrace || isLabeledBlockStart()

private fun ParserState.parseBlockOrAssignStatement() {
	if (isBlockStart()) {
		parseBlock()
	} else {
		withBarrier(SEMICOLON) {
			parseAssignExpression()
		}
		expect(TokenKind.Semicolon)
	}
}

/**
 * Parses an expression, single assignment (`lhs = rhs`, `lhs += rhs`, ...), or when
 * [allowDestructuring] is `true`, a comma-separated destructuring assignment.
 */
internal fun ParserState.parseAssignExpression(
	allowDestructuring: Boolean = true,
	allowVarBindings: Boolean = false,
) {
	val mark = start()
	withBarrier(if (allowDestructuring) ASSIGN_LHS_BARRIER else ASSIGN_OPS) {
		parseExpression()
	}
	if (allowDestructuring && current() == TokenKind.Comma) {
		finishDestructuring(mark, allowVarBindings)
	} else if (current() in ASSIGN_OPS) {
		bump()
		parseExpression()
		finish(mark, NodeKind.Assignment)
	}
}

private fun ParserState.parseVarDeclOrDestructuring(
	comptimeMark: SyntaxStreamBuilder.StartMark? = null,
) {
	val bodyMark = start()
	val outerMark = comptimeMark ?: bodyMark
	parseVarHeader()
	if (current() == TokenKind.Comma) {
		finish(bodyMark, NodeKind.VarBinding)
		withBarrier(SEMICOLON) {
			finishDestructuring(bodyMark, allowVarBindings = true)
		}
		if (comptimeMark != null) {
			finish(comptimeMark, NodeKind.ComptimeExpression)
		}
		expect(TokenKind.Semicolon)
		finish(outerMark, NodeKind.ExpressionStatement)
	} else {
		finishVarDeclaration(outerMark)
	}
}

private fun ParserState.finishDestructuring(
	mark: SyntaxStreamBuilder.StartMark,
	allowVarBindings: Boolean,
) {
	while (eat(TokenKind.Comma)) {
		withBarrier(ASSIGN_LHS_BARRIER) {
			parseDestructuringTarget(allowVarBindings)
		}
	}
	expectDestructuringAssign()
	parseExpression()
	finish(mark, NodeKind.DestructuringAssignment)
}

private fun ParserState.parseDestructuringTarget(allowVarBindings: Boolean) {
	if (allowVarBindings && current() in VAR_KEYWORDS) {
		node(NodeKind.VarBinding) {
			parseVarHeader()
		}
	} else {
		parseExpression()
	}
}

private fun ParserState.expectDestructuringAssign() {
	val op = current()
	if (op != null && op in COMPOUND_ASSIGN_OPS) {
		reportErrorAtCurrent(DiagnosticCode.ParserError.CompoundDestructuringAssignment(op))
		bump()
	} else {
		expect(TokenKind.Assign)
	}
}