package com.zigocracy.sdk.zig.syntax

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Typed reference to a single event inside a [SyntaxStreamIndex].
 *
 * A [SyntaxRef] is valid only for the [SyntaxStream] and [SyntaxStreamIndex] it came from.
 */
@JvmInline
value class SyntaxRef(val eventIndex: Int)

/**
 * Precomputed tree and span index over a [SyntaxStream].
 *
 * A [SyntaxStream] stores tokens and nodes in flat post-order with relative widths. The `syntax`
 * package offers three readers for different jobs:
 * - [SyntaxStreamCursor] — for lightweight, targeted navigation without indexing the whole stream.
 * - [SyntaxStreamVisitor] — for full-tree passes that react to events in source order.
 * - [SyntaxStreamIndex] — for AST builders, editor tooling, and any task that needs absolute
 *   [CodeUnits] spans, parent lookups, or repeated traversal.
 *
 * Create an index with [SyntaxStream.index]. Every token and node is addressed by a [SyntaxRef]
 * scoped to that index.
 *
 * Span queries ([startOffset], [endOffset], [width], [text]) return exact positions in [CodeUnits].
 * A node's span always covers its full slice in the source text, including trivia and
 * [NodeKind.UnexpectedTokens].
 *
 * To move through the tree, open a [SyntaxChildCursor] with [childrenOf] (all direct children) or
 * [significantChildrenOf] (skipping trivia and [NodeKind.UnexpectedTokens]), or climb toward [root]
 * with [parentOf].
 *
 * @see SyntaxStream.index
 * @see SyntaxChildCursor
 */
class SyntaxStreamIndex private constructor(
	private val events: List<SyntaxEvent>,
	private val startOffsets: IntArray,
	private val endOffsets: IntArray,
	private val parents: IntArray,
	private val firstChild: IntArray,
	private val nextSibling: IntArray,
) {
	val root: SyntaxRef = SyntaxRef(events.lastIndex)

	// region Event & Span Access

	fun event(ref: SyntaxRef): SyntaxEvent = events[ref.eventIndex]

	fun kind(ref: SyntaxRef): SyntaxKind = events[ref.eventIndex].kind

	fun tokenKind(ref: SyntaxRef): TokenKind? = (events[ref.eventIndex] as? TokenEvent)?.kind

	fun nodeKind(ref: SyntaxRef): NodeKind? = (events[ref.eventIndex] as? NodeEvent)?.kind

	fun isSynthetic(ref: SyntaxRef): Boolean = (events[ref.eventIndex] as? TokenEvent)?.isSynthetic == true

	fun startOffset(ref: SyntaxRef): CodeUnits = startOffsets[ref.eventIndex]

	fun endOffset(ref: SyntaxRef): CodeUnits = endOffsets[ref.eventIndex]

	fun width(ref: SyntaxRef): CodeUnits = endOffsets[ref.eventIndex] - startOffsets[ref.eventIndex]

	/**
	 * Extracts the exact source text covered by [ref] from [source].
	 *
	 * @param source The original source text that produced this stream.
	 */
	fun text(ref: SyntaxRef, source: CharSequence): String =
		source.substring(startOffsets[ref.eventIndex], endOffsets[ref.eventIndex])

	// endregion

	// region Tree Navigation

	/**
	 * Finds the enclosing parent node of [ref].
	 *
	 * @return The parent [SyntaxRef], or `null` when [ref] is [root].
	 */
	fun parentOf(ref: SyntaxRef): SyntaxRef? {
		val parentIdx = parents[ref.eventIndex]
		return if (parentIdx != NONE) SyntaxRef(parentIdx) else null
	}

	/** Opens a cursor over every direct child of [node] in source order, including trivia. */
	fun childrenOf(node: SyntaxRef): SyntaxChildCursor =
		SyntaxChildCursor(this, firstChild[node.eventIndex], skipNoise = false)

	/**
	 * Opens a cursor over the direct significant children of [node] in source order.
	 *
	 * [Layout trivia][TokenKind.isLayoutTrivia] and [NodeKind.UnexpectedTokens] are skipped.
	 */
	fun significantChildrenOf(node: SyntaxRef): SyntaxChildCursor =
		SyntaxChildCursor(this, firstChild[node.eventIndex], skipNoise = true)

	internal fun nextSiblingIndex(index: Int): Int = nextSibling[index]

	internal fun isNoise(index: Int): Boolean = when (val event = events[index]) {
		is TokenEvent -> event.kind.isLayoutTrivia
		is NodeEvent -> event.kind == NodeKind.UnexpectedTokens
	}

	// endregion

	companion {
		internal const val NONE: Int = -1

		/** Builds a [SyntaxStreamIndex] over [stream]. */
		fun build(stream: SyntaxStream): SyntaxStreamIndex {
			val events = stream.events
			val count = events.size
			val starts = IntArray(count)
			val ends = IntArray(count)
			val parents = IntArray(count) { NONE }
			val firsts = IntArray(count) { NONE }
			val nexts = IntArray(count) { NONE }
			val openStack = IntArray(count)
			var stackSize = 0
			var offset: CodeUnits = 0

			// Example for `const x = 1;`:
			// - Each token records its [start, end) span and pushes its index onto `openStack`.
			// - When a `NodeEvent` arrives at `i`, every open entry with index >= `i - slotCount`
			//   is a direct child in left-to-right order; we link `firsts`, `nexts`, and `parents`.
			for (i in 0 until count) {
				when (val event = events[i]) {
					is TokenEvent -> {
						starts[i] = offset
						offset += event.width
						ends[i] = offset
						openStack[stackSize++] = i
					}

					is NodeEvent -> {
						val startSlot = i - event.slotCount
						starts[i] = if (event.slotCount > 0) starts[startSlot] else offset
						ends[i] = offset

						var firstOpen = stackSize
						while (firstOpen > 0 && openStack[firstOpen - 1] >= startSlot) {
							firstOpen--
						}
						if (firstOpen < stackSize) {
							firsts[i] = openStack[firstOpen]
							for (j in firstOpen until stackSize) {
								val child = openStack[j]
								parents[child] = i
								if (j + 1 < stackSize) {
									nexts[child] = openStack[j + 1]
								}
							}
							stackSize = firstOpen
						}

						openStack[stackSize++] = i
					}
				}
			}

			return SyntaxStreamIndex(events, starts, ends, parents, firsts, nexts)
		}
	}
}