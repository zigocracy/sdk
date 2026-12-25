package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.ZigBlock
import com.zigocracy.sdk.zig.ast.ZigExpression
import com.zigocracy.sdk.zig.ast.ZigName
import com.zigocracy.sdk.zig.ast.ZigStatement
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildBlock(ref: SyntaxRef): ZigBlock {
	var label: ZigName? = null
	val statements = mutableListOf<ZigStatement>()
	val cursor = index.significantChildrenOf(ref)

	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.nodeKind(child)) {
			NodeKind.LabelDeclaration -> label = buildLabelName(child)
			NodeKind.VarDeclaration -> statements.add(buildVarDeclaration(child))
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

internal fun ZigAstBuilder.buildLabelName(ref: SyntaxRef): ZigName? {
	val cursor = index.significantChildrenOf(ref)
	while (cursor.hasNext) {
		val token = cursor.takeToken(TokenKind.Identifier)
		if (token != null) return decodeName(token)
		cursor.next()
	}
	return null
}