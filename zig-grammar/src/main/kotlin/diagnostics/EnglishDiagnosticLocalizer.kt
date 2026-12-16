package com.zigocracy.sdk.zig.diagnostics

/**
 * Built-in English implementation of [DiagnosticLocalizer].
 */
object EnglishDiagnosticLocalizer : DiagnosticLocalizer {
	override fun localize(code: DiagnosticCode): DiagnosticPresentation = when (code) {
		// region StringError
		DiagnosticCode.StringError.UnterminatedString -> DiagnosticPresentation(
			message = "Unclosed string",
			help = "Add a closing double quote `\"` at the end of this string.",
		)

		DiagnosticCode.StringError.UnknownEscapeSequence -> DiagnosticPresentation(
			message = "Unknown escape sequence",
			note = "Valid Zig escapes are `\\n`, `\\r`, `\\t`, `\\\\`, `\\'`, `\\\"`, `\\xNN`, and `\\u{...}`.",
			help = "Write `\\\\` for a literal backslash, or use `\\xNN` for an arbitrary byte (for example `\\x00`).",
		)

		DiagnosticCode.StringError.MalformedHexEscape -> DiagnosticPresentation(
			message = "Invalid hex escape",
			note = "A `\\x` escape represents one byte using two hexadecimal digits.",
			help = "Write exactly two hex digits after `\\x`, for example `\\x0a` or `\\xFF`.",
		)

		DiagnosticCode.StringError.MalformedUnicodeEscape -> DiagnosticPresentation(
			message = "Invalid Unicode escape",
			note = "A `\\u{...}` escape represents a Unicode code point using 1 to 6 hexadecimal digits.",
			help = "Write 1 to 6 hex digits inside braces after `\\u`, for example `\\u{1f408}`.",
		)
		// endregion

		// region CharError
		DiagnosticCode.CharError.UnterminatedChar -> DiagnosticPresentation(
			message = "Unclosed character",
			help = "Add a closing single quote `'` at the end of this character.",
		)

		DiagnosticCode.CharError.EmptyCharLiteral -> DiagnosticPresentation(
			message = "Empty character",
			note = "Single quotes hold one Unicode code point.",
			help = "Write a character inside `''`, or use double quotes `\"\"` for an empty string.",
		)

		DiagnosticCode.CharError.OverlongCharLiteral -> DiagnosticPresentation(
			message = "Multiple characters in single quotes",
			note = "Single quotes hold one Unicode code point.",
			help = "Use double quotes `\"\"` for strings, or keep a single character inside `''`.",
		)
		// endregion

		// region CommentError
		DiagnosticCode.CommentError.AmbiguousCommentStyle -> DiagnosticPresentation(
			message = "Ambiguous comment style",
			note = "Four or more slashes like `////` are treated as a regular comment, not a doc comment.",
			help = "Use `///` for a doc comment, or add a space after `//` for a visual divider.",
		)
		// endregion

		// region NumberError
		DiagnosticCode.NumberError.LeadingZero -> DiagnosticPresentation(
			message = "Leading zero in number",
			note = "Zig does not use leading zeros for octal numbers.",
			help = "Remove the leading `0`, or use `0o` for octal numbers, for example `0o77`.",
		)

		DiagnosticCode.NumberError.MissingDigitAfterBase -> DiagnosticPresentation(
			message = "Missing digits after base prefix",
			help = "Write at least one digit after the base prefix, for example `0x1`, `0b1`, or `0o1`.",
		)

		DiagnosticCode.NumberError.InvalidDigit -> DiagnosticPresentation(
			message = "Invalid digit for number base",
			note = "Valid digits are `0-1` for binary (`0b`), `0-7` for octal (`0o`), `0-9` for decimal, and `0-9` or `a-f` for hex (`0x`).",
			help = "Replace the invalid digit, or change the base prefix if you meant another base.",
		)

		DiagnosticCode.NumberError.MalformedUnderscore -> DiagnosticPresentation(
			message = "Misplaced underscore in number",
			note = "Underscores are digit separators and can only appear between digits.",
			help = "Move or remove `_` so it only separates digits, for example `1_000` or `0xFF_00`.",
		)

		DiagnosticCode.NumberError.MultipleDecimalPoints -> DiagnosticPresentation(
			message = "Multiple decimal points in number",
			note = "A number can have only one decimal point.",
			help = "Remove the extra decimal point, for example `3.14`.",
		)

		DiagnosticCode.NumberError.MissingExponentDigits -> DiagnosticPresentation(
			message = "Missing exponent digits",
			note = "An exponent marker (`e` for decimal, `p` for hex) introduces a power-of-10 or power-of-2 scale.",
			help = "Write digits after `e` or `p`, for example `1e5` or `0x1p2`.",
		)
		// endregion
	}
}