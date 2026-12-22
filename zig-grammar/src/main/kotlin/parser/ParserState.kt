package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.lexer.TokenResult
import com.zigocracy.sdk.zig.lexer.Tokenizer
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.CodeUnits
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
 *
 * ### Error Recovery
 * Source code in an editor is often incomplete or mid-edit — a missing semicolon, an
 * unfinished `const x = `, or a stray token from a half-deleted line. Every grammar rule
 * must recover locally and finish its node so callers always receive a complete
 * [SyntaxStream].
 *
 * #### How Recovery Works
 * When a rule hits something unexpected, it fixes the mistake on the spot and keeps going:
 * - **Something is missing:** a missing required token (like `;` or `)`) is replaced with a
 *   zero-width [synthetic token][com.zigocracy.sdk.zig.syntax.TokenEvent.synthetic], and a
 *   missing subrule (like an expression) is recorded as an empty placeholder node.
 * - **Something extra is in the way:** stray tokens are wrapped in [NodeKind.UnexpectedTokens]
 *   so the parser can move past them and continue with the next valid construct.
 *
 * #### Recovery Barriers
 * Suppose a file rule is parsing declarations, and one declaration is missing its `;` right
 * before the next `pub` or `const`. Without a boundary, recovery inside the first
 * declaration could consume `pub` as a stray token and break the declaration that follows.
 *
 * Call [withBarrier] to protect tokens that belong to an enclosing rule:
 * ```kotlin
 * state.withBarrier(DECLARATION_START) {
 *     parseDeclaration(state)
 * }
 * ```
 * Inside the block, recovery operations (such as [expect] and [repeatUntil]) never consume a
 * protected token — they leave it untouched for the outer rule.
 *
 * If an inner rule calls [withBarrier] again (for example, adding `)` around a grouped
 * expression), both sets stay protected until the inner block returns, when `)` is removed
 * and the outer barriers remain active.
 *
 * #### Cascading Diagnostics
 * A single unfinished edit — like typing `const x = ` — would normally make a rule report
 * two errors at the same spot: one for the missing expression, and a second for the missing
 * `;`.
 *
 * `ParserState` prevents this automatically. After any parser error is recorded, further
 * parser diagnostics are ignored until a valid token is consumed from the input.
 *
 * Even while diagnostics are ignored, recovery methods still record synthetic tokens and
 * placeholder nodes as usual. Because of that, you can write a rule straight through without
 * tracking error flags or bailing out early:
 * ```kotlin
 * // On unfinished `const x = `, parseExpr() reports the missing expression,
 * // and expect(Semicolon) quietly inserts a synthetic `;` with no second error.
 * val mark = state.start()
 * state.expect(TokenKind.ConstKeyword)
 * state.expect(TokenKind.Identifier)
 * state.expect(TokenKind.Assign)
 * parseExpr(state)
 * state.expect(TokenKind.Semicolon)
 * state.finish(mark, NodeKind.VarDeclaration)
 * ```
 *
 * #### Choosing the Right Operation
 * - **A required token:** call [expect].
 * - **A missing child construct** (such as an expression or statement): call [emitPlaceholder]
 *   to record an empty placeholder node and report the error.
 * - **A custom syntax check:** call [reportError] directly when the tokens themselves are
 *   already handled (for example, reporting `&&` where Zig uses `and`).
 * - **A repeating list or block:** call [repeatUntil] to keep making progress and group
 *   unexpected tokens.
 */
internal class ParserState(private val stream: TextStream) {
	private val builder = SyntaxStreamBuilder()
	private val buffer = ArrayDeque<TokenResult>()
	private var lastTokenEndOffset: CodeUnits = 0
	private var recovering: Boolean = false
	internal var consumedTokens: Int = 0
		private set
	internal var activeBarriers: TokenSet = TokenSet.EMPTY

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
	 * Parses [block] inside a new node of [kind], closing the node when [block] finishes.
	 *
	 * Prefer this over manual [start] and [finish] calls when the [NodeKind] is known upfront.
	 */
	@IgnorableReturnValue
	inline fun <T> node(kind: NodeKind, block: () -> T): T {
		val mark = start()
		return try {
			block()
		} finally {
			finish(mark, kind)
		}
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

	/**
	 * Returns `true` if [layout trivia][TokenKind.isLayoutTrivia] immediately precedes the token
	 * at [distance] (using the same token indexing as [peek]), or `false` if EOF is reached first.
	 *
	 * @throws IllegalArgumentException if [distance] is negative.
	 */
	fun hasLayoutTriviaBefore(distance: Int = 0): Boolean {
		require(distance >= 0) { "Lookahead distance cannot be negative: $distance" }
		var rawIndex = 0
		var seen = 0
		var sawTrivia = false
		while (true) {
			val result = peekRaw(rawIndex) ?: return false
			if (result.event.kind.isLayoutTrivia) {
				sawTrivia = true
			} else {
				if (seen == distance) return sawTrivia
				seen++
				sawTrivia = false
			}
			rawIndex++
		}
	}

	/**
	 * Returns `true` if the current token's source text matches [expected] exactly.
	 */
	fun currentTokenTextEquals(expected: String): Boolean {
		var offset = builder.currentOffset
		var rawIndex = 0
		while (true) {
			val result = peekRaw(rawIndex) ?: return false
			if (!result.event.kind.isLayoutTrivia) {
				if (result.event.width != expected.length) return false
				for (i in expected.indices) {
					if (stream.charAt(offset + i) != expected[i]) return false
				}
				return true
			}
			offset += result.event.width
			rawIndex++
		}
	}

	// endregion

	// region Consumption

	/**
	 * Consumes the next token and records it in the stream.
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded first.
	 *
	 * @return The consumed token kind, or `null` at EOF.
	 */
	@IgnorableReturnValue
	fun bump(): TokenKind? {
		val next = consumeNextToken() ?: return null
		lastTokenEndOffset = builder.currentOffset
		recovering = false
		return next.event.kind
	}

	/**
	 * Consumes the current token if its kind matches [kind].
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded before the token when matched.
	 *
	 * @return `true` if the token matched and was consumed; `false` otherwise.
	 */
	@IgnorableReturnValue
	fun eat(kind: TokenKind): Boolean {
		if (current() != kind) return false
		bump()
		return true
	}

	// endregion

	// region Recovery

	/**
	 * Runs [block] with [tokens] added to the active recovery barriers, restoring the previous
	 * barriers when [block] finishes.
	 */
	inline fun <T> withBarrier(tokens: TokenSet, block: () -> T): T {
		val previous = activeBarriers
		activeBarriers = previous + tokens
		return try {
			block()
		} finally {
			activeBarriers = previous
		}
	}

	/**
	 * Runs [block] with an empty barrier set, then restores the previous barriers.
	 *
	 * Use this for nested scopes where enclosing barriers like `;` or `,` should not apply.
	 */
	inline fun <T> withIsolatedBarriers(block: () -> T): T {
		val previous = activeBarriers
		activeBarriers = TokenSet.EMPTY
		return try {
			block()
		} finally {
			activeBarriers = previous
		}
	}

	/**
	 * Consumes a required [kind] token, recovering locally if the next token does not match:
	 * - If the current token matches [kind], consumes it normally.
	 * - If [kind] immediately follows a single token outside the active barriers, wraps that
	 *   stray token in [NodeKind.UnexpectedTokens], reports [DiagnosticCode.ParserError.UnexpectedToken],
	 *   and consumes [kind].
	 * - Otherwise, inserts a synthetic [kind] token, reports [DiagnosticCode.ParserError.ExpectedToken],
	 *   and leaves the current token untouched.
	 */
	fun expect(kind: TokenKind) {
		consumeRequired(kind)
	}

	/**
	 * Parses [body] enclosed by [open] and [close].
	 *
	 * If a real [open] token is consumed (directly or after skipping a single stray token), runs
	 * [body] and expects [close]. If [open] is missing, inserts synthetic [open] and [close] tokens
	 * without running [body] or consuming an enclosing [close].
	 *
	 * @param open Opening delimiter token (for example, `(` or `{`).
	 * @param close Closing delimiter token (for example, `)` or `}`).
	 * @param body Content to parse inside the delimiters when [open] is present.
	 */
	fun delimited(
		open: TokenKind,
		close: TokenKind,
		body: () -> Unit,
	) {
		if (consumeRequired(open)) {
			body()
			expect(close)
		} else {
			builder.addSyntheticToken(close)
		}
	}

	@IgnorableReturnValue
	private fun consumeRequired(kind: TokenKind): Boolean {
		if (current() == kind) {
			bump()
			return true
		}

		val offending = current()
		if (offending != null && peek(1) == kind && offending !in activeBarriers) {
			val mark = start()
			val errorStart = builder.currentOffset
			val skipped = consumeNextToken()!!
			finish(mark, NodeKind.UnexpectedTokens)
			reportError(
				code = DiagnosticCode.ParserError.UnexpectedToken(offending),
				startOffset = errorStart,
				width = skipped.event.width,
			)
			bump()
			return true
		}

		builder.addSyntheticToken(kind)
		reportError(DiagnosticCode.ParserError.ExpectedToken(kind))
		return false
	}

	/**
	 * Records a parser diagnostic at `[startOffset, startOffset + width)`.
	 *
	 * By default, it points right after the last consumed token. If cascade suppression is
	 * active, the diagnostic is ignored.
	 */
	fun reportError(
		code: DiagnosticCode.ParserError,
		startOffset: CodeUnits = lastTokenEndOffset,
		width: CodeUnits = 0,
	) {
		if (recovering) return
		builder.addDiagnostic(SyntaxDiagnostic(code, startOffset, width))
		recovering = true
	}

	/**
	 * Records a parser diagnostic spanning the current token without consuming it.
	 *
	 * At EOF, it points at the end of the stream. If cascade suppression is active, the diagnostic
	 * is ignored.
	 */
	fun reportErrorAtCurrent(code: DiagnosticCode.ParserError) {
		var offset = builder.currentOffset
		var rawIndex = 0
		while (true) {
			val result = peekRaw(rawIndex) ?: run {
				reportError(code, startOffset = offset, width = 0)
				return
			}
			if (!result.event.kind.isLayoutTrivia) {
				reportError(code, startOffset = offset, width = result.event.width)
				return
			}
			offset += result.event.width
			rawIndex++
		}
	}

	/**
	 * Runs [block] and records a parser diagnostic spanning the tokens it consumes.
	 *
	 * Leading [layout trivia][TokenKind.isLayoutTrivia] is recorded before the span begins. If
	 * cascade suppression is active, the diagnostic is ignored.
	 */
	fun reportErrorOver(code: DiagnosticCode.ParserError, block: () -> Unit) {
		skipLayoutTrivia()
		val start = builder.currentOffset
		block()
		reportError(code, startOffset = start, width = builder.currentOffset - start)
	}

	/**
	 * Records an empty placeholder node of [kind] and reports [error] without consuming any
	 * tokens.
	 */
	fun emitPlaceholder(kind: NodeKind, error: DiagnosticCode.ParserError) {
		val mark = builder.recordStart()
		builder.emitNode(mark, kind)
		reportError(error)
	}

	/**
	 * Repeatedly calls [parseElement] until EOF, a token in [stop], or an outer barrier.
	 *
	 * If an iteration consumes no tokens, `repeatUntil` skips the unexpected tokens and reports
	 * [DiagnosticCode.ParserError.UnexpectedToken]. Skipping stops at the next token in [stop],
	 * [syncOn], or an outer barrier.
	 *
	 * @param stop Closing tokens that end this construct (for example, `}` or `)`).
	 * @param syncOn Tokens that can start the next element during error recovery.
	 *
	 * ```kotlin
	 * state.repeatUntil(
	 *     stop = TokenSet.of(TokenKind.RightBrace),
	 *     syncOn = BLOCK_STATEMENT_START,
	 * ) {
	 *     parseStatement(state)
	 * }
	 * ```
	 */
	inline fun repeatUntil(
		stop: TokenSet,
		syncOn: TokenSet = TokenSet.EMPTY,
		parseElement: () -> Unit,
	) {
		val outerBarriers = activeBarriers
		withBarrier(stop + syncOn) {
			while (!atEnd() && current() !in stop) {
				val beforeCount = consumedTokens
				parseElement()
				if (consumedTokens == beforeCount) {
					if (atEnd() || current() in stop || current() in outerBarriers) break
					wrapUnexpectedTokens(stop + syncOn + outerBarriers)
				}
			}
		}
	}

	internal fun wrapUnexpectedTokens(recoveryStop: TokenSet) {
		val firstKind = current() ?: return
		val mark = start()
		val errorStart = builder.currentOffset
		var lastUnexpectedEnd = errorStart
		val balance = DelimiterBalance()

		do {
			val token = consumeNextToken() ?: break
			lastUnexpectedEnd = builder.currentOffset
			balance.track(token.event.kind)
			val next = current() ?: break
		} while (next !in recoveryStop || !balance.canStopAt(next))

		finish(mark, NodeKind.UnexpectedTokens)
		reportError(
			code = DiagnosticCode.ParserError.UnexpectedToken(firstKind),
			startOffset = errorStart,
			width = lastUnexpectedEnd - errorStart,
		)
	}

	// endregion

	private fun consumeNextToken(): TokenResult? {
		skipLayoutTrivia()
		val next = nextRaw() ?: return null
		builder.addToken(next.event.kind, next.event.width, next.diagnostics)
		consumedTokens++
		return next
	}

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

/**
 * Tracks `()`, `[]`, and `{}` nesting independently while skipping unexpected tokens.
 *
 * Outside `{}` braces, strong boundaries (`}`, `;`, `pub`, `export`, `test`) can still stop
 * recovery even when `(` or `[` is left unclosed, and `;` resets unclosed `(`/`[` depth because
 * Zig never allows a bare `;` directly inside parentheses or brackets.
 */
private class DelimiterBalance {
	private var parens = 0
	private var brackets = 0
	private var braces = 0

	fun canStopAt(kind: TokenKind): Boolean = when {
		braces > 0 -> false
		parens == 0 && brackets == 0 -> true
		else -> kind in STRONG_BOUNDARIES
	}

	fun track(kind: TokenKind) {
		when (kind) {
			TokenKind.LeftParen -> parens++
			TokenKind.RightParen -> if (parens > 0) parens--
			TokenKind.LeftBracket -> brackets++
			TokenKind.RightBracket -> if (brackets > 0) brackets--
			TokenKind.LeftBrace -> braces++
			TokenKind.RightBrace -> if (braces > 0) braces--
			TokenKind.Semicolon -> if (braces == 0) {
				parens = 0
				brackets = 0
			}

			else -> Unit
		}
	}

	private companion object {
		// Tokens that cannot legally appear inside `(...)` or `[...]` when outside `{}` braces.
		// `const`, `fn`, and `extern` are intentionally excluded because types such as `*const u8`,
		// `fn () void`, and `extern struct` are valid inside parentheses.
		val STRONG_BOUNDARIES = TokenSet.of(
			TokenKind.RightBrace,
			TokenKind.Semicolon,
			TokenKind.PubKeyword,
			TokenKind.ExportKeyword,
			TokenKind.TestKeyword,
		)
	}
}