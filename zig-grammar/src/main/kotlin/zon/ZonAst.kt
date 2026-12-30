package com.zigocracy.sdk.zig.zon

import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.text.CodeUnits
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.text.unicode.CodePoint

/**
 * Typed, error-tolerant ZON document.
 *
 * ```kotlin
 * val stream = Parser.parseZon(StringTextStream(source))
 * val doc = stream.toZonAst(source)
 * val struct = doc.root as? ZonStruct
 * val version = (struct?.get("version") as? ZonString)?.value
 * ```
 *
 * [astDiagnostics] contains only the
 * [ZonError][com.zigocracy.sdk.zig.diagnostics.DiagnosticCode.ZonError] diagnostics reported while
 * building the document. Lexer and parser diagnostics stay on the source
 * [SyntaxStream][com.zigocracy.sdk.zig.syntax.SyntaxStream]; call
 * [mergeDiagnostics][com.zigocracy.sdk.zig.diagnostics.mergeDiagnostics] to combine both lists in
 * source order.
 *
 * @see SyntaxStream.toZonAst
 */
@JvmRecord
data class ZonDocument(
	val root: ZonValue,
	val astDiagnostics: List<SyntaxDiagnostic>,
)

/**
 * A typed value in the ZON Abstract Syntax Tree.
 *
 * Positions cover the half-open UTF-16 range `[startOffset, endOffset)` in the parsed input.
 */
sealed interface ZonValue {
	val startOffset: CodeUnits
	val width: CodeUnits
	val endOffset: CodeUnits get() = startOffset + width
}

@JvmRecord
data class ZonNull(
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonBoolean(
	val value: Boolean,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonInteger(
	val value: BigInteger,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

sealed interface ZonFloat : ZonValue {
	@JvmRecord
	data class Finite(
		val value: BigDecimal,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZonFloat

	@JvmRecord
	data class Infinity(
		val isNegative: Boolean,
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZonFloat

	@JvmRecord
	data class NaN(
		override val startOffset: CodeUnits,
		override val width: CodeUnits,
	) : ZonFloat
}

@JvmRecord
data class ZonChar(
	val value: CodePoint,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonString(
	val value: String,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonEnumLiteral(
	val name: String,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

/**
 * An empty `.{}` initializer, which ZON allows as either an empty struct or an empty tuple/slice.
 */
@JvmRecord
data class ZonEmpty(
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonTuple(
	val elements: List<ZonValue>,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue

@JvmRecord
data class ZonField(
	val name: String,
	val value: ZonValue,
	val nameStartOffset: CodeUnits,
	val nameWidth: CodeUnits,
	val startOffset: CodeUnits,
	val width: CodeUnits,
)

@JvmRecord
data class ZonStruct(
	val fields: List<ZonField>,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue {
	/** Returns the first field value named [name], or `null` if no such field exists. */
	operator fun get(name: String): ZonValue? = fields.firstOrNull { it.name == name }?.value
}

/**
 * Placeholder value emitted when a ZON expression is malformed or uses a Zig construct not allowed
 * in ZON.
 */
@JvmRecord
data class ZonError(
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZonValue