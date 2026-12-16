package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.lexer.TokenResult
import com.zigocracy.sdk.zig.lexer.Tokenizer
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.TextStream

/**
 * Working state for a single parse run, passed to grammar rules to read tokens and build a
 * [SyntaxStream].
 *
 * Operations on the state fall into two groups:
 * - **Read-only:** use these while deciding what to parse. They do not consume tokens or
 *   change the output.
 * - **Mutating:** use these once you have decided. They advance through tokens and record
 *   events into the stream.
 *
 * ### Writing a Grammar Rule
 * A grammar rule is a function that recognizes a single language construct, such as a
 * declaration, statement, or expression. In general, each construct corresponds to one
 * [NodeKind].
 *
 * Use [start] and [finish] to mark a rule's boundaries. In [SyntaxStream], a node is
 * recorded *after* its tokens and nested subrules, not before them. Because of this, [start]
 * writes nothing to the stream — it only remembers where a construct begins, while [finish]
 * records the node itself.
 *
 * This leaves you free to shape the tree until the last moment: you can parse nested subrules
 * before choosing a [NodeKind], close the same boundary multiple times for left-recursive
 * chains like `a.b(c)`, or simply skip [finish] altogether if no wrapper node is needed.
 *
 * ### Writing an Entry Point
 * An entry point is a top-level parsing function that accepts a complete input, such as a
 * source file or a standalone code snippet. It owns the entire parse run and wraps all
 * parsed events in a single root node.
 *
 * Use [startRoot] and [finishRoot] to mark the root boundaries. Calling [finishRoot]
 * closes the root node over any remaining trailing trivia and returns the completed
 * [SyntaxStream].
 */
internal class ParserState(private val stream: TextStream) {
	private val builder = SyntaxStreamBuilder()
	private val buffer = ArrayDeque<TokenResult>()

	// region Nodes

	/**
	 * Opens a new node boundary.
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded before the node begins.
	 *
	 * @see startRoot
	 */
	fun start(): SyntaxStreamBuilder.StartMark {
		skipLayoutTrivia()
		return builder.recordStart()
	}

	/**
	 * Opens the **root** node boundary.
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is included inside the root node.
	 *
	 * @see start
	 */
	fun startRoot(): SyntaxStreamBuilder.StartMark = builder.recordStart()

	/**
	 * Closes the node started at [mark] with the given [kind] and records it in the stream.
	 *
	 * @see finishRoot
	 */
	fun finish(mark: SyntaxStreamBuilder.StartMark, kind: NodeKind) {
		builder.emitNode(mark, kind)
	}

	/**
	 * Closes the root node.
	 * Any remaining trailing [layout trivia][TokenKind.isLayoutTrivia] is included inside the
	 * root node.
	 *
	 * @return The finished [SyntaxStream].
	 * @see finish
	 */
	fun finishRoot(mark: SyntaxStreamBuilder.StartMark, kind: NodeKind): SyntaxStream {
		skipLayoutTrivia()
		builder.emitNode(mark, kind)
		return builder.build()
	}

	// endregion

	// region Lookahead

	fun current(): TokenKind? = peek(0)

	/**
	 * Looks ahead [distance] tokens without consuming them.
	 * [Layout trivia][TokenKind.isLayoutTrivia] is skipped while counting.
	 *
	 * @return The token kind at [distance], or `null` if EOF is reached first.
	 * @throws IllegalArgumentException if [distance] is negative.
	 */
	fun peek(distance: Int = 0): TokenKind? {
		require(distance >= 0) { "Lookahead distance cannot be negative: $distance" }
		var rawIndex = 0
		var seen = 0
		while (true) {
			val result = peekRaw(rawIndex) ?: return null
			val kind = result.event.kind
			if (!kind.isLayoutTrivia) {
				if (seen == distance) return kind
				seen++
			}
			rawIndex++
		}
	}

	fun atEnd(): Boolean = current() == null

	// endregion

	// region Consumption

	/**
	 * Consumes the next token and records it in the stream.
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded first.
	 *
	 * @return The consumed token kind, or `null` at EOF.
	 */
	fun bump(): TokenKind? {
		skipLayoutTrivia()
		val next = nextRaw() ?: return null
		builder.addToken(next.event.kind, next.event.width, next.diagnostics)
		return next.event.kind
	}

	/**
	 * Consumes the current token if its kind matches [kind].
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded before the token when matched.
	 *
	 * @return `true` if the token matched and was consumed; `false` otherwise.
	 */
	fun eat(kind: TokenKind): Boolean {
		if (current() != kind) return false
		bump()
		return true
	}

	// endregion

	private fun skipLayoutTrivia() {
		while (true) {
			val next = peekRaw(0) ?: return
			if (!next.event.kind.isLayoutTrivia) return
			buffer.removeFirst()
			builder.addToken(next.event.kind, next.event.width, next.diagnostics)
		}
	}

	private fun peekRaw(rawIndex: Int): TokenResult? {
		while (buffer.size <= rawIndex) {
			val next = tokenizeNext() ?: return null
			buffer.addLast(next)
		}
		return buffer[rawIndex]
	}

	private fun nextRaw(): TokenResult? =
		if (buffer.isNotEmpty()) buffer.removeFirst() else tokenizeNext()

	private fun tokenizeNext(): TokenResult? {
		val next = Tokenizer.tokenizeNext(stream) ?: return null
		// Tokenizer reads through a read-only TextReader, so we advance the stream here.
		stream.advance(next.event.width)
		return next
	}
}