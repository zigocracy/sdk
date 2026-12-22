package com.zigocracy.sdk.zig.literals

/**
 * Numeric literal bases supported by Zig, shared by the number scanner and literal decoders.
 */
internal enum class NumberBase(val radix: Int, val prefix: String) {
	Binary(radix = 2, prefix = "0b") {
		override fun isValidDigit(c: Char): Boolean = c == '0' || c == '1'
		override fun isExponentMarker(c: Char): Boolean = false
		override fun supportsFloat(): Boolean = false
	},
	Octal(radix = 8, prefix = "0o") {
		override fun isValidDigit(c: Char): Boolean = c in '0'..'7'
		override fun isExponentMarker(c: Char): Boolean = false
		override fun supportsFloat(): Boolean = false
	},
	Decimal(radix = 10, prefix = "") {
		override fun isValidDigit(c: Char): Boolean = c in '0'..'9'
		override fun isExponentMarker(c: Char): Boolean = c == 'e' || c == 'E'
		override fun supportsFloat(): Boolean = true
	},
	Hexadecimal(radix = 16, prefix = "0x") {
		override fun isValidDigit(c: Char): Boolean = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
		override fun isExponentMarker(c: Char): Boolean = c == 'p' || c == 'P'
		override fun supportsFloat(): Boolean = true
	};

	abstract fun isValidDigit(c: Char): Boolean
	abstract fun isExponentMarker(c: Char): Boolean
	abstract fun supportsFloat(): Boolean

	fun isValidCharacterInLiteral(c: Char): Boolean =
		isValidDigit(c) || isExponentMarker(c) || c == '_'

	companion {
		/**
		 * Identifies the [NumberBase] from the leading prefix of [raw] (`0x`, `0b`, `0o`, or none
		 * for [Decimal]).
		 */
		fun fromPrefix(raw: String): NumberBase = when {
			raw.startsWith(Hexadecimal.prefix) -> Hexadecimal
			raw.startsWith(Binary.prefix) -> Binary
			raw.startsWith(Octal.prefix) -> Octal
			else -> Decimal
		}
	}
}