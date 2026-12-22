package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * An expression in the Zig AST.
 *
 * Grouping parentheses (`(a + b)`) are unwrapped during projection. Unrecognized or broken
 * expression positions appear as [Error] so surrounding code remains analyzable.
 */
sealed interface ZigExpression : ZigNode {
	@JvmRecord
	data class Reference(
		val name: ZigName,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class DotIdentifier(
		val name: ZigName?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class ErrorAccess(
		val name: ZigName?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Unreachable(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Error(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression
}

/**
 * A brace-delimited statement block (`{ ... }` or `label: { ... }`).
 */
@JvmRecord
data class ZigBlock(
	val label: ZigName?,
	val statements: List<ZigStatement>,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigExpression