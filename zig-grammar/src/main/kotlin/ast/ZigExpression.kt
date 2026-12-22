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

	/**
	 * An error union type expression (`E!T`) or an inferred error union return type (`!T`).
	 *
	 * [errorSet] is `null` when the error set is inferred on a function declaration.
	 */
	@JvmRecord
	data class ErrorUnion(
		val errorSet: ZigExpression?,
		val payload: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Unary(
		val operator: ZigUnaryOperator,
		val operand: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Binary(
		val left: ZigExpression,
		val operator: ZigBinaryOperator,
		val right: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Catch(
		val target: ZigExpression,
		val payload: ZigIdentifier?,
		val fallback: ZigExpression,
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