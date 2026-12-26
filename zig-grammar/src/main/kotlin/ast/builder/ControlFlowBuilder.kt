package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.ZigBlank
import com.zigocracy.sdk.zig.ast.ZigBlock
import com.zigocracy.sdk.zig.ast.ZigCapture
import com.zigocracy.sdk.zig.ast.ZigControlFlow
import com.zigocracy.sdk.zig.ast.ZigExpression
import com.zigocracy.sdk.zig.ast.ZigForInput
import com.zigocracy.sdk.zig.ast.ZigIdentifier
import com.zigocracy.sdk.zig.ast.ZigName
import com.zigocracy.sdk.zig.ast.ZigStatement
import com.zigocracy.sdk.zig.ast.ZigSwitchCases
import com.zigocracy.sdk.zig.ast.ZigSwitchItem
import com.zigocracy.sdk.zig.ast.ZigSwitchProng
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxChildCursor
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.CodeUnits

internal fun ZigAstBuilder.buildBlock(ref: SyntaxRef): ZigBlock {
	var label: ZigName? = null
	val statements = mutableListOf<ZigStatement>()
	val cursor = index.significantChildrenOf(ref)

	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.nodeKind(child)) {
			NodeKind.LabelDeclaration -> label = buildLabelName(child)
			NodeKind.VarDeclaration -> statements.add(buildVarDeclaration(child))
			NodeKind.DeferStatement -> statements.add(buildDeferStatement(child))
			NodeKind.ErrdeferStatement -> statements.add(buildErrdeferStatement(child))
			NodeKind.SuspendStatement -> statements.add(buildSuspendStatement(child))
			NodeKind.ExpressionStatement -> {
				val expr = index.significantChildrenOf(child).takeExpression()
					?: ZigExpression.Error(child.start, child.width)
				statements.add(ZigStatement.Expression(expr, child.start, child.width))
			}

			NodeKind.PlaceholderStatement -> statements.add(ZigStatement.Error(child.start, child.width))
			null -> Unit
			else -> statements.add(
				ZigStatement.Expression(buildExpression(child), child.start, child.width)
			)
		}
	}

	return ZigBlock(label, statements, ref.start, ref.width)
}

private fun ZigAstBuilder.buildDeferStatement(ref: SyntaxRef): ZigStatement.Defer {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.DeferKeyword)
	val body = cursor.takeExpressionOrError(ref.end)
	return ZigStatement.Defer(body, ref.start, ref.width)
}

private fun ZigAstBuilder.buildErrdeferStatement(ref: SyntaxRef): ZigStatement.Errdefer {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ErrdeferKeyword)
	val payload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleIdentifierPayload)
	val body = cursor.takeExpressionOrError(ref.end)
	return ZigStatement.Errdefer(payload, body, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildSuspendStatement(ref: SyntaxRef): ZigStatement.Suspend {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.SuspendKeyword)
	val body = cursor.takeExpressionOrError(ref.end)
	return ZigStatement.Suspend(body, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildIfExpression(ref: SyntaxRef): ZigControlFlow.If {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.IfKeyword)
	cursor.eat(TokenKind.LeftParen)
	val condition = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.RightParen)
	val payload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleCapturePayload)
	val thenBranch = takeBranchExpressionOrError(cursor, ref.end)

	var elsePayload: ZigIdentifier? = null
	var elseBranch: ZigExpression? = null
	if (cursor.eat(TokenKind.ElseKeyword)) {
		elsePayload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleIdentifierPayload)
		elseBranch = takeBranchExpressionOrError(cursor, ref.end)
	}

	return ZigControlFlow.If(
		condition = condition,
		payload = payload,
		thenBranch = thenBranch,
		elsePayload = elsePayload,
		elseBranch = elseBranch,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.buildWhileExpression(ref: SyntaxRef): ZigControlFlow.While {
	val cursor = index.significantChildrenOf(ref)
	val label = cursor.takeNode(NodeKind.LabelDeclaration)?.let(::buildLabelName)
	val isInline = cursor.eat(TokenKind.InlineKeyword)
	cursor.eat(TokenKind.WhileKeyword)
	cursor.eat(TokenKind.LeftParen)
	val condition = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.RightParen)
	val payload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleCapturePayload)
	val continueExpression = cursor.takeNode(NodeKind.ContinueClause)?.let(::buildContinueClause)
	val body = takeBranchExpressionOrError(cursor, ref.end)

	var elsePayload: ZigIdentifier? = null
	var elseBranch: ZigExpression? = null
	if (cursor.eat(TokenKind.ElseKeyword)) {
		elsePayload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleIdentifierPayload)
		elseBranch = takeBranchExpressionOrError(cursor, ref.end)
	}

	return ZigControlFlow.While(
		label = label,
		isInline = isInline,
		condition = condition,
		payload = payload,
		continueExpression = continueExpression,
		body = body,
		elsePayload = elsePayload,
		elseBranch = elseBranch,
		startOffset = ref.start,
		width = ref.width,
	)
}

