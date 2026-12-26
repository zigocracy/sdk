package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.*
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.literals.FloatDecodeResult
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildExpression(ref: SyntaxRef): ZigExpression = when (index.nodeKind(ref)) {
	NodeKind.GroupedExpression -> {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.LeftParen)
		cursor.takeExpression() ?: ZigExpression.Error(ref.start, ref.width)
	}

	NodeKind.IdentifierExpression -> buildIdentifierExpression(ref)
	NodeKind.DotIdentifierExpression -> buildDotIdentifier(ref)
	NodeKind.ErrorAccessExpression -> buildErrorAccess(ref)
	NodeKind.UnreachableExpression -> ZigExpression.Unreachable(ref.start, ref.width)
	NodeKind.ErrorUnionExpression -> buildErrorUnion(ref)
	NodeKind.LiteralExpression -> buildLiteral(ref)
	NodeKind.UnaryExpression -> buildUnary(ref)
	NodeKind.ComptimeExpression -> buildKeywordUnary(ref, TokenKind.ComptimeKeyword, ZigUnaryOperator.Comptime)
	NodeKind.NosuspendExpression -> buildKeywordUnary(ref, TokenKind.NosuspendKeyword, ZigUnaryOperator.Nosuspend)
	NodeKind.BinaryExpression -> buildBinary(ref)
	NodeKind.DereferenceExpression -> buildPostfix(ref, ZigPostfixOperator.Dereference)
	NodeKind.OptionalUnwrapExpression -> buildPostfix(ref, ZigPostfixOperator.OptionalUnwrap)
	NodeKind.FieldAccessExpression -> buildFieldAccess(ref)
	NodeKind.IndexExpression -> buildIndex(ref)
	NodeKind.SliceExpression -> buildSlice(ref)
	NodeKind.CallExpression -> buildCall(ref)
	NodeKind.BuiltinCallExpression -> buildBuiltinCall(ref)
	NodeKind.InitializerExpression -> buildInitializer(ref)
	NodeKind.Assignment -> buildAssignment(ref)
	NodeKind.DestructuringAssignment -> buildDestructuringAssignment(ref)
	NodeKind.OptionalType -> buildOptionalType(ref)
	NodeKind.PointerType -> buildPointerType(ref)
	NodeKind.ArrayType -> buildArrayType(ref)
	NodeKind.AnyframeType -> buildAnyframeType(ref)
	NodeKind.FnType -> buildFnType(ref)
	NodeKind.StructType -> buildStructType(ref)
	NodeKind.EnumType -> buildEnumType(ref)
	NodeKind.UnionType -> buildUnionType(ref)
	NodeKind.OpaqueType -> buildOpaqueType(ref)
	NodeKind.ErrorSetType -> buildErrorSetType(ref)
	NodeKind.SuspendStatement -> buildSuspendStatement(ref)
	NodeKind.IfExpression -> buildIfExpression(ref)
	NodeKind.WhileExpression -> buildWhileExpression(ref)
	NodeKind.ForExpression -> buildForExpression(ref)
	NodeKind.SwitchExpression -> buildSwitchExpression(ref)
	NodeKind.ReturnExpression -> buildReturnExpression(ref)
	NodeKind.BreakExpression -> buildBreakExpression(ref)
	NodeKind.ContinueExpression -> buildContinueExpression(ref)
	NodeKind.ResumeExpression -> buildResumeExpression(ref)
	NodeKind.AsmExpression -> buildAsmExpression(ref)
	NodeKind.Block -> buildBlock(ref)
	NodeKind.PlaceholderExpression -> ZigExpression.Error(ref.start, ref.width)
	else -> ZigExpression.Error(ref.start, ref.width)
}

private fun ZigAstBuilder.buildIdentifierExpression(ref: SyntaxRef): ZigExpression {
	val token = index.significantChildrenOf(ref).next()
		?: return ZigExpression.Error(ref.start, ref.width)

	return when (index.tokenKind(token)) {
		TokenKind.BlankIdentifier -> ZigBlank(token.start, token.width)
		TokenKind.Identifier -> {
			val name = decodeName(token) ?: return ZigExpression.Error(ref.start, ref.width)
			ZigExpression.Reference(name, ref.start, ref.width)
		}

		else -> ZigExpression.Error(ref.start, ref.width)
	}
}

private fun ZigAstBuilder.buildDotIdentifier(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.Dot)
	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	return ZigExpression.DotIdentifier(name, ref.start, ref.width)
}

