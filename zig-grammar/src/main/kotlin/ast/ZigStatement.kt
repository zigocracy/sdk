package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A statement inside a [ZigBlock].
 */
sealed interface ZigStatement : ZigNode {
	@JvmRecord
	data class Expression(
		val expression: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStatement

	/** A `defer expr;` or `defer { ... }` statement. */
	@JvmRecord
	data class Defer(
		val body: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStatement

	/** An `errdefer expr;` or `errdefer { ... }` statement. */
	@JvmRecord
	data class Errdefer(
		/** Error payload identifier (`|err|` or `|_|`), or `null` if omitted. */
		val payload: ZigIdentifier?,
		val body: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStatement

	/** A `suspend expr;` or `suspend { ... }` statement. */
	@JvmRecord
	data class Suspend(
		val body: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStatement, ZigExpression

	@JvmRecord
	data class Error(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStatement
}