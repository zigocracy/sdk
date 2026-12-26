package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A single payload capture (`x`, `*x`, or `_`) inside `|...|`.
 */
@JvmRecord
data class ZigCapture(
	val isPointer: Boolean,
	val identifier: ZigIdentifier,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * A control-flow expression or statement (`if`, `while`, `for`, `switch`, or jump).
 */
sealed interface ZigControlFlow : ZigExpression {
	/**
	 * An `if (cond) [|*x|] then [else [|e|] elseBranch]` expression or statement.
	 */
	@JvmRecord
	data class If(
		val condition: ZigExpression,
		val payload: ZigCapture?,
		val thenBranch: ZigExpression,
		val elsePayload: ZigIdentifier?,
		val elseBranch: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow {
		init {
			require(elsePayload == null || elseBranch != null) {
				"elsePayload requires a non-null elseBranch"
			}
		}
	}

	/**
	 * A `[label:] [inline] while (cond) [|*x|] [: (step)] body [else [|e|] elseBranch]` loop.
	 */
	@JvmRecord
	data class While(
		val label: ZigName?,
		val isInline: Boolean,
		val condition: ZigExpression,
		val payload: ZigCapture?,
		/** Continue expression (`: (i += 1)`), or `null` if omitted. */
		val continueExpression: ZigExpression?,
		val body: ZigExpression,
		val elsePayload: ZigIdentifier?,
		val elseBranch: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow {
		init {
			require(elsePayload == null || elseBranch != null) {
				"elsePayload requires a non-null elseBranch"
			}
		}
	}

	/**
	 * A `[label:] [inline] for (inputs...) |captures...| body [else elseBranch]` loop.
	 */
	@JvmRecord
	data class For(
		val label: ZigName?,
		val isInline: Boolean,
		val inputs: List<ZigForInput>,
		val captures: List<ZigCapture>,
		val body: ZigExpression,
		val elseBranch: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow

	/**
	 * A `[label:] switch (target) { prongs... }` expression.
	 */
	@JvmRecord
	data class Switch(
		val label: ZigName?,
		val target: ZigExpression,
		val prongs: List<ZigSwitchProng>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow

	/** A `return [value]` expression. */
	@JvmRecord
	data class Return(
		val value: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow

	/** A `break [:label] [value]` expression. */
	@JvmRecord
	data class Break(
		val label: ZigName?,
		val value: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow

	/** A `continue [:label] [value]` expression. */
	@JvmRecord
	data class Continue(
		val label: ZigName?,
		val value: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow

	/** A `resume frame` expression. */
	@JvmRecord
	data class Resume(
		val expression: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigControlFlow
}

/**
 * A single arm inside a [ZigControlFlow.Switch], such as `inline a, b...c => |*v, tag| body`.
 */
@JvmRecord
data class ZigSwitchProng(
	val isInline: Boolean,
	val cases: ZigSwitchCases,
	val captures: List<ZigCapture>,
	val body: ZigExpression,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * Match selector of a [ZigSwitchProng]: either `else` or one or more case items.
 */
sealed interface ZigSwitchCases {
	/** Default `else` prong. */
	@JvmRecord
	data class Else(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigSwitchCases, ZigNode

	/** Explicit list of match items (`1, 2...5, _`). */
	@JvmRecord
	data class Items(
		val items: List<ZigSwitchItem>,
	) : ZigSwitchCases
}

/**
 * A single case item inside [ZigSwitchCases.Items].
 */
sealed interface ZigSwitchItem : ZigNode {
	@JvmRecord
	data class Value(
		val expression: ZigExpression,
	) : ZigSwitchItem {
		override val startOffset: CodeUnits get() = expression.startOffset
		override val width: CodeUnits get() = expression.width
	}

	/** Inclusive range (`start...end`). */
	@JvmRecord
	data class Range(
		val start: ZigExpression,
		val end: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigSwitchItem

	/** Non-exhaustive enum catch-all (`_`). */
	@JvmRecord
	data class NonExhaustive(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigSwitchItem
}

/**
 * An input operand of a [ZigControlFlow.For] loop: either an iterable expression or a range
 * (`start..end` / `start..`).
 */
sealed interface ZigForInput : ZigNode {
	@JvmRecord
	data class Expression(
		val expression: ZigExpression,
	) : ZigForInput {
		override val startOffset: CodeUnits get() = expression.startOffset
		override val width: CodeUnits get() = expression.width
	}

	@JvmRecord
	data class Range(
		val start: ZigExpression,
		/** Exclusive upper bound, or `null` for an unbounded range (`0..`). */
		val end: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigForInput
}