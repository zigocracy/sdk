package com.zigocracy.sdk.zig.zon

import com.zigocracy.sdk.zig.cst.CstNode
import com.zigocracy.sdk.zig.cst.CstToken
import com.zigocracy.sdk.zig.cst.toCst
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.syntax.NodeKind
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
	private val diagnostics = stream.diagnostics.toMutableList()

	fun build(): ZonDocument {
		val fileNode = stream.toCst()
		val rootExpr = fileNode.significantNodes().firstOrNull()
		val root = if (rootExpr != null) {
			convertExpression(rootExpr)
		} else {
			ZonError(fileNode.startOffset, fileNode.width)
		}

		return ZonDocument(root, diagnostics)
	}

	private fun convertExpression(node: CstNode): ZonValue = when (node.kind) {
		NodeKind.PlaceholderExpression -> ZonError(node.startOffset, node.width)
		NodeKind.IdentifierExpression -> convertIdentifier(node)
		NodeKind.LiteralExpression -> convertLiteral(node)
		NodeKind.UnaryExpression -> convertUnary(node)
		NodeKind.DotIdentifierExpression -> convertEnumLiteral(node)
		NodeKind.InitializerExpression -> convertInitializer(node)
		else -> unsupported(node)
	}

	private fun convertIdentifier(node: CstNode): ZonValue = when (node.text(source)) {
		"true" -> ZonBoolean(true, node.startOffset, node.width)
		"false" -> ZonBoolean(false, node.startOffset, node.width)
		"null" -> ZonNull(node.startOffset, node.width)
		"inf" -> ZonFloat.Infinity(isNegative = false, node.startOffset, node.width)
		"nan" -> ZonFloat.NaN(node.startOffset, node.width)
		else -> unsupported(node)
	}

	private fun convertLiteral(node: CstNode): ZonValue {
		val tokens = node.significantTokens()
		val first = tokens.firstOrNull() ?: return ZonError(node.startOffset, node.width)

		return when (first.kind) {
			TokenKind.StringLiteral -> convertStringToken(first, node)

			TokenKind.MultilineStringPart -> {
				val parts = tokens
					.filter { it.kind == TokenKind.MultilineStringPart }
					.map { it.text(source) }
				ZonString(LiteralDecoder.decodeMultilineString(parts), node.startOffset, node.width)
			}

			TokenKind.CharLiteral -> {
				val cp = LiteralDecoder.decodeChar(first.text(source))
					?: return ZonError(node.startOffset, node.width)
				ZonChar(cp, node.startOffset, node.width)
			}

			TokenKind.IntegerLiteral -> {
				val value = LiteralDecoder.decodeInteger(first.text(source))
					?: return ZonError(node.startOffset, node.width)
				ZonInteger(value, node.startOffset, node.width)
			}

			TokenKind.FloatLiteral -> {
				val value = LiteralDecoder.decodeFloat(first.text(source))
					?: return ZonError(node.startOffset, node.width)
				ZonFloat.Finite(value, node.startOffset, node.width)
			}

			else -> unsupported(node)
		}
	}

	private fun convertStringToken(token: CstToken, node: CstNode): ZonValue {
		val raw = token.text(source)
		val decoded = LiteralDecoder.decodeString(raw)
		if (decoded != null) {
			return ZonString(decoded, node.startOffset, node.width)
		}
		// Only report InvalidUtf8String when the literal itself was lexically valid (raw bytes decoded).
		if (LiteralDecoder.decodeStringBytes(raw) != null) {
			report(DiagnosticCode.ZonError.InvalidUtf8String, node.startOffset, node.width)
		}
		return ZonError(node.startOffset, node.width)
	}

	private fun convertUnary(node: CstNode): ZonValue {
		val operator = node.significantTokens().firstOrNull()
		if (operator?.kind != TokenKind.Minus) return unsupported(node)

		val operand = node.significantNodes().singleOrNull()
			?: return ZonError(node.startOffset, node.width)

		return when (operand.kind) {
			NodeKind.IdentifierExpression -> when (operand.text(source)) {
				"inf" -> ZonFloat.Infinity(isNegative = true, node.startOffset, node.width)
				"nan" -> {
					report(DiagnosticCode.ZonError.NegativeNaN, node.startOffset, node.width)
					ZonError(node.startOffset, node.width)
				}
				else -> unsupported(node)
			}

			NodeKind.LiteralExpression -> convertNegatedLiteral(operand, node)
			else -> unsupported(node)
		}
	}

	private fun convertNegatedLiteral(operand: CstNode, unaryNode: CstNode): ZonValue {
		val token = operand.significantTokens().firstOrNull()
			?: return ZonError(unaryNode.startOffset, unaryNode.width)

		return when (token.kind) {
			TokenKind.IntegerLiteral -> {
				val value = LiteralDecoder.decodeInteger(token.text(source))
					?: return ZonError(unaryNode.startOffset, unaryNode.width)
				if (value == BigInteger.ZERO) {
					report(DiagnosticCode.ZonError.NegativeZero, unaryNode.startOffset, unaryNode.width)
					return ZonError(unaryNode.startOffset, unaryNode.width)
				}
				ZonInteger(value.negate(), unaryNode.startOffset, unaryNode.width)
			}

			TokenKind.FloatLiteral -> {
				val value = LiteralDecoder.decodeFloat(token.text(source))
					?: return ZonError(unaryNode.startOffset, unaryNode.width)
				ZonFloat.Finite(value.negate(), unaryNode.startOffset, unaryNode.width)
			}

			else -> unsupported(unaryNode)
		}
	}

	private fun convertEnumLiteral(node: CstNode): ZonValue {
		val nameToken = node.significantTokens().firstOrNull { it.kind == TokenKind.Identifier }
			?: return ZonError(node.startOffset, node.width)

		val name = decodeIdentifierToken(nameToken) ?: return ZonError(node.startOffset, node.width)
		return ZonEnumLiteral(name, node.startOffset, node.width)
	}

	private fun convertInitializer(node: CstNode): ZonValue {
		val entries = node.significantNodes()
		if (entries.isEmpty()) {
			return ZonEmpty(node.startOffset, node.width)
		}

		val hasFields = entries.any { it.kind == NodeKind.FieldInitializer }
		val hasPositional = entries.any { it.kind != NodeKind.FieldInitializer }

		if (hasFields && hasPositional) {
			report(DiagnosticCode.ZonError.MixedContainerEntries, node.startOffset, node.width)
			return ZonError(node.startOffset, node.width)
		}

		return if (hasFields) {
			convertStruct(entries, node)
		} else {
			ZonTuple(entries.map(::convertExpression), node.startOffset, node.width)
		}
	}

	private fun convertStruct(entries: List<CstNode>, container: CstNode): ZonStruct {
		val seenNames = HashSet<String>(entries.size)
		val fields = ArrayList<ZonField>(entries.size)

		for (entry in entries) {
			val nameToken = entry.significantTokens().firstOrNull { it.kind == TokenKind.Identifier }
			val name = nameToken?.let(::decodeIdentifierToken)
			if (name != null && !seenNames.add(name)) {
				report(DiagnosticCode.ZonError.DuplicateField(name), nameToken.startOffset, nameToken.width)
			}

			val valueNode = entry.significantNodes().firstOrNull()
			val value = if (valueNode != null) {
				convertExpression(valueNode)
			} else {
				ZonError(entry.endOffset, 0)
			}

			if (nameToken != null && name != null) {
				fields.add(
					ZonField(
						name = name,
						value = value,
						nameStartOffset = nameToken.startOffset,
						nameWidth = nameToken.width,
						startOffset = entry.startOffset,
						width = entry.width,
					)
				)
			}
		}

		return ZonStruct(fields, container.startOffset, container.width)
	}

	private fun decodeIdentifierToken(token: CstToken): String? {
		if (token.isSynthetic) return null
		val raw = token.text(source)
		if (!raw.startsWith("@\"")) return raw

		val decoded = LiteralDecoder.decodeQuotedIdentifier(raw) ?: return null
		if ('\u0000' in decoded) {
			report(DiagnosticCode.ZonError.NullByteInIdentifier, token.startOffset, token.width)
			return null
		}
		return decoded
	}

	private fun unsupported(node: CstNode): ZonError {
		report(DiagnosticCode.ZonError.UnsupportedExpression, node.startOffset, node.width)
		return ZonError(node.startOffset, node.width)
	}

	private fun report(code: DiagnosticCode.ZonError, startOffset: CodeUnits, width: CodeUnits) {
		diagnostics.add(SyntaxDiagnostic(code, startOffset, width))
	}

	private fun CstNode.significantTokens(): List<CstToken> =
		children.filterIsInstance<CstToken>().filter { !it.kind.isLayoutTrivia }

	private fun CstNode.significantNodes(): List<CstNode> =
		children.filterIsInstance<CstNode>().filter { it.kind != NodeKind.UnexpectedTokens }
}