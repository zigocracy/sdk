package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.ZigBlank
import com.zigocracy.sdk.zig.ast.ZigDeclaration
import com.zigocracy.sdk.zig.ast.ZigEnumField
import com.zigocracy.sdk.zig.ast.ZigErrorDeclaration
import com.zigocracy.sdk.zig.ast.ZigErrorSetMember
import com.zigocracy.sdk.zig.ast.ZigStructField
import com.zigocracy.sdk.zig.ast.ZigStructLayout
import com.zigocracy.sdk.zig.ast.ZigType
import com.zigocracy.sdk.zig.ast.ZigUnionField
import com.zigocracy.sdk.zig.ast.ZigUnionLayout
import com.zigocracy.sdk.zig.ast.ZigUnionTag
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

internal fun ZigAstBuilder.buildEnumType(ref: SyntaxRef): ZigType.Enum {
	val cursor = index.significantChildrenOf(ref)
	val layoutToken = cursor.takeLayoutToken()
	if (layoutToken != null) {
		report(DiagnosticCode.ZigAstError.EnumLayout, layoutToken.start, layoutToken.width)
	}
	cursor.eat(TokenKind.EnumKeyword)
	val backingType = cursor.takeNode(NodeKind.BackingType)?.let(::buildClauseExpression)
	cursor.eat(TokenKind.LeftBrace)

	val topLevelDocs = mutableListOf<String>()
	val fields = mutableListOf<ZigEnumField>()
	val declarations = mutableListOf<ZigDeclaration>()
	var nonExhaustive: ZigBlank? = null
	var reportedNotLast = false

	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.kind(child)) {
			TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
			NodeKind.ContainerField -> when (val entry = buildEnumField(child)) {
				is EnumFieldEntry.Blank -> {
					if (nonExhaustive != null) {
						report(
							DiagnosticCode.ZigAstError.DuplicateNonExhaustiveEnumMarker,
							entry.blank.startOffset,
							entry.blank.width,
						)
					} else {
						nonExhaustive = entry.blank
					}
				}
				is EnumFieldEntry.Field -> {
					if (nonExhaustive != null && !reportedNotLast) {
						report(
							DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerNotLast,
							nonExhaustive.startOffset,
							nonExhaustive.width,
						)
						reportedNotLast = true
					}
					fields.add(entry.field)
				}
				null -> {}
			}
			else -> buildContainerDeclaration(child)?.let(declarations::add)
		}
	}

	return ZigType.Enum(topLevelDocs, backingType, fields, nonExhaustive, declarations, ref.start, ref.width)
}

private sealed interface EnumFieldEntry {
	@JvmRecord
	data class Field(val field: ZigEnumField) : EnumFieldEntry

	@JvmRecord
	data class Blank(val blank: ZigBlank) : EnumFieldEntry
}

private fun ZigAstBuilder.buildEnumField(ref: SyntaxRef): EnumFieldEntry? {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val comptimeToken = cursor.takeToken(TokenKind.ComptimeKeyword)
	if (comptimeToken != null) {
		report(DiagnosticCode.ZigAstError.EnumFieldComptime, comptimeToken.start, comptimeToken.width)
	}

	val nameToken: SyntaxRef? = when (cursor.peekToken()) {
		TokenKind.Identifier, TokenKind.BlankIdentifier -> {
			val token = cursor.next()!!
			cursor.eat(TokenKind.Colon)
			val typeRef = if (cursor.peekNode() != NodeKind.Alignment) cursor.takeNode() else null
			if (typeRef != null) {
				report(DiagnosticCode.ZigAstError.EnumFieldWithType, typeRef.start, typeRef.width)
			}
			token
		}
		else -> {
			val exprRef = if (cursor.peekNode() != NodeKind.Alignment) cursor.takeNode() else null
			if (exprRef != null && index.nodeKind(exprRef) == NodeKind.IdentifierExpression) {
				index.significantChildrenOf(exprRef).next()
			} else {
				val errSpan = exprRef ?: ref
				report(DiagnosticCode.ZigAstError.EnumFieldMissingName, errSpan.start, errSpan.width)
				null
			}
		}
	}

	val alignmentRef = cursor.takeNode(NodeKind.Alignment)
	if (alignmentRef != null) {
		report(DiagnosticCode.ZigAstError.EnumFieldWithAlignment, alignmentRef.start, alignmentRef.width)
	}
	val value = cursor.takeExpressionAfter(TokenKind.Assign)

	if (nameToken == null) return null

	return when (index.tokenKind(nameToken)) {
		TokenKind.BlankIdentifier -> {
			if (value != null) {
				report(DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerValue, value.startOffset, value.width)
			}
			EnumFieldEntry.Blank(ZigBlank(nameToken.start, nameToken.width))
		}
		TokenKind.Identifier -> {
			val name = decodeName(nameToken) ?: return null
			EnumFieldEntry.Field(ZigEnumField(docs, name, value, ref.start, ref.width))
		}
		else -> null
	}
}