private fun ZigAstBuilder.buildErrorAccess(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ErrorKeyword)
	cursor.eat(TokenKind.Dot)
	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	return ZigExpression.ErrorAccess(name, ref.start, ref.width)
}

private fun ZigAstBuilder.buildErrorUnion(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val errorSet = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.ExclamationMark)
	val payload = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.ErrorUnion(errorSet, payload, ref.start, ref.width)
}

private fun ZigAstBuilder.buildPostfix(ref: SyntaxRef, operator: ZigPostfixOperator): ZigExpression {
	val target = index.significantChildrenOf(ref).takeExpressionOrError(ref.start)
	return ZigExpression.Postfix(target, operator, ref.start, ref.width)
}

private fun ZigAstBuilder.buildFieldAccess(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val target = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.Dot)
	val field = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	return ZigExpression.FieldAccess(target, field, ref.start, ref.width)
}

private fun ZigAstBuilder.buildIndex(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val target = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.LeftBracket)
	val indexExpr = cursor.takeExpressionOrError(ref.end)
	return ZigExpression.Index(target, indexExpr, ref.start, ref.width)
}

private fun ZigAstBuilder.buildSlice(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val target = cursor.takeExpressionOrError(ref.start)
	cursor.eat(TokenKind.LeftBracket)
	val start = cursor.takeExpressionOrError(ref.end)
	cursor.eat(TokenKind.Range)
	val end = cursor.takeExpression()
	val sentinel = cursor.takeExpressionAfter(TokenKind.Colon)
	return ZigExpression.Slice(target, start, end, sentinel, ref.start, ref.width)
}

private fun ZigAstBuilder.buildCall(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val callee = cursor.takeExpressionOrError(ref.start)
	val arguments = cursor.takeNode(NodeKind.ArgumentList)?.let(::buildArgumentList) ?: []
	return ZigExpression.Call(callee, arguments, ref.start, ref.width)
}

private fun ZigAstBuilder.buildBuiltinCall(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val name = cursor.takeToken(TokenKind.BuiltinIdentifier)?.text()?.removePrefix("@") ?: ""
	val arguments = cursor.takeNode(NodeKind.ArgumentList)?.let(::buildArgumentList) ?: []
	return ZigExpression.BuiltinCall(name, arguments, ref.start, ref.width)
}

private fun ZigAstBuilder.buildArgumentList(ref: SyntaxRef): List<ZigExpression> =
	index.significantChildrenOf(ref).mapNodes(transform = ::buildExpression)

private fun ZigAstBuilder.buildInitializer(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val type = if (cursor.eat(TokenKind.Dot)) null else cursor.takeExpression()
	cursor.eat(TokenKind.LeftBrace)

	val entries = mutableListOf<ZigInitializerEntry>()
	var hasField = false
	var hasPositional = false
	var reportedMixed = false

	while (cursor.hasNext) {
		val child = cursor.takeNode()
		if (child == null) {
			cursor.next()
			continue
		}

		if (index.nodeKind(child) == NodeKind.FieldInitializer) {
			entries.add(buildFieldInitializer(child))
			hasField = true
			if (hasPositional && !reportedMixed) {
				report(DiagnosticCode.ZigAstError.MixedInitializerEntries, child.start, child.width)
				reportedMixed = true
			}
		} else {
			entries.add(ZigInitializerEntry.Positional(buildExpression(child)))
			hasPositional = true
			if (hasField && !reportedMixed) {
				report(DiagnosticCode.ZigAstError.MixedInitializerEntries, child.start, child.width)
				reportedMixed = true
			}
		}
	}

	return ZigExpression.Initializer(type, entries, ref.start, ref.width)
}

private fun ZigAstBuilder.buildFieldInitializer(ref: SyntaxRef): ZigInitializerEntry.Field {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.Dot)
	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	cursor.eat(TokenKind.Assign)
	val value = cursor.takeExpressionOrError(ref.end)
	return ZigInitializerEntry.Field(name, value, ref.start, ref.width)
}

private fun ZigAstBuilder.buildLiteral(ref: SyntaxRef): ZigExpression {
	val cursor = index.significantChildrenOf(ref)
	val first = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)

	return when (index.tokenKind(first)) {
		TokenKind.IntegerLiteral -> {
			val value = LiteralDecoder.decodeInteger(first.text())
				?: return ZigExpression.Error(ref.start, ref.width)
			ZigIntLiteral(value, ref.start, ref.width)
		}

		TokenKind.FloatLiteral -> when (val decoded = LiteralDecoder.decodeFloat(first.text())) {
			is FloatDecodeResult.Ok -> ZigFloatLiteral(decoded.value, ref.start, ref.width)
			FloatDecodeResult.ExponentOutOfRange -> {
				report(DiagnosticCode.ZigAstError.FloatExponentOutOfRange, ref.start, ref.width)
				ZigExpression.Error(ref.start, ref.width)
			}

			FloatDecodeResult.Malformed -> ZigExpression.Error(ref.start, ref.width)
		}

		TokenKind.CharLiteral -> {
			val codePoint = LiteralDecoder.decodeChar(first.text())
				?: return ZigExpression.Error(ref.start, ref.width)
			ZigCharLiteral(codePoint, ref.start, ref.width)
		}

		TokenKind.StringLiteral -> {
			val bytes = LiteralDecoder.decodeStringBytes(first.text())
				?: return ZigExpression.Error(ref.start, ref.width)
			ZigStringLiteral(ZigByteString.wrapTrusted(bytes), ref.start, ref.width)
		}

		TokenKind.MultilineStringPart -> {
			val parts = mutableListOf(first.text())
			while (cursor.hasNext) {
				val part = cursor.takeToken(TokenKind.MultilineStringPart) ?: break
				parts.add(part.text())
			}
			val bytes = LiteralDecoder.decodeMultilineString(parts).encodeToByteArray()
			ZigStringLiteral(ZigByteString.wrapTrusted(bytes), ref.start, ref.width)
		}

		else -> ZigExpression.Error(ref.start, ref.width)
	}
}

private fun ZigAstBuilder.buildAsmExpression(ref: SyntaxRef): ZigExpression.Asm {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.AsmKeyword)
	val isVolatile = cursor.eat(TokenKind.VolatileKeyword)
	cursor.eat(TokenKind.LeftParen)
	val template = cursor.takeExpressionOrError(ref.start)

	val outputs = mutableListOf<ZigAsmOutput>()
	val inputs = mutableListOf<ZigAsmInput>()
	var clobbers: ZigExpression? = null

	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.nodeKind(child)) {
			NodeKind.AsmOutput -> outputs.add(buildAsmOutput(child))
			NodeKind.AsmInput -> inputs.add(buildAsmInput(child))
			NodeKind.AsmClobbers -> {
				val clobbersCursor = index.significantChildrenOf(child)
				clobbersCursor.eat(TokenKind.Colon)
				clobbers = clobbersCursor.takeExpression()
				while (clobbersCursor.hasNext) {
					val extra = clobbersCursor.takeNode()
					if (extra != null) {
						report(DiagnosticCode.ZigAstError.MultipleAsmClobbers, extra.start, extra.width)
					} else {
						clobbersCursor.next()
					}
				}
			}
			else -> Unit
		}
	}

	return ZigExpression.Asm(isVolatile, template, outputs, inputs, clobbers, ref.start, ref.width)
}

private fun ZigAstBuilder.buildAsmOutput(ref: SyntaxRef): ZigAsmOutput {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.LeftBracket)
	val name = cursor.takeIdentifier()
	cursor.eat(TokenKind.RightBracket)
	val constraint = cursor.takeToken(TokenKind.StringLiteral)?.let { token ->
		LiteralDecoder.decodeStringBytes(token.text())?.let(ZigByteString::wrapTrusted)
	}
	cursor.eat(TokenKind.LeftParen)
	val arrow = cursor.takeToken(TokenKind.SkinnyArrow)
	val target: ZigAsmOutputTarget = if (arrow != null) {
		val type = cursor.takeExpressionOrError(ref.end)
		ZigAsmOutputTarget.Type(type, arrow.start, type.endOffset - arrow.start)
	} else {
		val varToken = cursor.takeToken(TokenKind.Identifier)
		ZigAsmOutputTarget.Variable(
			name = varToken?.let(::decodeName),
			startOffset = varToken?.start ?: ref.end,
			width = varToken?.width ?: 0,
		)
	}
	return ZigAsmOutput(name, constraint, target, ref.start, ref.width)
}

private fun ZigAstBuilder.buildAsmInput(ref: SyntaxRef): ZigAsmInput {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.LeftBracket)
	val name = cursor.takeIdentifier()
	cursor.eat(TokenKind.RightBracket)
	val constraint = cursor.takeToken(TokenKind.StringLiteral)?.let { token ->
		LiteralDecoder.decodeStringBytes(token.text())?.let(ZigByteString::wrapTrusted)
	}
	cursor.eat(TokenKind.LeftParen)
	val value = cursor.takeExpressionOrError(ref.end)
	return ZigAsmInput(name, constraint, value, ref.start, ref.width)
}