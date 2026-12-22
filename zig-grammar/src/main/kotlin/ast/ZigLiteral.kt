package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.text.unicode.CodePoint

/**
 * Decoded literal expression in the Zig AST.
 */
sealed interface ZigLiteral : ZigExpression

@JvmRecord
data class ZigIntLiteral(
	val value: BigInteger,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigLiteral

@JvmRecord
data class ZigFloatLiteral(
	val value: BigDecimal,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigLiteral

@JvmRecord
data class ZigCharLiteral(
	val value: CodePoint,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigLiteral

/**
 * Decoded string literal covering both single-line (`"..."`) and multiline (`\\...`) syntax.
 */
@JvmRecord
data class ZigStringLiteral(
	val value: ZigByteString,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigLiteral