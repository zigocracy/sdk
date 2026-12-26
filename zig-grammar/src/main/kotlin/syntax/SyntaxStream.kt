package com.zigocracy.sdk.zig.syntax

import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A high-fidelity structural snapshot of a parsed document.
 *
 * This stream flattens the code hierarchy into a single continuous sequence, serving
 * as the foundational contract for all downstream syntax analysis.
 *
 * ### Data Fidelity
 *
 * The stream preserves every textual detail, symbol category, and formatting artifact
 * without information loss. Because the raw document context is fully retained, you have
 * total flexibility to choose exactly how much detail your task requires.
 *
 * You can selectively map individual sections, query tokens sequentially, or convert the
 * data into custom tree representations. For example:
 * - A Concrete Syntax Tree can utilize the full stream to capture every whitespace and comment.
 * - An Abstract Syntax Tree can skip layout trivia to focus strictly on programmatic logic.
 * - Quick diagnostics or line-of-code counters can look at raw tokens directly
 *
 * ### Structure & Order
 *
 * The stream encodes the tree hierarchy implicitly using a strict post-order layout.
 * Within this single sequence, terminal tokens act as leaves and flow in their natural,
 * left-to-right reading order. Structural nodes act as parent containers that wrap around
 * these leaves.
 *
 * @see SyntaxStreamVisitor
 */
class SyntaxStream(
	val events: List<SyntaxEvent>,
	val diagnostics: List<SyntaxDiagnostic> = [],
) {
	init {
		require(events.isNotEmpty()) {
			"Syntax stream cannot be empty."
		}

		val rootEvent = events.last()
		require(rootEvent is NodeEvent) {
			"The final event in the stream must be a structural root node."
		}

		val expectedSlotCount = events.size - 1
		require(rootEvent.slotCount == expectedSlotCount) {
			"The root node must encapsulate all events in the stream. Expected slotCount: $expectedSlotCount, but got: ${rootEvent.slotCount}."
		}
	}

	private fun sliceOf(nodeIndex: Int, node: NodeEvent): List<SyntaxEvent> {
		val startIndex = nodeIndex - node.slotCount
		require(startIndex >= 0) {
			"Invalid node slice boundaries. Computed startIndex ($startIndex) cannot be negative for node at index $nodeIndex with slotCount ${node.slotCount}."
		}
		return events.subList(startIndex, nodeIndex)
	}

	/**
	 * Computes the total text width of a syntax event at the given [index].
	 *
	 * Time Complexity:
	 * - Best Case: Θ(1) if the event is a [TokenEvent].
	 * - Worst Case: Θ(K) if the event is a [NodeEvent], where K is [NodeEvent.slotCount].
	 *
	 * Memory Complexity: Θ(1)
	 */
	fun computeWidthAt(index: Int): CodeUnits = when (val event = events[index]) {
		is TokenEvent -> event.width
		is NodeEvent -> sliceOf(index, event).sumTokenWidths()
	}

	/**
	 * Computes the total text width of the entire syntax stream.
	 *
	 * Time Complexity: Θ(N), where N is the total number of events in the stream.
	 *
	 * Memory Complexity: Θ(1)
	 */
	fun computeTotalWidth(): CodeUnits = events.sumTokenWidths()

	/**
	 * Creates a new [SyntaxStreamCursor] positioned at the root node of this stream.
	 */
	fun cursor(): SyntaxStreamCursor = SyntaxStreamCursor(this)

	/**
	 * Builds a [SyntaxStreamIndex] with precomputed [CodeUnits] spans, parent links, and forward
	 * child cursors over this stream.
	 */
	fun index(): SyntaxStreamIndex = SyntaxStreamIndex.build(this)
}

/**
 * Computes the total text width of this syntax event sequence.
 *
 * Time Complexity: Θ(N), where N is the number of events in the sequence.
 *
 * Memory Complexity: Θ(1)
 */
@Suppress("NOTHING_TO_INLINE")
private inline fun List<SyntaxEvent>.sumTokenWidths(): CodeUnits =
	sumOf { event -> if (event is TokenEvent) event.width else 0 }