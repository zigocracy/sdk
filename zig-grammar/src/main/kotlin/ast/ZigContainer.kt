package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Memory layout of a [ZigType.Struct].
 */
sealed interface ZigStructLayout {
	/** Default compiler-chosen layout (`struct { ... }`). */
	data object Auto : ZigStructLayout

	/** Well-defined in-memory layout (`extern struct { ... }`). */
	@JvmRecord
	data class Extern(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStructLayout, ZigNode

	/** Bit-packed layout (`bitpack struct(u8) { ... }`). */
	@JvmRecord
	data class Bitpack(
		val backingType: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigStructLayout, ZigNode
}

/**
 * A field inside a [ZigType.Enum] (`red` or `green = 2`).
 */
@JvmRecord
data class ZigEnumField(
	val docComments: List<String>,
	val name: ZigName,
	val value: ZigExpression?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * Memory layout and optional tag or backing type of a [ZigType.Union].
 */
sealed interface ZigUnionLayout {
	/** Default compiler-chosen layout (`union { ... }`, `union(enum) { ... }`, `union(Tag) { ... }`). */
	@JvmRecord
	data class Auto(val tag: ZigUnionTag?) : ZigUnionLayout

	/** Well-defined in-memory layout (`extern union { ... }`). */
	@JvmRecord
	data class Extern(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigUnionLayout, ZigNode

	/** Bit-packed layout (`bitpack union(u32) { ... }`). */
	@JvmRecord
	data class Bitpack(
		val backingType: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigUnionLayout, ZigNode
}

/**
 * Tag specification of an auto-layout [ZigType.Union].
 */
sealed interface ZigUnionTag : ZigNode {
	/** Compiler-generated enum tag (`union(enum)` or `union(enum(u8))`). */
	@JvmRecord
	data class AutoEnum(
		/** Backing integer type inside `enum(...)`, or `null` when inferred. */
		val backingType: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigUnionTag

	/** Explicit enum tag type (`union(Tag)`). */
	@JvmRecord
	data class Explicit(
		val expression: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigUnionTag
}

/**
 * A field of a [ZigType.Union], such as `count: i32`, `empty`, or `ok: u32 = 1`.
 */
@JvmRecord
data class ZigUnionField(
	val docComments: List<String>,
	val name: ZigName,
	/** Payload type expression (`: T`), or `null` when omitted (defaults to `void` in Zig). */
	val type: ZigExpression?,
	val alignment: ZigAlignment?,
	/**
	 * Explicit tag value expression (`= expr`), or `null` if none was written.
	 *
	 * Semantically valid only inside `union(enum(T))`.
	 */
	val tagValue: ZigExpression?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * A member of a [ZigType.ErrorSet], such as `OutOfMemory`.
 */
@JvmRecord
data class ZigErrorSetMember(
	val docComments: List<String>,
	val name: ZigName,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode