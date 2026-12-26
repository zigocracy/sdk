package com.zigocracy.sdk.zig.literals

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.util.HexFormat
import kotlin.math.abs
import kotlin.text.unicode.CodePoint

internal sealed interface StringDecodeResult {
	@JvmInline
	value class Ok(val text: String) : StringDecodeResult

	data object InvalidUtf8 : StringDecodeResult

	data object Malformed : StringDecodeResult
}

internal sealed interface QuotedIdentifierResult {
	@JvmInline
	value class Ok(val text: String) : QuotedIdentifierResult

	data object NullByte : QuotedIdentifierResult

	data object InvalidUtf8 : QuotedIdentifierResult

	data object Malformed : QuotedIdentifierResult
}

internal sealed interface FloatDecodeResult {
	@JvmInline
	value class Ok(val value: BigDecimal) : FloatDecodeResult

	data object ExponentOutOfRange : FloatDecodeResult

	data object Malformed : FloatDecodeResult
}

/**
 * Decodes raw Zig and ZON literal tokens into JVM values.
 *
 * Syntax errors on malformed tokens are left to the lexer.
 */
internal object LiteralDecoder {

	private const val MAX_HEX_FLOAT_BINARY_EXPONENT = 100_000
	private val BIG_FIVE = BigInteger.valueOf(5)

	// region Strings

	/**
	 * Decodes a single-line string literal (`"..."`) into raw bytes, preserving Zig byte-slice
	 * semantics (including arbitrary `\xNN` byte escapes).
	 */
	fun decodeStringBytes(raw: String): ByteArray? {
		val cursor = SliceCursor.insideQuotes(raw, '"') ?: return null
		val out = ByteArrayOutputStream(cursor.remaining)

		while (cursor.hasNext) {
			if (cursor.eat('\\')) {
				when (val esc = parseEscape(cursor) ?: return null) {
					is Escape.RawByte -> out.write(esc.value)
					is Escape.Unicode -> out.writeUtf8(esc.codePoint)
				}
			} else {
				val cp = cursor.nextCodePointOrNull() ?: return null
				out.writeUtf8(cp)
			}
		}

		return out.toByteArray()
	}

	/**
	 * Decodes a single-line string literal (`"..."`) as a UTF-8 string.
	 */
	fun decodeString(raw: String): StringDecodeResult {
		if ('\\' !in raw) {
			val stripped = stripQuotes(raw, '"') ?: return StringDecodeResult.Malformed
			return StringDecodeResult.Ok(stripped)
		}

		val bytes = decodeStringBytes(raw) ?: return StringDecodeResult.Malformed
		return try {
			StringDecodeResult.Ok(bytes.decodeToString(throwOnInvalidSequence = true))
		} catch (_: CharacterCodingException) {
			StringDecodeResult.InvalidUtf8
		}
	}

	/**
	 * Decodes a quoted identifier (`@"..."`) into a UTF-8 name.
	 *
	 * Null bytes and invalid UTF-8 are reported as distinct outcomes so AST builders can emit
	 * targeted diagnostics.
	 */
	fun decodeQuotedIdentifier(raw: String): QuotedIdentifierResult {
		if (!raw.startsWith("@\"")) return QuotedIdentifierResult.Malformed
		return when (val decoded = decodeString(raw.drop(1))) {
			is StringDecodeResult.Ok ->
				if ('\u0000' in decoded.text) QuotedIdentifierResult.NullByte else QuotedIdentifierResult.Ok(decoded.text)
			StringDecodeResult.InvalidUtf8 -> QuotedIdentifierResult.InvalidUtf8
			StringDecodeResult.Malformed -> QuotedIdentifierResult.Malformed
		}
	}

	/**
	 * Joins consecutive `\\...` multiline string token slices into a single [String].
	 *
	 * Line breaks (`\n`, `\r\n`, `\r`) are tokenized separately as `Newline` tokens and are not
	 * part of the input slices.
	 */
	fun decodeMultilineString(parts: List<String>): String =
		parts.joinToString("\n") { it.removePrefix("\\\\") }

	// endregion

	// region Characters

	/**
	 * Decodes a character literal (`'...'`) into a Unicode [CodePoint].
	 */
	fun decodeChar(raw: String): CodePoint? {
		val cursor = SliceCursor.insideQuotes(raw, '\'') ?: return null
		if (!cursor.hasNext) return null

		val cp = if (cursor.eat('\\')) {
			when (val esc = parseEscape(cursor) ?: return null) {
				is Escape.RawByte -> CodePoint(esc.value)
				is Escape.Unicode -> esc.codePoint
			}
		} else {
			cursor.nextCodePointOrNull() ?: return null
		}

		return if (!cursor.hasNext) cp else null
	}

	// endregion

	// region Numbers

	/**
	 * Decodes a Zig integer literal (`42`, `0x2A`, `0b1010`, `0o755`) into an arbitrary-precision
	 * [BigInteger].
	 */
	fun decodeInteger(raw: String): BigInteger? {
		val clean = raw.replace("_", "")
		if (clean.isEmpty() || !clean.first().isDigit()) return null

		val base = NumberBase.fromPrefix(clean)
		val digits = clean.removePrefix(base.prefix)
		if (digits.isEmpty() || !digits.all(base::isValidDigit)) return null

		return BigInteger(digits, base.radix)
	}

	/**
	 * Decodes a decimal or hexadecimal float literal (`3.14`, `1e-5`, `0x1.fp3`, `0x1.f`) into an
	 * exact [BigDecimal], preserving `comptime_float` (`f128`) precision.
	 */
	fun decodeFloat(raw: String): FloatDecodeResult {
		val clean = raw.replace("_", "")
		if (clean.isEmpty() || !clean.first().isDigit()) return FloatDecodeResult.Malformed

		val base = NumberBase.fromPrefix(clean)
		return when (base) {
			NumberBase.Decimal -> decodeDecimalFloat(clean)
			NumberBase.Hexadecimal -> decodeHexFloat(clean.removePrefix(base.prefix))
			NumberBase.Binary, NumberBase.Octal -> FloatDecodeResult.Malformed
		}
	}

	private fun decodeDecimalFloat(clean: String): FloatDecodeResult = try {
		FloatDecodeResult.Ok(BigDecimal(clean))
	} catch (_: NumberFormatException) {
		val expIndex = clean.indexOfFirst { it == 'e' || it == 'E' }
		if (expIndex != -1 && isValidExponentOverflow(clean.substring(expIndex + 1))) {
			FloatDecodeResult.ExponentOutOfRange
		} else {
			FloatDecodeResult.Malformed
		}
	}

	private fun decodeHexFloat(body: String): FloatDecodeResult {
		val expIndex = body.indexOfFirst(NumberBase.Hexadecimal::isExponentMarker)
		val mantissaPart = if (expIndex == -1) body else body.substring(0, expIndex)
		val binaryExp = if (expIndex == -1) {
			0
		} else {
			val expText = body.substring(expIndex + 1)
			expText.toIntOrNull() ?: return if (isValidExponentOverflow(expText)) {
				FloatDecodeResult.ExponentOutOfRange
			} else {
				FloatDecodeResult.Malformed
			}
		}

		val dotParts = mantissaPart.split('.')
		if (dotParts.size > 2) return FloatDecodeResult.Malformed

		val intPart = dotParts[0]
		val fracPart = dotParts.getOrElse(1) { "" }
		val hexDigits = intPart + fracPart
		if (hexDigits.isEmpty() || !hexDigits.all(NumberBase.Hexadecimal::isValidDigit)) {
			return FloatDecodeResult.Malformed
		}

		val totalBinaryExp = binaryExp.toLong() - 4L * fracPart.length
		val mantissa = BigInteger(hexDigits, 16)
		if (mantissa == BigInteger.ZERO) return FloatDecodeResult.Ok(BigDecimal.ZERO)

		// Factor out trailing zero bits so the mantissa is odd; an odd integer times 5^k never ends
		// in a decimal zero, avoiding BigDecimal.stripTrailingZeros() on large f128 exponents.
		val trailingZeroBits = mantissa.lowestSetBit
		val oddMantissa = mantissa.shiftRight(trailingZeroBits)
		val adjustedBinaryExp = totalBinaryExp + trailingZeroBits
		if (abs(adjustedBinaryExp) > MAX_HEX_FLOAT_BINARY_EXPONENT) {
			return FloatDecodeResult.ExponentOutOfRange
		}

		val shift = adjustedBinaryExp.toInt()
		val value = if (shift >= 0) {
			BigDecimal(oddMantissa.shiftLeft(shift))
		} else {
			val negShift = -shift
			BigDecimal(oddMantissa.multiply(BIG_FIVE.pow(negShift)), negShift)
		}
		return FloatDecodeResult.Ok(value)
	}

	private fun isValidExponentOverflow(expText: String): Boolean {
		val digits = expText.removePrefix("+").removePrefix("-")
		return digits.isNotEmpty() && digits.all { it in '0'..'9' }
	}

	// endregion

	// region Escape parsing & cursor

	private sealed interface Escape {
		@JvmRecord
		data class RawByte(val value: Int) : Escape

		@JvmRecord
		data class Unicode(val codePoint: CodePoint) : Escape
	}

	private fun parseEscape(cursor: SliceCursor): Escape? {
		if (!cursor.hasNext) return null
		val specifier = cursor.nextChar()

		Escapes.decodeSimple(specifier)?.let { decoded ->
			return Escape.RawByte(decoded.code)
		}

		return when (specifier) {
			'x' -> cursor.takeHex(Escapes.HEX_DIGITS)?.let(Escape::RawByte)

			'u' -> {
				if (!cursor.eat('{')) return null
				val rawCp = cursor.takeHexUntil('}', Escapes.UNICODE_DIGIT_RANGE) ?: return null
				val cp = toValidScalarCodePoint(rawCp) ?: return null
				Escape.Unicode(cp)
			}

			else -> null
		}
	}

	private fun stripQuotes(raw: String, quote: Char): String? =
		if (raw.length >= 2 && raw.first() == quote && raw.last() == quote) {
			raw.substring(1, raw.length - 1)
		} else {
			null
		}

	private fun toValidScalarCodePoint(value: Int): CodePoint? =
		if (Character.isValidCodePoint(value) && value !in Char.MIN_SURROGATE.code..Char.MAX_SURROGATE.code) {
			CodePoint(value)
		} else {
			null
		}

	private fun ByteArrayOutputStream.writeUtf8(cp: CodePoint) {
		if (cp.code <= 0x7F) {
			write(cp.code)
		} else {
			write(cp.toString().toByteArray(Charsets.UTF_8))
		}
	}

	/**
	 * Lightweight forward cursor over a `[pos, end)` slice of a literal token, keeping index math
	 * out of the escape and character decoding logic.
	 */
	private class SliceCursor(
		private val text: String,
		private var pos: Int,
		private val end: Int,
	) {
		val hasNext: Boolean get() = pos < end
		val remaining: Int get() = end - pos

		fun nextChar(): Char = text[pos++]

		fun eat(expected: Char): Boolean {
			if (pos >= end || text[pos] != expected) return false
			pos++
			return true
		}

		fun nextCodePointOrNull(): CodePoint? {
			val rawCp = Character.codePointAt(text, pos)
			val cp = toValidScalarCodePoint(rawCp) ?: return null
			pos += Character.charCount(rawCp)
			return cp
		}

		fun takeHex(count: Int): Int? {
			if (pos + count > end) return null
			val value = parseHexDigits(pos, pos + count) ?: return null
			pos += count
			return value
		}

		fun takeHexUntil(delimiter: Char, lengthRange: IntRange): Int? {
			val close = text.indexOf(delimiter, pos)
			if (close == -1 || close >= end || close - pos !in lengthRange) return null
			val value = parseHexDigits(pos, close) ?: return null
			pos = close + 1
			return value
		}

		private fun parseHexDigits(start: Int, endIndex: Int): Int? =
			try {
				HexFormat.fromHexDigits(text, start, endIndex)
			} catch (_: IllegalArgumentException) {
				null
			}

		companion {
			fun insideQuotes(raw: String, quote: Char): SliceCursor? {
				if (raw.length < 2 || raw.first() != quote || raw.last() != quote) return null
				return SliceCursor(raw, pos = 1, end = raw.length - 1)
			}
		}
	}

	// endregion
}