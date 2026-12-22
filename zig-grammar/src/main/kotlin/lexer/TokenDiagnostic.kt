package com.zigocracy.sdk.zig.lexer

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A lexical problem found within a single token by [Tokenizer].
 *
 * ### Token-Local Coordinates
 * The affected region is a half-open range `[startOffset, endOffset)` in [CodeUnits],
 * measured from the beginning of this token.
 *
 * A span can cover:
 * - a malformed portion of the token (for example, an invalid escape sequence or digit), or
 * - a single point when [width] is `0` (for example, an unterminated string at EOF).
 *
 * For diagnostics in document coordinates on a parsed [SyntaxStream][com.zigocracy.sdk.zig.syntax.SyntaxStream],
 * see [SyntaxDiagnostic][com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic].
 *
 * @param code The diagnostic code and severity.
 * @param startOffset Inclusive start offset of the issue relative to the start of this token.
 * @param width Length of the affected span, or `0` for a point diagnostic.
 */
@JvmRecord
data class TokenDiagnostic(
	val code: DiagnosticCode,
	val startOffset: CodeUnits,
	val width: CodeUnits
) {
	/**
	 * End offset (exclusive) of the affected span relative to this token: [startOffset] + [width].
	 */
	val endOffset: CodeUnits get() = startOffset + width
}