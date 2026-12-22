package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.literals.FloatDecodeResult
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.literals.QuotedIdentifierResult
import com.zigocracy.sdk.zig.syntax.NodeKind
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
	private val SyntaxRef.width: CodeUnits get() = index.width(this)
	private fun SyntaxRef.text(): String = index.text(this, source)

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

	// region Blocks & Statements

	private fun convertBlock(ref: SyntaxRef): ZigBlock {
		var label: ZigName? = null
		val statements = mutableListOf<ZigStatement>()
		val cursor = index.significantChildrenOf(ref)

		while (cursor.hasNext) {
			val child = cursor.next()!!
			when (index.nodeKind(child)) {
				NodeKind.LabelDeclaration -> label = convertLabelName(child)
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
		NodeKind.LiteralExpression -> convertLiteral(ref)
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