package com.zigocracy.sdk.zig.cst

import com.zigocracy.sdk.zig.syntax.NodeEvent
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.TokenEvent
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * An element in the Concrete Syntax Tree (CST) of a parsed Zig or ZON input.
 *
 * The tree preserves every source token and node boundary with absolute UTF-16 [CodeUnits]
 * offsets:
 *
 * ```kotlin
 * val root = stream.toCst()
 * val firstNode = root.children.first { it is CstNode }
 * val slice = firstNode.text(source)
 * ```
 *
 * Positions cover the half-open range `[startOffset, endOffset)` from the start of the parsed
 * input.
 *
 * @see CstNode
 * @see CstToken
 * @see SyntaxStream.toCst
 */
sealed interface CstElement {
	val kind: SyntaxKind
	val startOffset: CodeUnits
	val width: CodeUnits
	val endOffset: CodeUnits get() = startOffset + width

	/**
	 * Extracts the exact source text covered by this element from [source].
	 *
	 * @param source The original source text that produced this tree.
	 */
	fun text(source: CharSequence): String = source.substring(startOffset, endOffset)
}

/**
 * A leaf token in the Concrete Syntax Tree, corresponding to a [TokenEvent].
 */
@JvmRecord
data class CstToken(
	override val kind: TokenKind,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : CstElement {
	/** `true` if this token is a [synthetic token][TokenEvent.isSynthetic]. */
	val isSynthetic: Boolean get() = width == 0
}

/**
 * A structural node in the Concrete Syntax Tree.
 *
 * [children] holds all direct child nodes and tokens in source order.
 */
@JvmRecord
data class CstNode(
	override val kind: NodeKind,
	val children: List<CstElement>,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : CstElement

/**
 * Projects this [SyntaxStream] into a lossless [CstNode] tree.
 *
 * @return The root [CstNode] matching the root node of this stream (a full file or a parsed
 *   fragment).
 */
fun SyntaxStream.toCst(): CstNode {
	val events = this.events
	val stack = ArrayList<CstElement>()
	val eventIndices = IntArray(events.size)
	var offset: CodeUnits = 0

	fun push(element: CstElement, eventIndex: Int) {
		eventIndices[stack.size] = eventIndex
		stack.add(element)
	}

	fun popChildrenFrom(startEventIndex: Int): List<CstElement> {
		var firstChild = stack.size
		while (firstChild > 0 && eventIndices[firstChild - 1] >= startEventIndex) {
			firstChild--
		}
		if (firstChild == stack.size) return []

		val tail = stack.subList(firstChild, stack.size)
		val children = tail.toList()
		tail.clear()
		return children
	}

	for (i in events.indices) {
		when (val event = events[i]) {
			is TokenEvent -> {
				push(CstToken(event.kind, offset, event.width), i)
				offset += event.width
			}

			is NodeEvent -> {
				val children = popChildrenFrom(i - event.slotCount)
				val nodeStart = children.firstOrNull()?.startOffset ?: offset
				push(CstNode(event.kind, children, nodeStart, width = offset - nodeStart), i)
			}
		}
	}

	return stack.single() as CstNode
}