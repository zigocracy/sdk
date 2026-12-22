package com.zigocracy.sdk.zig.literals

/**
 * Canonical lexical rules for Zig escape sequences, shared by the scanner and literal decoders.
 */
internal object Escapes {
	const val HEX_DIGITS: Int = 2
	const val MIN_UNICODE_DIGITS: Int = 1
	const val MAX_UNICODE_DIGITS: Int = 6
	val UNICODE_DIGIT_RANGE: IntRange = MIN_UNICODE_DIGITS..MAX_UNICODE_DIGITS

	/**
	 * Decodes a single-character escape specifier (`n`, `r`, `t`, `\`, `'`, `"`) into its
	 * character value, or returns `null` if [specifier] is not a simple Zig escape.
	 */
	fun decodeSimple(specifier: Char): Char? = when (specifier) {
		'n' -> '\n'
		'r' -> '\r'
		't' -> '\t'
		'\\' -> '\\'
		'\'' -> '\''
		'"' -> '"'
		else -> null
	}

	/**
	 * Returns `true` if [specifier] is a valid single-character Zig escape specifier.
	 */
	fun isSimple(specifier: Char): Boolean = decodeSimple(specifier) != null
}