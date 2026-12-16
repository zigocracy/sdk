package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A problem reported during lexing or parsing, located in a parsed document or snippet.
 *
 * ### Span and Coordinates
 * The affected region is a half-open range `[startOffset, endOffset)` in [CodeUnits],
 * measured from the beginning of the parsed [TextStream][com.zigocracy.sdk.zig.text.TextStream].
 *
 * A diagnostic span can cover:
 * - part of a token (for example, an invalid escape sequence inside a string),
 * - one or more tokens (for example, an unexpected keyword or malformed expression), or
 * - a single insertion point when [width] is `0` (for example, a missing semicolon).
 *
 * @param code The diagnostic code and severity.
 * @param startOffset Inclusive start offset of the affected span, from the start of the parsed text.
 * @param width Length of the affected span, or `0` for a point diagnostic.
 * @see com.zigocracy.sdk.zig.lexer.TokenDiagnostic
 */
@JvmRecord
data class SyntaxDiagnostic(
	val code: DiagnosticCode,
	val startOffset: CodeUnits,
	val width: CodeUnits,
) {
	/**
	 * End offset (exclusive) of the affected span: [startOffset] + [width].
	 */
	val endOffset: CodeUnits get() = startOffset + width
}