internal fun ZigAstBuilder.buildUnionType(ref: SyntaxRef): ZigType.Union {
	val cursor = index.significantChildrenOf(ref)
	val layoutToken = cursor.takeLayoutToken()
	cursor.eat(TokenKind.UnionKeyword)

	val tagRef = cursor.takeNode(NodeKind.UnionTag)
	val layout: ZigUnionLayout = when (layoutToken?.let(index::tokenKind)) {
		null -> ZigUnionLayout.Auto(tagRef?.let(::buildUnionTag))
		TokenKind.ExternKeyword -> {
			if (tagRef != null) {
				report(DiagnosticCode.ZigAstError.UnionTagWithLayout, tagRef.start, tagRef.width)
			}
			ZigUnionLayout.Extern(layoutToken.start, layoutToken.width)
		}
		TokenKind.PackedKeyword, TokenKind.BitpackKeyword -> {
			val backingType = if (tagRef != null) {
				val tagCursor = index.significantChildrenOf(tagRef)
				tagCursor.eat(TokenKind.LeftParen)
				if (tagCursor.peekToken() == TokenKind.EnumKeyword) {
					report(DiagnosticCode.ZigAstError.UnionTagWithLayout, tagRef.start, tagRef.width)
					null
				} else {
					tagCursor.takeExpressionOrError(tagRef.end)
				}
			} else {
				null
			}
			ZigUnionLayout.Bitpack(backingType, layoutToken.start, layoutToken.width)
		}
		else -> ZigUnionLayout.Auto(tagRef?.let(::buildUnionTag))
	}

	cursor.eat(TokenKind.LeftBrace)
	val topLevelDocs = mutableListOf<String>()
	val fields = mutableListOf<ZigUnionField>()
	val declarations = mutableListOf<ZigDeclaration>()
	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.kind(child)) {
			TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
			NodeKind.ContainerField -> buildUnionField(child)?.let(fields::add)
			else -> buildContainerDeclaration(child)?.let(declarations::add)
		}
	}

	return ZigType.Union(topLevelDocs, layout, fields, declarations, ref.start, ref.width)
}

private fun ZigAstBuilder.buildUnionTag(ref: SyntaxRef): ZigUnionTag {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.LeftParen)
	return if (cursor.eat(TokenKind.EnumKeyword)) {
		val backingType = cursor.takeNode(NodeKind.BackingType)?.let(::buildClauseExpression)
		ZigUnionTag.AutoEnum(backingType, ref.start, ref.width)
	} else {
		ZigUnionTag.Explicit(cursor.takeExpressionOrError(ref.end), ref.start, ref.width)
	}
}

private fun ZigAstBuilder.buildUnionField(ref: SyntaxRef): ZigUnionField? {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val comptimeToken = cursor.takeToken(TokenKind.ComptimeKeyword)
	if (comptimeToken != null) {
		report(DiagnosticCode.ZigAstError.UnionFieldComptime, comptimeToken.start, comptimeToken.width)
	}

	when (cursor.peekToken()) {
		TokenKind.Identifier -> {
			val nameToken = cursor.next()!!
			cursor.eat(TokenKind.Colon)
			val type = cursor.takeExpressionOrError(ref.end)
			val alignment = cursor.takeNode(NodeKind.Alignment)?.let(::buildAlignment)
			val tagValue = cursor.takeExpressionAfter(TokenKind.Assign)
			val name = decodeName(nameToken) ?: return null
			return ZigUnionField(docs, name, type, alignment, tagValue, ref.start, ref.width)
		}
		TokenKind.BlankIdentifier -> {
			val blankToken = cursor.next()!!
			report(DiagnosticCode.ZigAstError.UnionFieldMissingName, blankToken.start, blankToken.width)
			return null
		}
		else -> {
			val exprRef = if (cursor.peekNode() != NodeKind.Alignment) cursor.takeNode() else null
			val innerToken = if (exprRef != null && index.nodeKind(exprRef) == NodeKind.IdentifierExpression) {
				index.significantChildrenOf(exprRef).next()
			} else {
				null
			}
			if (innerToken != null && index.tokenKind(innerToken) == TokenKind.Identifier) {
				val alignment = cursor.takeNode(NodeKind.Alignment)?.let(::buildAlignment)
				val tagValue = cursor.takeExpressionAfter(TokenKind.Assign)
				val name = decodeName(innerToken) ?: return null
				return ZigUnionField(docs, name, type = null, alignment, tagValue, ref.start, ref.width)
			}
			val errSpan = exprRef ?: ref
			report(DiagnosticCode.ZigAstError.UnionFieldMissingName, errSpan.start, errSpan.width)
			return null
		}
	}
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

internal fun ZigAstBuilder.buildErrorSetType(ref: SyntaxRef): ZigType.ErrorSet {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ErrorKeyword)
	cursor.eat(TokenKind.LeftBrace)

	val members = mutableListOf<ZigErrorSetMember>()
	while (cursor.hasNext) {
		val memberRef = cursor.takeNode(NodeKind.ErrorSetMember)
		if (memberRef != null) {
			buildErrorSetMember(memberRef)?.let(members::add)
		} else {
			cursor.next()
		}
	}

	return ZigType.ErrorSet(members, ref.start, ref.width)
}

private fun ZigAstBuilder.buildErrorSetMember(ref: SyntaxRef): ZigErrorSetMember? {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName) ?: return null
	return ZigErrorSetMember(docs, name, ref.start, ref.width)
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