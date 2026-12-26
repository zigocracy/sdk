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
}