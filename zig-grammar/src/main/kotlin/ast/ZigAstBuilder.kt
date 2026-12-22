package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.literals.FloatDecodeResult
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.literals.QuotedIdentifierResult
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxChildCursor
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Projects a parsed Zig [SyntaxStream] into typed AST nodes and collects any
 * [DiagnosticCode.ZigAstError].
 */
internal class ZigAstBuilder(
	private val stream: SyntaxStream,
	private val source: CharSequence,
) {
	private val index = stream.index()
	private var astDiagnostics: MutableList<SyntaxDiagnostic>? = null

	private val SyntaxRef.start: CodeUnits get() = index.startOffset(this)
	private val SyntaxRef.end: CodeUnits get() = index.endOffset(this)
	private val SyntaxRef.width: CodeUnits get() = index.width(this)
	private fun SyntaxRef.text(): String = index.text(this, source)

	fun buildDocument(): ZigDocument {
		val rootRef = index.root
		val topLevelDocs = mutableListOf<String>()
		val declarations = mutableListOf<ZigDeclaration>()
		val fields = mutableListOf<ZigStructField>()
		val cursor = index.significantChildrenOf(rootRef)

		while (cursor.hasNext) {
			val child = cursor.next()!!
			when (index.kind(child)) {
				TokenKind.TopLevelDocComment -> topLevelDocs.add(stripDocComment(child, "//!"))
				NodeKind.VarDeclaration -> declarations.add(convertVarDeclaration(child))
				NodeKind.FnDeclaration -> declarations.add(convertFnDeclaration(child))
				NodeKind.TestDeclaration -> declarations.add(convertTestDeclaration(child))
				NodeKind.ComptimeDeclaration -> declarations.add(convertComptimeDeclaration(child))
				NodeKind.PlaceholderDeclaration -> declarations.add(ZigErrorDeclaration(child.start, child.width))
				NodeKind.ContainerField -> fields.add(convertStructField(child))
				else -> Unit
			}
		}

		val file = ZigFile(
			topLevelDocComments = topLevelDocs,
			declarations = declarations,
			fields = fields,
			startOffset = rootRef.start,
			width = rootRef.width,
		)
		return ZigDocument(file, collectDiagnostics())
	}

	internal fun buildRootExpression(): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val rootRef = index.root
		val exprRef = if (index.nodeKind(rootRef) == NodeKind.File) {
			index.significantChildrenOf(rootRef).skipToNode()
		} else {
			rootRef
		}
		val expr = if (exprRef != null) {
			convertExpression(exprRef)
		} else {
			ZigExpression.Error(rootRef.start, rootRef.width)
		}
		return expr to collectDiagnostics()
	}

	// region Declarations & Clauses

	private fun convertVarDeclaration(ref: SyntaxRef): ZigVarDeclaration {
		val docs = mutableListOf<String>()
		val modifiers = mutableListOf<ZigModifier>()
		val cursor = index.significantChildrenOf(ref)

		while (cursor.peekToken() == TokenKind.DocComment) {
			docs.add(stripDocComment(cursor.next()!!, "///"))
		}
		collectModifiers(cursor, modifiers)
		val header = readVarHeader(cursor)
		val initializer = if (cursor.eat(TokenKind.Assign)) {
			cursor.takeNode()?.let(::convertExpression)
		} else {
			null
		}

		return ZigVarDeclaration(
			docComments = docs,
			modifiers = modifiers,
			header = header,
			initializer = initializer,
			startOffset = ref.start,
			width = ref.width,
		)
	}

	private fun readVarHeader(cursor: SyntaxChildCursor): ZigVarHeader {
		val isConst = when {
			cursor.eat(TokenKind.ConstKeyword) -> true
			cursor.eat(TokenKind.VarKeyword) -> false
			else -> true
		}
		val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		val type = if (cursor.eat(TokenKind.Colon)) {
			cursor.takeNode()?.let(::convertExpression)
		} else {
			null
		}

		var alignment: ZigAlignment? = null
		var addrSpace: ZigExpression? = null
		var linkSection: ZigExpression? = null
		while (cursor.hasNext) {
			when (cursor.peekNode()) {
				NodeKind.Alignment -> alignment = convertAlignment(cursor.next()!!)
				NodeKind.AddrSpace -> addrSpace = convertClauseExpression(cursor.next()!!)
				NodeKind.LinkSection -> linkSection = convertClauseExpression(cursor.next()!!)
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

	private fun convertFnDeclaration(ref: SyntaxRef): ZigFnDeclaration {
		val docs = mutableListOf<String>()
		val modifiers = mutableListOf<ZigModifier>()
		val cursor = index.significantChildrenOf(ref)

		while (cursor.peekToken() == TokenKind.DocComment) {
			docs.add(stripDocComment(cursor.next()!!, "///"))
		}
		collectModifiers(cursor, modifiers)
		cursor.eat(TokenKind.FnKeyword)

		val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		val params = cursor.takeNode(NodeKind.ParameterList)?.let(::convertParameterList) ?: []

		var alignment: ZigAlignment? = null
		var addrSpace: ZigExpression? = null
		var linkSection: ZigExpression? = null
		var callConv: ZigExpression? = null
		while (cursor.hasNext) {
			when (cursor.peekNode()) {
				NodeKind.Alignment -> alignment = convertAlignment(cursor.next()!!)
				NodeKind.AddrSpace -> addrSpace = convertClauseExpression(cursor.next()!!)
				NodeKind.LinkSection -> linkSection = convertClauseExpression(cursor.next()!!)
				NodeKind.CallConv -> callConv = convertClauseExpression(cursor.next()!!)
				else -> break
			}
		}

		val bangToken = cursor.takeToken(TokenKind.ExclamationMark)
		val rawReturnType = cursor.takeNode()?.let(::convertExpression)
			?: ZigExpression.Error(ref.end, 0)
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
		val body = cursor.takeNode(NodeKind.Block)?.let(::convertBlock)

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

	private fun convertParameterList(ref: SyntaxRef): List<ZigParameter> {
		val params = mutableListOf<ZigParameter>()
		val cursor = index.significantChildrenOf(ref)
		while (cursor.hasNext) {
			val param = cursor.takeNode(NodeKind.Parameter)
			if (param != null) {
				params.add(convertParameter(param))
			} else {
				cursor.next()
			}
		}
		return params
	}

	private fun convertParameter(ref: SyntaxRef): ZigParameter {
		val cursor = index.significantChildrenOf(ref)
		if (cursor.eat(TokenKind.Ellipsis)) {
			return ZigParameter.Variadic(ref.start, ref.width)
		}

		val docs = mutableListOf<String>()
		while (cursor.peekToken() == TokenKind.DocComment) {
			docs.add(stripDocComment(cursor.next()!!, "///"))
		}

		var isNoalias = false
		var isComptime = false
		while (true) {
			when {
				cursor.eat(TokenKind.NoaliasKeyword) -> isNoalias = true
				cursor.eat(TokenKind.ComptimeKeyword) -> isComptime = true
				else -> break
			}
		}

		val name: ZigIdentifier? = when (cursor.peekToken()) {
			TokenKind.Identifier -> decodeName(cursor.next()!!)
			TokenKind.BlankIdentifier -> cursor.next()!!.let { ZigBlank(it.start, it.width) }
			else -> null
		}
		cursor.eat(TokenKind.Colon)

		val anytypeToken = cursor.takeToken(TokenKind.AnytypeKeyword)
		val type: ZigParameterType = if (anytypeToken != null) {
			ZigParameterType.Anytype(anytypeToken.start, anytypeToken.width)
		} else {
			val expr = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
			ZigParameterType.Explicit(expr)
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

	private fun convertStructField(ref: SyntaxRef): ZigStructField {
		val docs = mutableListOf<String>()
		val cursor = index.significantChildrenOf(ref)

		while (cursor.peekToken() == TokenKind.DocComment) {
			docs.add(stripDocComment(cursor.next()!!, "///"))
		}
		val isComptime = cursor.eat(TokenKind.ComptimeKeyword)

		val name: ZigIdentifier? = when (cursor.peekToken()) {
			TokenKind.Identifier -> decodeName(cursor.next()!!)
			TokenKind.BlankIdentifier -> cursor.next()!!.let { ZigBlank(it.start, it.width) }
			else -> null
		}
		cursor.eat(TokenKind.Colon)

		val type = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		val alignment = cursor.takeNode(NodeKind.Alignment)?.let(::convertAlignment)
		val defaultValue = if (cursor.eat(TokenKind.Assign)) {
			cursor.takeNode()?.let(::convertExpression)
		} else {
			null
		}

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

	private fun convertTestDeclaration(ref: SyntaxRef): ZigTestDeclaration {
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

		val body = cursor.takeNode(NodeKind.Block)?.let(::convertBlock)
			?: ZigBlock(null, [], ref.end, 0)
		return ZigTestDeclaration(name, body, ref.start, ref.width)
	}

	private fun convertComptimeDeclaration(ref: SyntaxRef): ZigComptimeDeclaration {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.ComptimeKeyword)
		val body = cursor.takeNode(NodeKind.Block)?.let(::convertBlock)
			?: ZigBlock(null, [], ref.end, 0)
		return ZigComptimeDeclaration(body, ref.start, ref.width)
	}

	private fun collectModifiers(
		cursor: SyntaxChildCursor,
		out: MutableList<ZigModifier>,
	) {
		while (true) {
			when (cursor.peekToken()) {
				TokenKind.PubKeyword -> cursor.next()!!.let { out.add(ZigModifier.Pub(it.start, it.width)) }
				TokenKind.ExportKeyword -> cursor.next()!!.let { out.add(ZigModifier.Export(it.start, it.width)) }
				TokenKind.InlineKeyword -> cursor.next()!!.let { out.add(ZigModifier.Inline(it.start, it.width)) }
				TokenKind.NoinlineKeyword -> cursor.next()!!.let { out.add(ZigModifier.Noinline(it.start, it.width)) }
				TokenKind.ThreadlocalKeyword -> cursor.next()!!.let { out.add(ZigModifier.Threadlocal(it.start, it.width)) }
				TokenKind.ComptimeKeyword -> cursor.next()!!.let { out.add(ZigModifier.Comptime(it.start, it.width)) }
				TokenKind.ExternKeyword -> {
					val externToken = cursor.next()!!
					val libToken = cursor.takeToken(TokenKind.StringLiteral)
					val library = libToken?.let { LiteralDecoder.decodeStringBytes(it.text())?.let(ZigByteString::wrapTrusted) }
					val endOffset = libToken?.end ?: externToken.end
					out.add(ZigModifier.Extern(library, externToken.start, endOffset - externToken.start))
				}
				else -> break
			}
		}
	}

	private fun convertAlignment(ref: SyntaxRef): ZigAlignment {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.AlignKeyword)
		cursor.eat(TokenKind.LeftParen)
		val expr = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		var bitOffset: ZigExpression? = null
		var hostSize: ZigExpression? = null
		if (cursor.eat(TokenKind.Colon)) {
			bitOffset = cursor.takeNode()?.let(::convertExpression)
			if (cursor.eat(TokenKind.Colon)) {
				hostSize = cursor.takeNode()?.let(::convertExpression)
			}
		}
		return ZigAlignment(expr, bitOffset, hostSize, ref.start, ref.width)
	}

	private fun convertClauseExpression(ref: SyntaxRef): ZigExpression {
		val expr = index.significantChildrenOf(ref).skipToNode()
		return if (expr != null) convertExpression(expr) else ZigExpression.Error(ref.end, 0)
	}

	// endregion

	// region Blocks & Statements

	private fun convertBlock(ref: SyntaxRef): ZigBlock {
		var label: ZigName? = null
		val statements = mutableListOf<ZigStatement>()
		val cursor = index.significantChildrenOf(ref)

		while (cursor.hasNext) {
			val child = cursor.next()!!
			when (index.nodeKind(child)) {
				NodeKind.LabelDeclaration -> label = convertLabelName(child)
				NodeKind.VarDeclaration -> statements.add(convertVarDeclaration(child))
				NodeKind.ExpressionStatement -> {
					val inner = index.significantChildrenOf(child).takeNode()
					val expr = if (inner != null) {
						convertExpression(inner)
					} else {
						ZigExpression.Error(child.start, child.width)
					}
					statements.add(ZigStatement.Expression(expr, child.start, child.width))
				}
				NodeKind.PlaceholderStatement -> statements.add(ZigStatement.Error(child.start, child.width))
				null -> Unit
				else -> statements.add(
					ZigStatement.Expression(convertExpression(child), child.start, child.width)
				)
			}
		}

		return ZigBlock(label, statements, ref.start, ref.width)
	}

	private fun convertLabelName(ref: SyntaxRef): ZigName? {
		val cursor = index.significantChildrenOf(ref)
		while (cursor.hasNext) {
			val token = cursor.takeToken(TokenKind.Identifier)
			if (token != null) return decodeName(token)
			cursor.next()
		}
		return null
	}

	// endregion

	// region Expressions & Literals

	internal fun convertExpression(ref: SyntaxRef): ZigExpression = when (index.nodeKind(ref)) {
		NodeKind.GroupedExpression -> {
			val cursor = index.significantChildrenOf(ref)
			cursor.eat(TokenKind.LeftParen)
			val inner = cursor.takeNode()
			if (inner != null) convertExpression(inner) else ZigExpression.Error(ref.start, ref.width)
		}

		NodeKind.IdentifierExpression -> convertIdentifierExpression(ref)
		NodeKind.DotIdentifierExpression -> convertDotIdentifier(ref)
		NodeKind.ErrorAccessExpression -> convertErrorAccess(ref)
		NodeKind.UnreachableExpression -> ZigExpression.Unreachable(ref.start, ref.width)
		NodeKind.ErrorUnionExpression -> convertErrorUnion(ref)
		NodeKind.LiteralExpression -> convertLiteral(ref)
		NodeKind.UnaryExpression -> convertUnary(ref)
		NodeKind.ComptimeExpression -> convertKeywordUnary(ref, TokenKind.ComptimeKeyword, ZigUnaryOperator.Comptime)
		NodeKind.NosuspendExpression -> convertKeywordUnary(ref, TokenKind.NosuspendKeyword, ZigUnaryOperator.Nosuspend)
		NodeKind.BinaryExpression -> convertBinary(ref)
		NodeKind.DereferenceExpression -> convertPostfix(ref, ZigPostfixOperator.Dereference)
		NodeKind.OptionalUnwrapExpression -> convertPostfix(ref, ZigPostfixOperator.OptionalUnwrap)
		NodeKind.FieldAccessExpression -> convertFieldAccess(ref)
		NodeKind.IndexExpression -> convertIndex(ref)
		NodeKind.SliceExpression -> convertSlice(ref)
		NodeKind.CallExpression -> convertCall(ref)
		NodeKind.BuiltinCallExpression -> convertBuiltinCall(ref)
		NodeKind.InitializerExpression -> convertInitializer(ref)
		NodeKind.Assignment -> convertAssignment(ref)
		NodeKind.DestructuringAssignment -> convertDestructuringAssignment(ref)
		NodeKind.Block -> convertBlock(ref)
		NodeKind.PlaceholderExpression -> ZigExpression.Error(ref.start, ref.width)
		else -> ZigExpression.Error(ref.start, ref.width)
	}

	private fun convertIdentifierExpression(ref: SyntaxRef): ZigExpression {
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

	private fun convertDotIdentifier(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.Dot)
		val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		return ZigExpression.DotIdentifier(name, ref.start, ref.width)
	}

	private fun convertErrorAccess(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.ErrorKeyword)
		cursor.eat(TokenKind.Dot)
		val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		return ZigExpression.ErrorAccess(name, ref.start, ref.width)
	}

	private fun convertErrorUnion(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val errorSet = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		cursor.eat(TokenKind.ExclamationMark)
		val payload = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.ErrorUnion(errorSet, payload, ref.start, ref.width)
	}

	private fun convertUnary(ref: SyntaxRef): ZigExpression {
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
		val operand = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.Unary(operator, operand, ref.start, ref.width)
	}

	private fun convertKeywordUnary(
		ref: SyntaxRef,
		keyword: TokenKind,
		operator: ZigUnaryOperator,
	): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(keyword)
		val operand = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.Unary(operator, operand, ref.start, ref.width)
	}

	private fun convertBinary(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val left = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		val opToken = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)

		if (index.tokenKind(opToken) == TokenKind.CatchKeyword) {
			val payload = cursor.takeNode(NodeKind.Payload)?.let(::convertSingleIdentifierPayload)
			val fallback = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
			return ZigExpression.Catch(left, payload, fallback, ref.start, ref.width)
		}

		// Parser recovers `a && b` by emitting two adjacent BitwiseAnd tokens.
		val operator = if (index.tokenKind(opToken) == TokenKind.BitwiseAnd && cursor.eat(TokenKind.BitwiseAnd)) {
			ZigBinaryOperator.And
		} else {
			mapBinaryOperator(index.tokenKind(opToken)) ?: return ZigExpression.Error(ref.start, ref.width)
		}
		val right = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.Binary(left, operator, right, ref.start, ref.width)
	}

	private fun convertSingleIdentifierPayload(ref: SyntaxRef): ZigIdentifier? {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.BitwiseOr)
		return when (cursor.peekToken()) {
			TokenKind.Identifier -> decodeName(cursor.next()!!)
			TokenKind.BlankIdentifier -> cursor.next()!!.let { ZigBlank(it.start, it.width) }
			else -> null
		}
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

	private fun convertPostfix(ref: SyntaxRef, operator: ZigPostfixOperator): ZigExpression {
		val target = index.significantChildrenOf(ref).takeNode()?.let(::convertExpression)
			?: ZigExpression.Error(ref.start, 0)
		return ZigExpression.Postfix(target, operator, ref.start, ref.width)
	}

	private fun convertFieldAccess(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val target = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		cursor.eat(TokenKind.Dot)
		val field = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		return ZigExpression.FieldAccess(target, field, ref.start, ref.width)
	}

	private fun convertIndex(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val target = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		cursor.eat(TokenKind.LeftBracket)
		val indexExpr = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.Index(target, indexExpr, ref.start, ref.width)
	}

	private fun convertSlice(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val target = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		cursor.eat(TokenKind.LeftBracket)
		val start = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		cursor.eat(TokenKind.Range)
		val end = cursor.takeNode()?.let(::convertExpression)
		val sentinel = if (cursor.eat(TokenKind.Colon)) {
			cursor.takeNode()?.let(::convertExpression)
		} else {
			null
		}
		return ZigExpression.Slice(target, start, end, sentinel, ref.start, ref.width)
	}

	private fun convertCall(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val callee = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		val arguments = cursor.takeNode(NodeKind.ArgumentList)?.let(::convertArgumentList) ?: []
		return ZigExpression.Call(callee, arguments, ref.start, ref.width)
	}

	private fun convertBuiltinCall(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val name = cursor.takeToken(TokenKind.BuiltinIdentifier)?.text()?.removePrefix("@") ?: ""
		val arguments = cursor.takeNode(NodeKind.ArgumentList)?.let(::convertArgumentList) ?: []
		return ZigExpression.BuiltinCall(name, arguments, ref.start, ref.width)
	}

	private fun convertArgumentList(ref: SyntaxRef): List<ZigExpression> {
		val arguments = mutableListOf<ZigExpression>()
		val cursor = index.significantChildrenOf(ref)
		while (cursor.hasNext) {
			val arg = cursor.takeNode()
			if (arg != null) {
				arguments.add(convertExpression(arg))
			} else {
				cursor.next()
			}
		}
		return arguments
	}

	private fun convertInitializer(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val type = if (cursor.eat(TokenKind.Dot)) {
			null
		} else {
			cursor.takeNode()?.let(::convertExpression)
		}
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
				entries.add(convertFieldInitializer(child))
				hasField = true
				if (hasPositional && !reportedMixed) {
					report(DiagnosticCode.ZigAstError.MixedInitializerEntries, child.start, child.width)
					reportedMixed = true
				}
			} else {
				entries.add(ZigInitializerEntry.Positional(convertExpression(child)))
				hasPositional = true
				if (hasField && !reportedMixed) {
					report(DiagnosticCode.ZigAstError.MixedInitializerEntries, child.start, child.width)
					reportedMixed = true
				}
			}
		}

		return ZigExpression.Initializer(type, entries, ref.start, ref.width)
	}

	private fun convertFieldInitializer(ref: SyntaxRef): ZigInitializerEntry.Field {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.Dot)
		val name = cursor.takeToken(TokenKind.Identifier)?.let(::decodeName)
		cursor.eat(TokenKind.Assign)
		val value = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigInitializerEntry.Field(name, value, ref.start, ref.width)
	}

	private fun convertAssignment(ref: SyntaxRef): ZigExpression {
		val cursor = index.significantChildrenOf(ref)
		val target = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.start, 0)
		val opToken = cursor.next() ?: return ZigExpression.Error(ref.start, ref.width)
		val value = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)

		val tokenKind = index.tokenKind(opToken)
		if (tokenKind == TokenKind.Assign) {
			return ZigExpression.Assignment(target, value, ref.start, ref.width)
		}
		val operator = mapCompoundAssignmentOperator(tokenKind)
			?: return ZigExpression.Error(ref.start, ref.width)
		return ZigExpression.CompoundAssignment(target, operator, value, ref.start, ref.width)
	}

	private fun convertDestructuringAssignment(ref: SyntaxRef): ZigExpression {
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
				val header = readVarHeader(index.significantChildrenOf(child))
				targets.add(ZigDestructuringTarget.VarBinding(header, child.start, child.width))
			} else {
				targets.add(ZigDestructuringTarget.Expression(convertExpression(child)))
			}
		}

		val value = cursor.takeNode()?.let(::convertExpression) ?: ZigExpression.Error(ref.end, 0)
		return ZigExpression.DestructuringAssignment(targets, value, ref.start, ref.width)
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

	private fun convertLiteral(ref: SyntaxRef): ZigExpression {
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

	// endregion

	// region Helpers

	private fun decodeName(token: SyntaxRef): ZigName? {
		if (index.isSynthetic(token)) return null
		val raw = token.text()
		if (!raw.startsWith("@\"")) {
			return ZigName(raw, isQuoted = false, startOffset = token.start, width = token.width)
		}

		return when (val decoded = LiteralDecoder.decodeQuotedIdentifier(raw)) {
			is QuotedIdentifierResult.Ok ->
				ZigName(decoded.text, isQuoted = true, startOffset = token.start, width = token.width)
			QuotedIdentifierResult.NullByte -> {
				report(DiagnosticCode.ZigAstError.NullByteInIdentifier, token.start, token.width)
				null
			}
			QuotedIdentifierResult.InvalidUtf8 -> {
				report(DiagnosticCode.ZigAstError.InvalidUtf8Identifier, token.start, token.width)
				null
			}
			QuotedIdentifierResult.Malformed -> null
		}
	}

	private fun stripDocComment(token: SyntaxRef, prefix: String): String =
		token.text().removePrefix(prefix)

	private fun report(code: DiagnosticCode.ZigAstError, startOffset: CodeUnits, width: CodeUnits) {
		val list = astDiagnostics ?: mutableListOf<SyntaxDiagnostic>().also { astDiagnostics = it }
		list.add(SyntaxDiagnostic(code, startOffset, width))
	}

	private fun collectDiagnostics(): List<SyntaxDiagnostic> {
		val extra = astDiagnostics ?: return stream.diagnostics
		return stream.diagnostics + extra
	}

	// endregion
}