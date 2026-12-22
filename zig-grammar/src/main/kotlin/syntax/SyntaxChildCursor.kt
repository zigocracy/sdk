package com.zigocracy.sdk.zig.syntax

/**
 * Forward cursor over the direct children of a node in a [SyntaxStreamIndex].
 *
 * Methods fall into two groups:
 * - **Current-position checks ([peekToken], [peekNode], [eat], [takeToken], [takeNode]):** inspect
 *   or consume only the current child without skipping ahead.
 * - **Advancement ([next], [skipToNode]):** move forward through the child list.
 *
 * Obtain an instance from [SyntaxStreamIndex.childrenOf] or
 * [SyntaxStreamIndex.significantChildrenOf].
 */
class SyntaxChildCursor internal constructor(
	private val index: SyntaxStreamIndex,
	firstChildIndex: Int,
	private val skipNoise: Boolean,
) {
	private var current: Int = advancePastNoise(firstChildIndex)

	val hasNext: Boolean get() = current != SyntaxStreamIndex.NONE

	fun peekToken(): TokenKind? =
		if (current != SyntaxStreamIndex.NONE) index.tokenKind(SyntaxRef(current)) else null

	fun peekNode(): NodeKind? =
		if (current != SyntaxStreamIndex.NONE) index.nodeKind(SyntaxRef(current)) else null

	/**
	 * Consumes the current child when it is a token of [kind].
	 *
	 * @return `true` if the token matched and was consumed.
	 */
	@IgnorableReturnValue
	fun eat(kind: TokenKind): Boolean {
		if (peekToken() != kind) return false
		advance()
		return true
	}

	/**
	 * Consumes the current child when it is a token of [kind].
	 *
	 * @return The consumed token, or `null` if the current child does not match.
	 */
	fun takeToken(kind: TokenKind): SyntaxRef? {
		if (peekToken() != kind) return null
		return consumeCurrent()
	}

	/**
	 * Consumes the current child when it is a structural node.
	 *
	 * @return The consumed node, or `null` if the current child is a token or absent.
	 */
	fun takeNode(): SyntaxRef? {
		if (peekNode() == null) return null
		return consumeCurrent()
	}

	/**
	 * Consumes the current child when it is a node of [kind].
	 *
	 * @return The consumed node, or `null` if the current child does not match.
	 */
	fun takeNode(kind: NodeKind): SyntaxRef? {
		if (peekNode() != kind) return null
		return consumeCurrent()
	}

	/**
	 * Consumes the current child and advances the cursor.
	 *
	 * @return The consumed child, or `null` at the end of the list.
	 */
	fun next(): SyntaxRef? {
		if (current == SyntaxStreamIndex.NONE) return null
		return consumeCurrent()
	}

	/**
	 * Skips intervening tokens and consumes the next child node.
	 *
	 * @return The next child node, or `null` if none remains.
	 */
	fun skipToNode(): SyntaxRef? {
		while (current != SyntaxStreamIndex.NONE) {
			if (peekNode() != null) return consumeCurrent()
			advance()
		}
		return null
	}

	private fun consumeCurrent(): SyntaxRef {
		val ref = SyntaxRef(current)
		advance()
		return ref
	}

	private fun advance() {
		current = advancePastNoise(index.nextSiblingIndex(current))
	}

	private fun advancePastNoise(startIndex: Int): Int {
		if (!skipNoise) return startIndex
		var idx = startIndex
		while (idx != SyntaxStreamIndex.NONE && index.isNoise(idx)) {
			idx = index.nextSiblingIndex(idx)
		}
		return idx
	}
}