private fun ZigAstBuilder.buildContinueClause(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.Colon)
	cursor.eat(TokenKind.LeftParen)
	return cursor.takeExpressionOrError(ref.end)
}

internal fun ZigAstBuilder.buildForExpression(ref: SyntaxRef): ZigControlFlow.For {
	val cursor = index.significantChildrenOf(ref)
	val label = cursor.takeNode(NodeKind.LabelDeclaration)?.let(::buildLabelName)
	val isInline = cursor.eat(TokenKind.InlineKeyword)
	cursor.eat(TokenKind.ForKeyword)
	cursor.eat(TokenKind.LeftParen)

	val inputs = mutableListOf<ZigForInput>()
	while (cursor.hasNext && cursor.peekToken() != TokenKind.RightParen && cursor.peekNode() != NodeKind.Payload) {
		val node = cursor.takeNode()
		if (node != null) {
			inputs.add(buildForInput(node))
		} else {
			cursor.next()
		}
	}
	cursor.eat(TokenKind.RightParen)

	val captures = cursor.takeNode(NodeKind.Payload)?.let(::buildCaptureListPayload) ?: emptyList()
	val body = takeBranchExpressionOrError(cursor, ref.end)
	val elseBranch = if (cursor.eat(TokenKind.ElseKeyword)) {
		takeBranchExpressionOrError(cursor, ref.end)
	} else {
		null
	}

	return ZigControlFlow.For(
		label = label,
		isInline = isInline,
		inputs = inputs,
		captures = captures,
		body = body,
		elseBranch = elseBranch,
		startOffset = ref.start,
		width = ref.width,
	)
}

private fun ZigAstBuilder.buildForInput(ref: SyntaxRef): ZigForInput {
	if (index.nodeKind(ref) != NodeKind.ForRange) {
		return ZigForInput.Expression(buildExpression(ref))
	}
	val cursor = index.significantChildrenOf(ref)
	val start = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.Range)
	val end = cursor.takeExpression()
	return ZigForInput.Range(start, end, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildCaptureListPayload(ref: SyntaxRef): List<ZigCapture> {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.BitwiseOr)
	val captures = mutableListOf<ZigCapture>()
	while (cursor.hasNext && cursor.peekToken() != TokenKind.BitwiseOr) {
		val capture = takeCapture(cursor)
		if (capture != null) {
			captures.add(capture)
		} else {
			cursor.next()
		}
	}
	return captures
}

internal fun ZigAstBuilder.buildSwitchExpression(ref: SyntaxRef): ZigControlFlow.Switch {
	val cursor = index.significantChildrenOf(ref)
	val label = cursor.takeNode(NodeKind.LabelDeclaration)?.let(::buildLabelName)
	cursor.eat(TokenKind.SwitchKeyword)
	cursor.eat(TokenKind.LeftParen)
	val target = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.RightParen)
	cursor.eat(TokenKind.LeftBrace)
	val prongs = cursor.mapNodes(NodeKind.SwitchProng, ::buildSwitchProng)
	return ZigControlFlow.Switch(label, target, prongs, ref.start, ref.width)
}

