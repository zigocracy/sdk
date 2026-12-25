package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.ZigAlignment
import com.zigocracy.sdk.zig.ast.ZigExpression
import com.zigocracy.sdk.zig.ast.ZigPointerKind
import com.zigocracy.sdk.zig.ast.ZigType
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildOptionalType(ref: SyntaxRef): ZigType.Optional {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.QuestionMark)
	return ZigType.Optional(cursor.takeExpressionOrError(ref.end), ref.start, ref.width)
}

internal fun ZigAstBuilder.buildPointerType(ref: SyntaxRef): ZigType.Pointer {
	val cursor = index.significantChildrenOf(ref)
	val isDouble = cursor.eat(TokenKind.Repeat)

	val kind: ZigPointerKind = when {
		isDouble || cursor.eat(TokenKind.Asterisk) -> ZigPointerKind.One
		cursor.eat(TokenKind.LeftBracket) -> {
			val bracketKind = when {
				cursor.eat(TokenKind.Asterisk) -> when {
					cursor.eat(TokenKind.Colon) -> ZigPointerKind.Many(cursor.takeExpression())
					cursor.peekToken() == TokenKind.Identifier -> {
						cursor.next()
						ZigPointerKind.C
					}

					else -> ZigPointerKind.Many(null)
				}

				cursor.eat(TokenKind.Colon) -> ZigPointerKind.Slice(cursor.takeExpression())
				else -> ZigPointerKind.Slice(null)
			}
			cursor.eat(TokenKind.RightBracket)
			bracketKind
		}

		else -> ZigPointerKind.One
	}

	var isAllowzero = false
	var isConst = false
	var isVolatile = false
	var alignment: ZigAlignment? = null
	var addrSpace: ZigExpression? = null
	while (cursor.hasNext) {
		when {
			cursor.eat(TokenKind.AllowzeroKeyword) -> isAllowzero = true
			cursor.eat(TokenKind.ConstKeyword) -> isConst = true
			cursor.eat(TokenKind.VolatileKeyword) -> isVolatile = true
			cursor.peekNode() == NodeKind.Alignment -> alignment = buildAlignment(cursor.next()!!)
			cursor.peekNode() == NodeKind.AddrSpace -> addrSpace = buildClauseExpression(cursor.next()!!)
			else -> break
		}
	}

	val child = cursor.takeExpressionOrError(ref.end)
	if (isDouble) {
		val inner = ZigType.Pointer(
			kind = ZigPointerKind.One,
			isAllowzero = isAllowzero,
			isConst = isConst,
			isVolatile = isVolatile,
			alignment = alignment,
			addrSpace = addrSpace,
			child = child,
			startOffset = ref.start + 1,
			width = (ref.width - 1).coerceAtLeast(0),
		)
		return ZigType.Pointer(
			kind = ZigPointerKind.One,
			isAllowzero = false,
			isConst = false,
			isVolatile = false,
			alignment = null,
			addrSpace = null,
			child = inner,
			startOffset = ref.start,
			width = ref.width,
		)
	}

	return ZigType.Pointer(
		kind = kind,
		isAllowzero = isAllowzero,
		isConst = isConst,
		isVolatile = isVolatile,
		alignment = alignment,
		addrSpace = addrSpace,
		child = child,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.buildArrayType(ref: SyntaxRef): ZigType.Array {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.LeftBracket)
	val length = cursor.takeExpressionOrError(ref.start)
	val sentinel = cursor.takeExpressionAfter(TokenKind.Colon)
	cursor.eat(TokenKind.RightBracket)
	val child = cursor.takeExpressionOrError(ref.end)
	return ZigType.Array(length, sentinel, child, ref.start, ref.width)
}