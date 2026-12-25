package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.*
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxChildCursor
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.TokenKind

internal fun ZigAstBuilder.buildFile(ref: SyntaxRef): ZigFile {
	val topLevelDocs = mutableListOf<String>()
	val declarations = mutableListOf<ZigDeclaration>()
	val fields = mutableListOf<ZigStructField>()
	val cursor = index.significantChildrenOf(ref)

	while (cursor.hasNext) {
		val child = cursor.next()!!
		when (index.kind(child)) {
			TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
			NodeKind.VarDeclaration -> declarations.add(buildVarDeclaration(child))
			NodeKind.FnDeclaration -> declarations.add(buildFnDeclaration(child))
			NodeKind.TestDeclaration -> declarations.add(buildTestDeclaration(child))
			NodeKind.ComptimeDeclaration -> declarations.add(buildComptimeDeclaration(child))
			NodeKind.PlaceholderDeclaration -> declarations.add(ZigErrorDeclaration(child.start, child.width))
			NodeKind.ContainerField -> fields.add(buildStructField(child))
			else -> Unit
		}
	}

	return ZigFile(
		topLevelDocComments = topLevelDocs,
		declarations = declarations,
		fields = fields,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.buildVarDeclaration(ref: SyntaxRef): ZigVarDeclaration {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val modifiers = takeModifiers(cursor)
	val header = takeVarHeader(cursor)
	val initializer = cursor.takeExpressionAfter(TokenKind.Assign)

	return ZigVarDeclaration(
		docComments = docs,
		modifiers = modifiers,
		header = header,
		initializer = initializer,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.takeVarHeader(cursor: SyntaxChildCursor): ZigVarHeader {
	val isConst = when {
		cursor.eat(TokenKind.ConstKeyword) -> true
		cursor.eat(TokenKind.VarKeyword) -> false
		else -> true
	}
	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	val type = cursor.takeExpressionAfter(TokenKind.Colon)

	var alignment: ZigAlignment? = null
	var addrSpace: ZigExpression? = null
	var linkSection: ZigExpression? = null
	while (cursor.hasNext) {
		when (cursor.peekNode()) {
			NodeKind.Alignment -> alignment = buildAlignment(cursor.next()!!)
			NodeKind.AddrSpace -> addrSpace = buildClauseExpression(cursor.next()!!)
			NodeKind.LinkSection -> linkSection = buildClauseExpression(cursor.next()!!)
			else -> break
		}
	}

	return ZigVarHeader(
		isConst = isConst,
		name = name,
		type = type,
		alignment = alignment,
		addrSpace = addrSpace,
		linkSection = linkSection,
	)
}

internal fun ZigAstBuilder.buildFnDeclaration(ref: SyntaxRef): ZigFnDeclaration {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val modifiers = takeModifiers(cursor)
	cursor.eat(TokenKind.FnKeyword)

	val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
	val params = cursor.takeNode(NodeKind.ParameterList)?.let(::buildParameterList) ?: []

	var alignment: ZigAlignment? = null
	var addrSpace: ZigExpression? = null
	var linkSection: ZigExpression? = null
	var callConv: ZigExpression? = null
	while (cursor.hasNext) {
		when (cursor.peekNode()) {
			NodeKind.Alignment -> alignment = buildAlignment(cursor.next()!!)
			NodeKind.AddrSpace -> addrSpace = buildClauseExpression(cursor.next()!!)
			NodeKind.LinkSection -> linkSection = buildClauseExpression(cursor.next()!!)
			NodeKind.CallConv -> callConv = buildClauseExpression(cursor.next()!!)
			else -> break
		}
	}

	val bangToken = cursor.takeToken(TokenKind.ExclamationMark)
	val rawReturnType = cursor.takeExpressionOrError(ref.end)
	val returnType = if (bangToken != null) {
		ZigExpression.ErrorUnion(
			errorSet = null,
			payload = rawReturnType,
			startOffset = bangToken.start,
			width = rawReturnType.endOffset - bangToken.start,
		)
	} else {
		rawReturnType
	}
	val body = cursor.takeNode(NodeKind.Block)?.let(::buildBlock)

	return ZigFnDeclaration(
		docComments = docs,
		modifiers = modifiers,
		name = name,
		parameters = params,
		alignment = alignment,
		addrSpace = addrSpace,
		linkSection = linkSection,
		callConv = callConv,
		returnType = returnType,
		body = body,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.buildParameterList(ref: SyntaxRef): List<ZigParameter> =
	index.significantChildrenOf(ref).mapNodes(NodeKind.Parameter, ::buildParameter)

private fun ZigAstBuilder.buildParameter(ref: SyntaxRef): ZigParameter {
	val cursor = index.significantChildrenOf(ref)
	if (cursor.eat(TokenKind.Ellipsis)) {
		return ZigParameter.Variadic(ref.start, ref.width)
	}

	val docs = cursor.takeDocComments()
	var isNoalias = false
	var isComptime = false
	while (true) {
		when {
			cursor.eat(TokenKind.NoaliasKeyword) -> isNoalias = true
			cursor.eat(TokenKind.ComptimeKeyword) -> isComptime = true
			else -> break
		}
	}

	val name = cursor.takeIdentifier()
	cursor.eat(TokenKind.Colon)

	val anytypeToken = cursor.takeToken(TokenKind.AnytypeKeyword)
	val type: ZigParameterType = if (anytypeToken != null) {
		ZigParameterType.Anytype(anytypeToken.start, anytypeToken.width)
	} else {
		ZigParameterType.Explicit(cursor.takeExpressionOrError(ref.end))
	}

	return ZigParameter.Regular(
		docComments = docs,
		isNoalias = isNoalias,
		isComptime = isComptime,
		name = name,
		type = type,
		startOffset = ref.start,
		width = ref.width,
	)
}

internal fun ZigAstBuilder.buildStructField(ref: SyntaxRef): ZigStructField {
	val cursor = index.significantChildrenOf(ref)
	val docs = cursor.takeDocComments()
	val isComptime = cursor.eat(TokenKind.ComptimeKeyword)
	val name = cursor.takeIdentifier()
	cursor.eat(TokenKind.Colon)

	val type = cursor.takeExpressionOrError(ref.end)
	val alignment = cursor.takeNode(NodeKind.Alignment)?.let(::buildAlignment)
	val defaultValue = cursor.takeExpressionAfter(TokenKind.Assign)

	return ZigStructField(
		docComments = docs,
		isComptime = isComptime,
		name = name,
		type = type,
		alignment = alignment,
		defaultValue = defaultValue,
		startOffset = ref.start,
		width = ref.width,
	)
}

private fun ZigAstBuilder.buildTestDeclaration(ref: SyntaxRef): ZigTestDeclaration {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.TestKeyword)

	val name: ZigTestName? = when (cursor.peekToken()) {
		TokenKind.StringLiteral -> {
			val token = cursor.next()!!
			LiteralDecoder.decodeStringBytes(token.text())?.let {
				ZigTestName.StringLiteral(ZigByteString.wrapTrusted(it), token.start, token.width)
			}
		}

		TokenKind.Identifier -> decodeName(cursor.next()!!)?.let(ZigTestName::Identifier)
		else -> null
	}

	val body = cursor.takeNode(NodeKind.Block)?.let(::buildBlock)
		?: ZigBlock(null, [], ref.end, 0)
	return ZigTestDeclaration(name, body, ref.start, ref.width)
}

private fun ZigAstBuilder.buildComptimeDeclaration(ref: SyntaxRef): ZigComptimeDeclaration {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.ComptimeKeyword)
	val body = cursor.takeNode(NodeKind.Block)?.let(::buildBlock)
		?: ZigBlock(null, [], ref.end, 0)
	return ZigComptimeDeclaration(body, ref.start, ref.width)
}

private fun ZigAstBuilder.takeModifiers(cursor: SyntaxChildCursor): List<ZigModifier> {
	var modifiers: MutableList<ZigModifier>? = null
	while (true) {
		val modifier: ZigModifier = when (cursor.peekToken()) {
			TokenKind.PubKeyword -> cursor.next()!!.let { ZigModifier.Pub(it.start, it.width) }
			TokenKind.ExportKeyword -> cursor.next()!!.let { ZigModifier.Export(it.start, it.width) }
			TokenKind.InlineKeyword -> cursor.next()!!.let { ZigModifier.Inline(it.start, it.width) }
			TokenKind.NoinlineKeyword -> cursor.next()!!.let { ZigModifier.Noinline(it.start, it.width) }
			TokenKind.ThreadlocalKeyword -> cursor.next()!!.let { ZigModifier.Threadlocal(it.start, it.width) }
			TokenKind.ComptimeKeyword -> cursor.next()!!.let { ZigModifier.Comptime(it.start, it.width) }
			TokenKind.ExternKeyword -> {
				val externToken = cursor.next()!!
				val libToken = cursor.takeToken(TokenKind.StringLiteral)
				val library = libToken?.let { LiteralDecoder.decodeStringBytes(it.text())?.let(ZigByteString::wrapTrusted) }
				val endOffset = libToken?.end ?: externToken.end
				ZigModifier.Extern(library, externToken.start, endOffset - externToken.start)
			}

			else -> break
		}
		(modifiers ?: mutableListOf<ZigModifier>().also { modifiers = it }).add(modifier)
	}
	return modifiers ?: []
}

internal fun ZigAstBuilder.buildAlignment(ref: SyntaxRef): ZigAlignment {
	val cursor = index.significantChildrenOf(ref)
	cursor.eat(TokenKind.AlignKeyword)
	cursor.eat(TokenKind.LeftParen)
	val expr = cursor.takeExpressionOrError(ref.end)
	var bitOffset: ZigExpression? = null
	var hostSize: ZigExpression? = null
	if (cursor.eat(TokenKind.Colon)) {
		bitOffset = cursor.takeExpression()
		hostSize = cursor.takeExpressionAfter(TokenKind.Colon)
	}
	return ZigAlignment(expr, bitOffset, hostSize, ref.start, ref.width)
}

internal fun ZigAstBuilder.buildClauseExpression(ref: SyntaxRef): ZigExpression {
	val expr = index.significantChildrenOf(ref).skipToNode()
	return if (expr != null) buildExpression(expr) else ZigExpression.Error(ref.end, 0)
}