private fun ZigAstBuilder.buildSwitchProng(ref: SyntaxRef): ZigSwitchProng {
	val cursor = index.significantChildrenOf(ref)
	val isInline = cursor.eat(TokenKind.InlineKeyword)
	val elseToken = cursor.takeToken(TokenKind.ElseKeyword)
	val cases: ZigSwitchCases = if (elseToken != null) {
		ZigSwitchCases.Else(elseToken.start, elseToken.width)
	} else {
		val items = mutableListOf<ZigSwitchItem>()
		while (cursor.hasNext && cursor.peekToken() != TokenKind.FatArrow) {
			val node = cursor.takeNode()
			if (node != null) {
				items.add(buildSwitchItem(node))
			} else {
				cursor.next()
			}
		}
		ZigSwitchCases.Items(items)
	}
	cursor.eat(TokenKind.FatArrow)
	val captures = cursor.takeNode(NodeKind.Payload)?.let(::buildCaptureListPayload) ?: emptyList()
	val body = cursor.takeExpressionOrError(ref.end)
	return ZigSwitchProng(isInline, cases, captures, body, ref.start, ref.width)
}

private fun ZigAstBuilder.buildSwitchItem(ref: SyntaxRef): ZigSwitchItem {
	if (index.nodeKind(ref) == NodeKind.SwitchRange) {
		val cursor = index.significantChildrenOf(ref)
		val start = cursor.takeExpressionOrError(ref.start)
		cursor.eat(TokenKind.Ellipsis)
		val end = cursor.takeExpressionOrError(ref.end)
		return ZigSwitchItem.Range(start, end, ref.start, ref.width)
	}
	val expr = buildExpression(ref)
	if (expr is ZigBlank) {
		return ZigSwitchItem.NonExhaustive(expr.startOffset, expr.width)
	}
	return ZigSwitchItem.Value(expr)
}

internal fun ZigAstBuilder.buildReturnExpression(ref: SyntaxRef): ZigControlFlow.Return {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ReturnKeyword)
	val value = cursor.takeExpression()
	return ZigControlFlow.Return(value, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildBreakExpression(ref: SyntaxRef): ZigControlFlow.Break {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.BreakKeyword)
	val label = cursor.takeNode(NodeKind.LabelReference)?.let(::buildLabelName)
	val value = cursor.takeExpression()
	return ZigControlFlow.Break(label, value, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildContinueExpression(ref: SyntaxRef): ZigControlFlow.Continue {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ContinueKeyword)
	val label = cursor.takeNode(NodeKind.LabelReference)?.let(::buildLabelName)
	val value = cursor.takeExpression()
	return ZigControlFlow.Continue(label, value, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildResumeExpression(ref: SyntaxRef): ZigControlFlow.Resume {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ResumeKeyword)
	val expression = cursor.takeExpressionOrError(ref.end)
	return ZigControlFlow.Resume(expression, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildSingleCapturePayload(ref: SyntaxRef): ZigCapture? {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.BitwiseOr)
	return takeCapture(cursor)
}

internal fun ZigAstBuilder.takeCapture(cursor: SyntaxChildCursor): ZigCapture? {
	val star = cursor.takeToken(TokenKind.Asterisk)
	val identifier = cursor.takeIdentifier() ?: return null
	val start = star?.start ?: identifier.startOffset
	return ZigCapture(
		isPointer = star != null,
		identifier = identifier,
		startOffset = start,
		width = identifier.endOffset - start,
	)
}

internal fun ZigAstBuilder.takeBranchExpressionOrError(
	cursor: SyntaxChildCursor,
	fallbackOffset: CodeUnits,
): ZigExpression {
	val node = cursor.takeNode() ?: return ZigExpression.Error(fallbackOffset, 0)
	if (index.nodeKind(node) == NodeKind.ExpressionStatement) {
		return index.significantChildrenOf(node).takeExpression()
			?: ZigExpression.Error(node.start, node.width)
	}
	return buildExpression(node)
}

internal fun ZigAstBuilder.buildLabelName(ref: SyntaxRef): ZigName? {
	val cursor = index.significantChildrenOf(ref)
	while (cursor.hasNext) {
		val token = cursor.takeToken(TokenKind.Identifier)
		if (token != null) return decodeName(token)
		cursor.next()
	}
	return null
}