package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A node in the Zig Abstract Syntax Tree.
 *
 * Positions cover the half-open range `[startOffset, endOffset)` in [CodeUnits].
 */
sealed interface ZigNode {
	val startOffset: CodeUnits
	val width: CodeUnits
	val endOffset: CodeUnits get() = startOffset + width

	/**
	 * Extracts the exact source slice covered by this node from [source].
	 *
	 * @param source The original source text that produced this tree.
	 */
	fun text(source: CharSequence): String = source.substring(startOffset, endOffset)
}