package com.zigocracy.sdk.zig.syntax

import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.lexer.TokenDiagnostic
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Provides a sequential append-only builder for constructing a [SyntaxStream].
 *
 * This builder interleaves two distinct delineations within a single flat sequence:
 * a physical stream of terminal tokens and a logical stream of structural nodes.
 * Hierarchical relationships remain implicit, determined by post-order boundaries.
 */
class SyntaxStreamBuilder {
	private val events: MutableList<SyntaxEvent> = mutableListOf()
	private val diagnostics: MutableList<SyntaxDiagnostic> = mutableListOf()

	/**
	 * Total width in code units of all tokens recorded so far.
	 */
	var currentOffset: CodeUnits = 0
		private set

	/**
	 * Records a baseline coordinate marking the origin of a future syntax node.
	 *
	 * Call this method before parsing a new grammatical rule. The returned [StartMark]
	 * establishes the exact starting boundary required later by [emitNode] to wrap
	 * the consumed sequence.
	 */
	fun recordStart(): StartMark {
		return StartMark(startIndex = events.size)
	}

	/**
	 * Appends a terminal token to the syntax event sequence.
	 *
	 * Call this method when the parser consumes a language symbol, such as a
	 * keyword, operator, or identifier, as well as any interleaved syntax trivia.
	 * The added token becomes part of the grammatical element being built.
	 */
	fun addToken(kind: TokenKind, width: CodeUnits, diagnostics: List<TokenDiagnostic> = emptyList()) {
		val tokenStart = currentOffset
		events.add(TokenEvent(kind, width))
		currentOffset += width
		for (diagnostic in diagnostics) {
			this.diagnostics.add(
				SyntaxDiagnostic(
					code = diagnostic.code,
					startOffset = tokenStart + diagnostic.startOffset,
					width = diagnostic.width,
				)
			)
		}
	}

	/**
	 * Appends a zero-width [synthetic token][TokenEvent.synthetic] for a required token missing
	 * from the source text, leaving [currentOffset] unchanged.
	 */
	fun addSyntheticToken(kind: TokenKind) {
		events.add(TokenEvent.synthetic(kind))
	}

	/**
	 * Records a [SyntaxDiagnostic] directly in document coordinates.
	 */
	fun addDiagnostic(diagnostic: SyntaxDiagnostic) {
		diagnostics.add(diagnostic)
	}

	/**
	 * Consolidates all events added since a checkpoint into a finished syntax node.
	 *
	 * Call this method when a grammatical rule is successfully matched. This groups
	 * all tokens and nested sub-nodes added since the specified [mark] was created
	 * into a single element of the given [kind].
	 */
	fun emitNode(mark: StartMark, kind: NodeKind) {
		val slotCount = events.size - mark.startIndex
		events.add(NodeEvent(kind, slotCount))
	}

	fun build() = SyntaxStream(events, diagnostics)

	/**
	 * A checkpoint representing the starting coordinate of a structural
	 * node within the flat event sequence.
	 */
	@JvmInline
	value class StartMark(val startIndex: Int)
}