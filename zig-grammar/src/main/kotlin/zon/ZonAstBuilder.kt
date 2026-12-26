package com.zigocracy.sdk.zig.zon

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.literals.FloatDecodeResult
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.literals.QuotedIdentifierResult
import com.zigocracy.sdk.zig.literals.StringDecodeResult
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxRef
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.CodeUnits
import java.math.BigInteger

/**
 * Projects a ZON [SyntaxStream] (produced by [Parser.parseZon][com.zigocracy.sdk.zig.parser.Parser.parseZon])
 * into a typed, error-tolerant [ZonDocument].
 *
 * @param source The original source text that produced this stream.
 */
fun SyntaxStream.toZonAst(source: CharSequence): ZonDocument =
	ZonAstBuilder(this, source).build()

private class ZonAstBuilder(
	private val stream: SyntaxStream,
	private val source: CharSequence,
) {
	private val index = stream.index()
	private var zonDiagnostics: MutableList<SyntaxDiagnostic>? = null

	private val SyntaxRef.start: CodeUnits get() = index.startOffset(this)
	private val SyntaxRef.end: CodeUnits get() = index.endOffset(this)
	private val SyntaxRef.width: CodeUnits get() = index.width(this)
	private fun SyntaxRef.text(): String = index.text(this, source)

	fun build(): ZonDocument {
		val rootRef = index.root
		val rootExpr = index.significantChildrenOf(rootRef).skipToNode()
		val root = if (rootExpr != null) {
			convertExpression(rootExpr)
		} else {
			ZonError(rootRef.start, rootRef.width)
		}

		val extra = zonDiagnostics
		val diagnostics = if (extra == null) stream.diagnostics else stream.diagnostics + extra
		return ZonDocument(root, diagnostics)
	}

	private fun convertExpression(ref: SyntaxRef): ZonValue = when (index.nodeKind(ref)) {
		NodeKind.PlaceholderExpression -> ZonError(ref.start, ref.width)
		NodeKind.IdentifierExpression -> convertIdentifier(ref)
		NodeKind.LiteralExpression -> convertLiteral(ref)
		NodeKind.UnaryExpression -> convertUnary(ref)
		NodeKind.DotIdentifierExpression -> convertEnumLiteral(ref)
		NodeKind.InitializerExpression -> convertInitializer(ref)
		else -> unsupported(ref)
	}

	private fun convertIdentifier(ref: SyntaxRef): ZonValue = when (ref.text()) {
		"true" -> ZonBoolean(true, ref.start, ref.width)
		"false" -> ZonBoolean(false, ref.start, ref.width)
		"null" -> ZonNull(ref.start, ref.width)
		"inf" -> ZonFloat.Infinity(isNegative = false, ref.start, ref.width)
		"nan" -> ZonFloat.NaN(ref.start, ref.width)
		else -> unsupported(ref)
	}

	private fun convertLiteral(ref: SyntaxRef): ZonValue {
		val cursor = index.significantChildrenOf(ref)
		val first = cursor.next() ?: return ZonError(ref.start, ref.width)

		return when (index.tokenKind(first)) {
			TokenKind.StringLiteral -> convertStringToken(first, ref)

			TokenKind.MultilineStringPart -> {
				val parts = mutableListOf(first.text())
				while (cursor.hasNext) {
					val part = cursor.takeToken(TokenKind.MultilineStringPart) ?: break
					parts.add(part.text())
				}
				ZonString(LiteralDecoder.decodeMultilineString(parts), ref.start, ref.width)
			}

			TokenKind.CharLiteral -> {
				val cp = LiteralDecoder.decodeChar(first.text()) ?: return ZonError(ref.start, ref.width)
				ZonChar(cp, ref.start, ref.width)
			}

			TokenKind.IntegerLiteral -> {
				val value = LiteralDecoder.decodeInteger(first.text()) ?: return ZonError(ref.start, ref.width)
				ZonInteger(value, ref.start, ref.width)
			}

			TokenKind.FloatLiteral -> when (val decoded = LiteralDecoder.decodeFloat(first.text())) {
				is FloatDecodeResult.Ok -> ZonFloat.Finite(decoded.value, ref.start, ref.width)
				FloatDecodeResult.ExponentOutOfRange, FloatDecodeResult.Malformed -> ZonError(ref.start, ref.width)
			}

			else -> unsupported(ref)
		}
	}

	private fun convertStringToken(token: SyntaxRef, node: SyntaxRef): ZonValue =
		when (val decoded = LiteralDecoder.decodeString(token.text())) {
			is StringDecodeResult.Ok -> ZonString(decoded.text, node.start, node.width)
			StringDecodeResult.InvalidUtf8 -> {
				report(DiagnosticCode.ZonError.InvalidUtf8String, node.start, node.width)
				ZonError(node.start, node.width)
			}
			StringDecodeResult.Malformed -> ZonError(node.start, node.width)
		}

	private fun convertUnary(ref: SyntaxRef): ZonValue {
		val cursor = index.significantChildrenOf(ref)
		if (!cursor.eat(TokenKind.Minus)) return unsupported(ref)

		val operand = cursor.takeNode() ?: return ZonError(ref.start, ref.width)
		if (cursor.skipToNode() != null) return ZonError(ref.start, ref.width)

		return when (index.nodeKind(operand)) {
			NodeKind.IdentifierExpression -> when (operand.text()) {
				"inf" -> ZonFloat.Infinity(isNegative = true, ref.start, ref.width)
				"nan" -> {
					report(DiagnosticCode.ZonError.NegativeNaN, ref.start, ref.width)
					ZonError(ref.start, ref.width)
				}
				else -> unsupported(ref)
			}

			NodeKind.LiteralExpression -> convertNegatedLiteral(operand, ref)
			else -> unsupported(ref)
		}
	}

	private fun convertNegatedLiteral(operand: SyntaxRef, unaryRef: SyntaxRef): ZonValue {
		val token = index.significantChildrenOf(operand).next()
			?: return ZonError(unaryRef.start, unaryRef.width)

		return when (index.tokenKind(token)) {
			TokenKind.IntegerLiteral -> {
				val value = LiteralDecoder.decodeInteger(token.text())
					?: return ZonError(unaryRef.start, unaryRef.width)
				if (value == BigInteger.ZERO) {
					report(DiagnosticCode.ZonError.NegativeZero, unaryRef.start, unaryRef.width)
					return ZonError(unaryRef.start, unaryRef.width)
				}
				ZonInteger(value.negate(), unaryRef.start, unaryRef.width)
			}

			TokenKind.FloatLiteral -> when (val decoded = LiteralDecoder.decodeFloat(token.text())) {
				is FloatDecodeResult.Ok -> ZonFloat.Finite(decoded.value.negate(), unaryRef.start, unaryRef.width)
				FloatDecodeResult.ExponentOutOfRange, FloatDecodeResult.Malformed -> ZonError(unaryRef.start, unaryRef.width)
			}

			else -> unsupported(unaryRef)
		}
	}

	private fun convertEnumLiteral(ref: SyntaxRef): ZonValue {
		val cursor = index.significantChildrenOf(ref)
		cursor.eat(TokenKind.Dot)
		val nameToken = cursor.takeToken(TokenKind.Identifier) ?: return ZonError(ref.start, ref.width)
		val name = decodeIdentifierToken(nameToken) ?: return ZonError(ref.start, ref.width)
		return ZonEnumLiteral(name, ref.start, ref.width)
	}

	private fun convertInitializer(ref: SyntaxRef): ZonValue {
		val entries = significantNodesOf(ref)
		if (entries.isEmpty()) return ZonEmpty(ref.start, ref.width)

		val hasFields = entries.any { index.nodeKind(it) == NodeKind.FieldInitializer }
		val hasPositional = entries.any { index.nodeKind(it) != NodeKind.FieldInitializer }
		if (hasFields && hasPositional) {
			report(DiagnosticCode.ZonError.MixedContainerEntries, ref.start, ref.width)
			return ZonError(ref.start, ref.width)
		}

		return if (hasFields) {
			convertStruct(entries, ref)
		} else {
			ZonTuple(entries.map(::convertExpression), ref.start, ref.width)
		}
	}

	private fun convertStruct(entries: List<SyntaxRef>, container: SyntaxRef): ZonStruct {
		val seenNames = HashSet<String>(entries.size)
		val fields = ArrayList<ZonField>(entries.size)

		for (entry in entries) {
			val cursor = index.significantChildrenOf(entry)
			cursor.eat(TokenKind.Dot)
			val nameToken = cursor.takeToken(TokenKind.Identifier)
			val name = nameToken?.let(::decodeIdentifierToken)
			if (nameToken != null && name != null && !seenNames.add(name)) {
				report(DiagnosticCode.ZonError.DuplicateField(name), nameToken.start, nameToken.width)
			}

			cursor.eat(TokenKind.Assign)
			val valueNode = cursor.takeNode()
			val value = if (valueNode != null) {
				convertExpression(valueNode)
			} else {
				ZonError(entry.end, 0)
			}

			if (nameToken != null && name != null) {
				fields.add(
					ZonField(
						name = name,
						value = value,
						nameStartOffset = nameToken.start,
						nameWidth = nameToken.width,
						startOffset = entry.start,
						width = entry.width,
					)
				)
			}
		}

		return ZonStruct(fields, container.start, container.width)
	}

	private fun decodeIdentifierToken(token: SyntaxRef): String? {
		if (index.isSynthetic(token)) return null
		val raw = token.text()
		if (!raw.startsWith("@\"")) return raw

		return when (val decoded = LiteralDecoder.decodeQuotedIdentifier(raw)) {
			is QuotedIdentifierResult.Ok -> decoded.text
			QuotedIdentifierResult.NullByte -> {
				report(DiagnosticCode.ZonError.NullByteInIdentifier, token.start, token.width)
				null
			}
			QuotedIdentifierResult.InvalidUtf8, QuotedIdentifierResult.Malformed -> null
		}
	}

	private fun significantNodesOf(node: SyntaxRef): List<SyntaxRef> {
		val nodes = mutableListOf<SyntaxRef>()
		val cursor = index.significantChildrenOf(node)
		while (cursor.hasNext) {
			val child = cursor.skipToNode() ?: break
			nodes.add(child)
		}
		return nodes
	}

	private fun unsupported(ref: SyntaxRef): ZonError {
		report(DiagnosticCode.ZonError.UnsupportedExpression, ref.start, ref.width)
		return ZonError(ref.start, ref.width)
	}

	private fun report(code: DiagnosticCode.ZonError, startOffset: CodeUnits, width: CodeUnits) {
		val list = zonDiagnostics ?: mutableListOf<SyntaxDiagnostic>().also { zonDiagnostics = it }
		list.add(SyntaxDiagnostic(code, startOffset, width))
	}
}