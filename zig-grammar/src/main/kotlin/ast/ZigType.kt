package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A type expression in the Zig AST.
 */
sealed interface ZigType : ZigExpression {
	@JvmRecord
	data class Optional(
		val child: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType

	@JvmRecord
	data class Pointer(
		val kind: ZigPointerKind,
		val isAllowzero: Boolean,
		val isConst: Boolean,
		val isVolatile: Boolean,
		val alignment: ZigAlignment?,
		val addrSpace: ZigExpression?,
		val child: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType {
		/**
		 * Sentinel expression of this pointer, such as `0` in `[:0]u8` or `[*:0]u8`.
		 *
		 * Evaluates to `null` if:
		 * - no sentinel was written, or
		 * - [kind] does not support sentinels.
		 *
		 * Match on [kind] to distinguish the two cases.
		 */
		val sentinel: ZigExpression?
			get() = when (kind) {
				is ZigPointerKind.Many -> kind.sentinel
				is ZigPointerKind.Slice -> kind.sentinel
				ZigPointerKind.One, ZigPointerKind.C -> null
			}
	}

	/**
	 * A fixed-size or inferred-length array type (`[N]T`, `[_]T`, `[N:0]T`, `[_:0]T`).
	 *
	 * For inferred-length arrays (`[_]T`), [length] is a [ZigBlank] carrying the span of `_`.
	 */
	@JvmRecord
	data class Array(
		val length: ZigExpression,
		val sentinel: ZigExpression?,
		val child: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType {
		val isInferredLength: Boolean get() = length is ZigBlank
	}

	/**
	 * An async frame pointer type (`anyframe->T`) or untyped `anyframe`.
	 *
	 * [returnType] is `null` for untyped `anyframe`.
	 */
	@JvmRecord
	data class Anyframe(
		val returnType: ZigExpression?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType

	/**
	 * A function type expression (`fn (a: i32) callconv(.c) void`).
	 */
	@JvmRecord
	data class Fn(
		val parameters: List<ZigParameter>,
		val callConv: ZigExpression?,
		val returnType: ZigExpression,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType

	/**
	 * A `struct { ... }` container type.
	 */
	@JvmRecord
	data class Struct(
		val topLevelDocComments: List<String>,
		val layout: ZigStructLayout,
		val fields: List<ZigStructField>,
		val declarations: List<ZigDeclaration>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType {
		/**
		 * Backing integer type of this struct, such as `u8` in `packed struct(u8)`.
		 *
		 * Evaluates to `null` if:
		 * - no backing type was written, or
		 * - [layout] is not [ZigStructLayout.Bitpack].
		 *
		 * Match on [layout] to distinguish the two cases.
		 */
		val backingType: ZigExpression?
			get() = (layout as? ZigStructLayout.Bitpack)?.backingType
	}

	/**
	 * An `enum { ... }` or `enum(T) { ... }` container type.
	 */
	@JvmRecord
	data class Enum(
		val topLevelDocComments: List<String>,
		val backingType: ZigExpression?,
		val fields: List<ZigEnumField>,
		val nonExhaustive: ZigBlank?,
		val declarations: List<ZigDeclaration>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType {
		/** `true` if this enum has no trailing `_` non-exhaustive marker. */
		val isExhaustive: Boolean get() = nonExhaustive == null
	}

	/**
	 * A `union { ... }` container type.
	 */
	@JvmRecord
	data class Union(
		val topLevelDocComments: List<String>,
		val layout: ZigUnionLayout,
		val fields: List<ZigUnionField>,
		val declarations: List<ZigDeclaration>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType {
		/**
		 * Tag specification of this union, such as `(enum)` or `(Tag)`.
		 *
		 * Evaluates to `null` if:
		 * - this union is untagged, or
		 * - [layout] is not [ZigUnionLayout.Auto].
		 *
		 * Match on [layout] to distinguish the two cases.
		 */
		val tag: ZigUnionTag?
			get() = (layout as? ZigUnionLayout.Auto)?.tag

		/**
		 * Backing integer type of this union, such as `u32` in `bitpack union(u32)`.
		 *
		 * Evaluates to `null` if:
		 * - no backing type was written, or
		 * - [layout] is not [ZigUnionLayout.Bitpack].
		 *
		 * Match on [layout] to distinguish the two cases.
		 */
		val backingType: ZigExpression?
			get() = (layout as? ZigUnionLayout.Bitpack)?.backingType
	}

	/**
	 * An `opaque { ... }` container type.
	 */
	@JvmRecord
	data class Opaque(
		val topLevelDocComments: List<String>,
		val declarations: List<ZigDeclaration>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType

	/**
	 * An `error { ... }` error set type.
	 */
	@JvmRecord
	data class ErrorSet(
		val members: List<ZigErrorSetMember>,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigType
}

/**
 * Multiplicity and optional sentinel of a [ZigType.Pointer].
 */
sealed interface ZigPointerKind {
	/** Single-item pointer (`*T`). */
	data object One : ZigPointerKind

	/** C pointer (`[*c]T`). */
	data object C : ZigPointerKind

	/** Many-item pointer (`[*]T` or `[*:sentinel]T`). */
	@JvmRecord
	data class Many(val sentinel: ZigExpression?) : ZigPointerKind

	/** Slice pointer (`[]T` or `[:sentinel]T`). */
	@JvmRecord
	data class Slice(val sentinel: ZigExpression?) : ZigPointerKind
}