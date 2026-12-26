package com.zigocracy.sdk.zig.ast.builder

import com.zigocracy.sdk.zig.ast.*
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.literals.LiteralDecoder
import com.zigocracy.sdk.zig.literals.QuotedIdentifierResult
import com.zigocracy.sdk.zig.syntax.*
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Projects a parsed Zig [SyntaxStream] into typed AST nodes and collects any
 * [DiagnosticCode.ZigAstError].
 */
internal class ZigAstBuilder(
	private val stream: SyntaxStream,
	private val source: CharSequence,
) {
	val index = stream.index()
	private var astDiagnostics: MutableList<SyntaxDiagnostic>? = null

	val SyntaxRef.start: CodeUnits get() = index.startOffset(this)
	val SyntaxRef.end: CodeUnits get() = index.endOffset(this)
	val SyntaxRef.width: CodeUnits get() = index.width(this)
	fun SyntaxRef.text(): String = index.text(this, source)

	fun buildDocument(): ZigDocument = ZigDocument(buildFile(index.root), collectDiagnostics())

	fun buildRootExpression(): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val rootRef = index.root
		val exprRef = if (index.nodeKind(rootRef) == NodeKind.File) {
			index.significantChildrenOf(rootRef).skipToNode()
		} else {
			rootRef
		}
		val expr = if (exprRef != null) {
			buildExpression(exprRef)
		} else {
			ZigExpression.Error(rootRef.start, rootRef.width)
		}
		return expr to collectDiagnostics()
	}

	fun SyntaxChildCursor.takeExpression(): ZigExpression? =
		takeNode()?.let(::buildExpression)

	fun SyntaxChildCursor.takeExpressionOrError(fallbackOffset: CodeUnits): ZigExpression =
		takeExpression() ?: ZigExpression.Error(fallbackOffset, 0)

	fun SyntaxChildCursor.takeExpressionAfter(token: TokenKind): ZigExpression? =
		if (eat(token)) takeExpression() else null

	fun SyntaxChildCursor.takeDocComments(): List<String> {
		if (peekToken() != TokenKind.DocComment) return []
		val docs = mutableListOf<String>()
		while (peekToken() == TokenKind.DocComment) {
			docs.add(stripDocComment(next()!!, "///"))
		}
		return docs
	}

	fun SyntaxChildCursor.takeIdentifier(): ZigIdentifier? = when (peekToken()) {
		TokenKind.Identifier -> decodeName(next()!!)
		TokenKind.BlankIdentifier -> next()!!.let { ZigBlank(it.start, it.width) }
		else -> null
	}

	inline fun <T> SyntaxChildCursor.mapNodes(
		kind: NodeKind? = null,
		transform: (SyntaxRef) -> T,
	): List<T> {
		var result: MutableList<T>? = null
		while (hasNext) {
			val node = if (kind != null) takeNode(kind) else takeNode()
			if (node != null) {
				(result ?: mutableListOf<T>().also { result = it }).add(transform(node))
			} else {
				next()
			}
		}
		return result ?: []
	}

	fun decodeName(token: SyntaxRef): ZigName? {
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

	fun stripDocComment(token: SyntaxRef, prefix: String): String =
		token.text().removePrefix(prefix)

	fun report(code: DiagnosticCode.ZigAstError, startOffset: CodeUnits, width: CodeUnits) {
		val list = astDiagnostics ?: mutableListOf<SyntaxDiagnostic>().also { astDiagnostics = it }
		list.add(SyntaxDiagnostic(code, startOffset, width))
	}

	private fun collectDiagnostics(): List<SyntaxDiagnostic> {
		val extra = astDiagnostics ?: return stream.diagnostics
		return stream.diagnostics + extra
	}
}