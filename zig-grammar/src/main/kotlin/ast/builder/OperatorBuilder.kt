package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.*
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildUnary(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val opToken = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)
	val operator = when (index.tokenKind(opToken)) {
		TokenKind.Minus -> ZigUnaryOperator.Negate
		TokenKind.MinusWrap -> ZigUnaryOperator.NegateWrap
		TokenKind.Tilde -> ZigUnaryOperator.BitwiseNot
		TokenKind.ExclamationMark -> ZigUnaryOperator.LogicalNot
		TokenKind.BitwiseAnd -> ZigUnaryOperator.AddressOf
		TokenKind.TryKeyword -> ZigUnaryOperator.Try
		else -> return ZigExpression.Error(ref.start, ref.width)
	}
	val operand = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.Unary(operator, operand, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildKeywordUnary(
	ref: SyntaxRef,
	keyword: TokenKind,
	operator: ZigUnaryOperator,
): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(keyword)
	val operand = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.Unary(operator, operand, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildBinary(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val left = cursor.takeExpressionOrError(ref.start)
	val opToken = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)

	if (index.tokenKind(opToken) == TokenKind.CatchKeyword) {
		val payload = cursor.takeNode(NodeKind.Payload)?.let(::buildSingleIdentifierPayload)
		val fallback = cursor.takeExpressionOrError(ref.end)
		return ZigExpression.Catch(left, payload, fallback, ref.start, ref.width)
	}

	// Parser recovers `a && b` by emitting two adjacent BitwiseAnd tokens.
	val operator = if (index.tokenKind(opToken) == TokenKind.BitwiseAnd && cursor.eat(TokenKind.BitwiseAnd)) {
		ZigBinaryOperator.And
	} else {
		mapBinaryOperator(index.tokenKind(opToken)) ?: return ZigExpression.Error(ref.start, ref.width)
	}
	val right = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.Binary(left, operator, right, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildSingleIdentifierPayload(ref: SyntaxRef): ZigIdentifier? {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.BitwiseOr)
	return cursor.takeIdentifier()
}

internal fun ZigAstBuilder.buildAssignment(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val target = cursor.takeExpressionOrError(ref.start)
	val opToken = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)
	val value = cursor.takeExpressionOrError(ref.end)

	val tokenKind = index.tokenKind(opToken)
	if (tokenKind == TokenKind.Assign) {
		return ZigExpression.Assignment(target, value, ref.start, ref.width)
	}
	val operator = mapCompoundAssignmentOperator(tokenKind)
		?: return ZigExpression.Error(ref.start, ref.width)
	return ZigExpression.CompoundAssignment(target, operator, value, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildDestructuringAssignment(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val targets = mutableListOf<ZigDestructuringTarget>()

	while (cursor.hasNext) {
		val tokenKind = cursor.peekToken()
		if (tokenKind == TokenKind.Assign || mapCompoundAssignmentOperator(tokenKind) != null) {
			cursor.next()
			break
		}
		val child = cursor.takeNode()
		if (child == null) {
			cursor.next()
			continue
		}
		if (index.nodeKind(child) == NodeKind.VarBinding) {
			val header = takeVarHeader(index.significantChildrenOf(child))
			targets.add(ZigDestructuringTarget.VarBinding(header, child.start, child.width))
		} else {
			targets.add(ZigDestructuringTarget.Expression(buildExpression(child)))
		}
	}

	val value = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.DestructuringAssignment(targets, value, ref.start, ref.width)
}

private fun mapBinaryOperator(kind: TokenKind?): ZigBinaryOperator? = when (kind) {
	TokenKind.Plus -> ZigBinaryOperator.Plus
	TokenKind.Minus -> ZigBinaryOperator.Minus
	TokenKind.Asterisk -> ZigBinaryOperator.Asterisk
	TokenKind.Slash -> ZigBinaryOperator.Slash
	TokenKind.Percent -> ZigBinaryOperator.Percent
	TokenKind.PlusWrap -> ZigBinaryOperator.PlusWrap
	TokenKind.MinusWrap -> ZigBinaryOperator.MinusWrap
	TokenKind.AsteriskWrap -> ZigBinaryOperator.AsteriskWrap
	TokenKind.PlusSaturate -> ZigBinaryOperator.PlusSaturate
	TokenKind.MinusSaturate -> ZigBinaryOperator.MinusSaturate
	TokenKind.AsteriskSaturate -> ZigBinaryOperator.AsteriskSaturate
	TokenKind.BitwiseAnd -> ZigBinaryOperator.BitwiseAnd
	TokenKind.BitwiseOr -> ZigBinaryOperator.BitwiseOr
	TokenKind.BitwiseXor -> ZigBinaryOperator.BitwiseXor
	TokenKind.Shl -> ZigBinaryOperator.Shl
	TokenKind.Shr -> ZigBinaryOperator.Shr
	TokenKind.ShlSaturate -> ZigBinaryOperator.ShlSaturate
	TokenKind.Equals -> ZigBinaryOperator.Equals
	TokenKind.NotEquals -> ZigBinaryOperator.NotEquals
	TokenKind.LessThan -> ZigBinaryOperator.LessThan
	TokenKind.LessEqual -> ZigBinaryOperator.LessEqual
	TokenKind.GreaterThan -> ZigBinaryOperator.GreaterThan
	TokenKind.GreaterEqual -> ZigBinaryOperator.GreaterEqual
	TokenKind.AndKeyword -> ZigBinaryOperator.And
	TokenKind.OrKeyword -> ZigBinaryOperator.Or
	TokenKind.OrelseKeyword -> ZigBinaryOperator.Orelse
	TokenKind.Concat -> ZigBinaryOperator.Concat
	TokenKind.Repeat -> ZigBinaryOperator.Repeat
	TokenKind.ErrorSetMerge -> ZigBinaryOperator.ErrorSetMerge
	else -> null
}

private fun mapCompoundAssignmentOperator(kind: TokenKind?): ZigCompoundAssignmentOperator? = when (kind) {
	TokenKind.PlusAssign -> ZigCompoundAssignmentOperator.Plus
	TokenKind.MinusAssign -> ZigCompoundAssignmentOperator.Minus
	TokenKind.AsteriskAssign -> ZigCompoundAssignmentOperator.Asterisk
	TokenKind.SlashAssign -> ZigCompoundAssignmentOperator.Slash
	TokenKind.PercentAssign -> ZigCompoundAssignmentOperator.Percent
	TokenKind.PlusWrapAssign -> ZigCompoundAssignmentOperator.PlusWrap
	TokenKind.MinusWrapAssign -> ZigCompoundAssignmentOperator.MinusWrap
	TokenKind.AsteriskWrapAssign -> ZigCompoundAssignmentOperator.AsteriskWrap
	TokenKind.PlusSaturateAssign -> ZigCompoundAssignmentOperator.PlusSaturate
	TokenKind.MinusSaturateAssign -> ZigCompoundAssignmentOperator.MinusSaturate
	TokenKind.AsteriskSaturateAssign -> ZigCompoundAssignmentOperator.AsteriskSaturate
	TokenKind.BitwiseAndAssign -> ZigCompoundAssignmentOperator.BitwiseAnd
	TokenKind.BitwiseOrAssign -> ZigCompoundAssignmentOperator.BitwiseOr
	TokenKind.BitwiseXorAssign -> ZigCompoundAssignmentOperator.BitwiseXor
	TokenKind.ShlAssign -> ZigCompoundAssignmentOperator.Shl
	TokenKind.ShrAssign -> ZigCompoundAssignmentOperator.Shr
	TokenKind.ShlSaturateAssign -> ZigCompoundAssignmentOperator.ShlSaturate
	else -> null
}