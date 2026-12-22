package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A declaration inside a Zig file or container type (`struct`, `enum`, `union`, or `opaque`).
 */
sealed interface ZigDeclaration : ZigNode

/**
 * A declaration modifier carrying its source span for downstream validation.
 */
sealed interface ZigModifier : ZigNode {
	@JvmRecord
	data class Pub(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Export(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Extern(
		val libraryName: ZigByteString?,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Inline(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Noinline(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Threadlocal(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier

	@JvmRecord
	data class Comptime(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigModifier
}

/**
 * An `align(expr)` or bit-aligned `align(expr:bit_offset:host_size)` clause.
 */
@JvmRecord
data class ZigAlignment(
	val expression: ZigExpression,
	val bitOffset: ZigExpression?,
	val hostSize: ZigExpression?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * Type annotation of a regular function parameter: either an explicit type expression or `anytype`.
 */
sealed interface ZigParameterType : ZigNode {
	@JvmRecord
	data class Explicit(
		val expression: ZigExpression,
	) : ZigParameterType {
		override val startOffset: CodeUnits get() = expression.startOffset
		override val width: CodeUnits get() = expression.width
	}

	@JvmRecord
	data class Anytype(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigParameterType
}

/**
 * A parameter in a function declaration or function type.
 */
sealed interface ZigParameter : ZigNode {
	@JvmRecord
	data class Regular(
		val docComments: List<String>,
		val isNoalias: Boolean,
		val isComptime: Boolean,
		val name: ZigIdentifier?,
		val type: ZigParameterType,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigParameter

	@JvmRecord
	data class Variadic(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigParameter
}

/**
 * Variable header shared by [ZigVarDeclaration] and destructuring variable bindings.
 */
@JvmRecord
data class ZigVarHeader(
	val isConst: Boolean,
	val name: ZigName?,
	val type: ZigExpression?,
	val alignment: ZigAlignment?,
	val addrSpace: ZigExpression?,
	val linkSection: ZigExpression?,
)

/**
 * Name of a `test` declaration, written either as a string literal or an identifier.
 */
sealed interface ZigTestName : ZigNode {
	@JvmRecord
	data class StringLiteral(
		val value: ZigByteString,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZigTestName

	@JvmRecord
	data class Identifier(
		val name: ZigName,
	) : ZigTestName {
		override val startOffset: CodeUnits get() = name.startOffset
		override val width: CodeUnits get() = name.width
	}
}

/**
 * A `const` or `var` declaration in either a container or a statement block.
 */
@JvmRecord
data class ZigVarDeclaration(
	val docComments: List<String>,
	val modifiers: List<ZigModifier>,
	val header: ZigVarHeader,
	val initializer: ZigExpression?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigDeclaration, ZigStatement {
	val isConst: Boolean get() = header.isConst
	val name: ZigName? get() = header.name
	val type: ZigExpression? get() = header.type
	val isPub: Boolean get() = modifiers.any { it is ZigModifier.Pub }
	val isExport: Boolean get() = modifiers.any { it is ZigModifier.Export }
	val isThreadlocal: Boolean get() = modifiers.any { it is ZigModifier.Threadlocal }
	val isComptime: Boolean get() = modifiers.any { it is ZigModifier.Comptime }
	val externLibrary: ZigByteString?
		get() = modifiers.filterIsInstance<ZigModifier.Extern>().firstOrNull()?.libraryName
}

/**
 * A function declaration (`fn name(params) ReturnType { ... }` or `extern fn ...;`).
 */
@JvmRecord
data class ZigFnDeclaration(
	val docComments: List<String>,
	val modifiers: List<ZigModifier>,
	val name: ZigName?,
	val parameters: List<ZigParameter>,
	val alignment: ZigAlignment?,
	val addrSpace: ZigExpression?,
	val linkSection: ZigExpression?,
	val callConv: ZigExpression?,
	val returnType: ZigExpression,
	val body: ZigBlock?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigDeclaration {
	val isPub: Boolean get() = modifiers.any { it is ZigModifier.Pub }
	val isExport: Boolean get() = modifiers.any { it is ZigModifier.Export }
	val isInline: Boolean get() = modifiers.any { it is ZigModifier.Inline }
	val isNoinline: Boolean get() = modifiers.any { it is ZigModifier.Noinline }
	val externLibrary: ZigByteString?
		get() = modifiers.filterIsInstance<ZigModifier.Extern>().firstOrNull()?.libraryName
}

/**
 * A field in a [ZigFile] or `struct` type.
 *
 * Positional tuple fields have `name == null`.
 */
@JvmRecord
data class ZigStructField(
	val docComments: List<String>,
	val isComptime: Boolean,
	val name: ZigIdentifier?,
	val type: ZigExpression,
	val alignment: ZigAlignment?,
	val defaultValue: ZigExpression?,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * A `test` declaration (`test "name" { ... }`, `test ident { ... }`, or `test { ... }`).
 */
@JvmRecord
data class ZigTestDeclaration(
	val name: ZigTestName?,
	val body: ZigBlock,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigDeclaration

/**
 * A container-level `comptime { ... }` declaration.
 */
@JvmRecord
data class ZigComptimeDeclaration(
	val body: ZigBlock,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigDeclaration

/**
 * Placeholder emitted when a container declaration could not be parsed.
 */
@JvmRecord
data class ZigErrorDeclaration(
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigDeclaration