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
	data class Postfix(
		val target: ZigExpression,
		val operator: ZigPostfixOperator,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class FieldAccess(
		val target: ZigExpression,
		val field: ZigName?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Index(
		val target: ZigExpression,
		val index: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Slice(
		val target: ZigExpression,
		val start: ZigExpression,
		val end: ZigExpression?,
		val sentinel: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Call(
		val callee: ZigExpression,
		val arguments: List<ZigExpression>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	/**
	 * Builtin function invocation (`@import("std")`, `@as(u32, x)`).
	 *
	 * [name] omits the leading `@` sigil.
	 */
	@JvmRecord
	data class BuiltinCall(
		val name: String,
		val arguments: List<ZigExpression>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	/**
	 * A struct, union, array, or tuple initializer (`T{ ... }` or anonymous `.{ ... }`).
	 *
	 * [type] is `null` for anonymous `.{ ... }` initializers.
	 */
	@JvmRecord
	data class Initializer(
		val type: ZigExpression?,
		val entries: List<ZigInitializerEntry>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class Assignment(
		val target: ZigExpression,
		val value: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class CompoundAssignment(
		val target: ZigExpression,
		val operator: ZigCompoundAssignmentOperator,
		val value: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	@JvmRecord
	data class DestructuringAssignment(
		val targets: List<ZigDestructuringTarget>,
		val value: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigExpression

	/** An inline assembly expression (`asm [volatile] (template [: outputs [: inputs [: clobbers]]])`). */
	@JvmRecord
	data class Asm(
		val isVolatile: Boolean,
		val template: ZigExpression,
		val outputs: List<ZigAsmOutput>,
		val inputs: List<ZigAsmInput>,
		val clobbers: ZigExpression?,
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

/**
 * An entry inside [ZigExpression.Initializer]: either a named field (`.x = 1`) or a positional
 * element (`1`).
 */
sealed interface ZigInitializerEntry : ZigNode {
	@JvmRecord
	data class Field(
		val name: ZigName?,
		val value: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigInitializerEntry

	@JvmRecord
	data class Positional(
		val value: ZigExpression,
	) : ZigInitializerEntry {
		override val startOffset: CodeUnits get() = value.startOffset
		override val width: CodeUnits get() = value.width
	}
}

/**
 * A target on the left-hand side of [ZigExpression.DestructuringAssignment]: either a fresh
 * `const`/`var` binding or an existing assignable expression (including `_`).
 */
sealed interface ZigDestructuringTarget : ZigNode {
	@JvmRecord
	data class VarBinding(
		val header: ZigVarHeader,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigDestructuringTarget

	@JvmRecord
	data class Expression(
		val expression: ZigExpression,
	) : ZigDestructuringTarget {
		override val startOffset: CodeUnits get() = expression.startOffset
		override val width: CodeUnits get() = expression.width
	}
}

/**
 * An output operand inside [ZigExpression.Asm], such as `[ret] "=r" (-> usize)` or `[out] "=r" (x)`.
 */
@JvmRecord
data class ZigAsmOutput(
	val name: ZigIdentifier?,
	val constraint: ZigByteString?,
	val target: ZigAsmOutputTarget,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * Target of a [ZigAsmOutput]: either a result type (`-> T`) or a bound variable (`x`).
 */
sealed interface ZigAsmOutputTarget : ZigNode {
	@JvmRecord
	data class Type(
		val type: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigAsmOutputTarget

	@JvmRecord
	data class Variable(
		val name: ZigName?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigAsmOutputTarget
}

/**
 * An input operand inside [ZigExpression.Asm], such as `[x] "r" (value)`.
 */
@JvmRecord
data class ZigAsmInput(
	val name: ZigIdentifier?,
	val constraint: ZigByteString?,
	val value: ZigExpression,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode