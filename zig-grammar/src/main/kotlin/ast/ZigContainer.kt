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