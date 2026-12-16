package com.zigocracy.sdk.zig.lexer

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * A lexical error or warning within a single token.
 *
 * Offsets are token-local, measured from the start of this token rather than the start of the
 * source text.
 *
 * @param code The diagnostic code and severity.
 * @param startOffset Start offset of the issue relative to the beginning of this token.
 * @param width Length of the affected span (`0` for a point diagnostic).
 */
@JvmRecord
data class TokenDiagnostic(
	val code: DiagnosticCode,
	val startOffset: CodeUnits,
	val width: CodeUnits
) {
	/**
	 * The end position of the issue, counted from the start of the token.
	 */
	val endOffset: CodeUnits get() = startOffset + width
}