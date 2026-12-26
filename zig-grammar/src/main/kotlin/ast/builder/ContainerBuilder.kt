package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.ZigDeclaration
import com.zigocracy.sdk.zig.ast.ZigErrorDeclaration
import com.zigocracy.sdk.zig.ast.ZigStructField
import com.zigocracy.sdk.zig.ast.ZigStructLayout
import com.zigocracy.sdk.zig.ast.ZigType
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxChildCursor
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildStructType(ref: SyntaxRef): ZigType.Struct {
	val cursor = index.significantChildrenOf(ref)
	val layoutToken = cursor.takeLayoutToken()
	cursor.eat(TokenKind.StructKeyword)

	val backingRef = cursor.takeNode(NodeKind.BackingType)
	val layout: ZigStructLayout = when (layoutToken?.let(index::tokenKind)) {
		null -> {
			if (backingRef != null) {
				report(DiagnosticCode.ZigAstError.StructBackingType, backingRef.start, backingRef.width)
			}
			ZigStructLayout.Auto
		}
		TokenKind.ExternKeyword -> {
			if (backingRef != null) {
				report(DiagnosticCode.ZigAstError.StructBackingType, backingRef.start, backingRef.width)
			}
			ZigStructLayout.Extern(layoutToken.start, layoutToken.width)
		}
		TokenKind.PackedKeyword, TokenKind.BitpackKeyword -> ZigStructLayout.Bitpack(
			backingType = backingRef?.let(::buildClauseExpression),
			startOffset = layoutToken.start,
			width = layoutToken.width,
		)
		else -> ZigStructLayout.Auto
	}

	cursor.eat(TokenKind.LeftBrace)
	val topLevelDocs = mutableListOf<String>()
	val fields = mutableListOf<ZigStructField>()
	val declarations = mutableListOf<ZigDeclaration>()
	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.kind(child)) {
			TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
			NodeKind.ContainerField -> fields.add(buildStructField(child))
			else -> buildContainerDeclaration(child)?.let(declarations::add)
		}
	}

	return ZigType.Struct(topLevelDocs, layout, fields, declarations, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildOpaqueType(ref: SyntaxRef): ZigType.Opaque {
	val cursor = index.significantChildrenOf(ref)
	val layoutToken = cursor.takeLayoutToken()
	if (layoutToken != null) {
		report(DiagnosticCode.ZigAstError.OpaqueLayout, layoutToken.start, layoutToken.width)
	}
	cursor.eat(TokenKind.OpaqueKeyword)
	cursor.eat(TokenKind.LeftBrace)

	val topLevelDocs = mutableListOf<String>()
	val declarations = mutableListOf<ZigDeclaration>()
	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.kind(child)) {
			TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
			NodeKind.ContainerField -> report(DiagnosticCode.ZigAstError.OpaqueField, child.start, child.width)
			else -> buildContainerDeclaration(child)?.let(declarations::add)
		}
	}

	return ZigType.Opaque(topLevelDocs, declarations, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildContainerDeclaration(ref: SyntaxRef): ZigDeclaration? = when (index.nodeKind(ref)) {
	NodeKind.VarDeclaration -> buildVarDeclaration(ref)
	NodeKind.FnDeclaration -> buildFnDeclaration(ref)
	NodeKind.TestDeclaration -> buildTestDeclaration(ref)
	NodeKind.ComptimeDeclaration -> buildComptimeDeclaration(ref)
	NodeKind.PlaceholderDeclaration -> ZigErrorDeclaration(ref.start, ref.width)
	else -> null
}

private fun SyntaxChildCursor.takeLayoutToken(): SyntaxRef? = when (peekToken()) {
	TokenKind.ExternKeyword,
	TokenKind.PackedKeyword,
	TokenKind.BitpackKeyword -> next()
	else -> null
}