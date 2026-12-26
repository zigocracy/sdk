package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.ZigVersion

/**
 * Human-readable text for a single [DiagnosticCode].
 *
 * Fields follow a three-part structure:
 * - [message]: a concise summary of what went wrong.
 * - [note]: an optional calm explanation of *why* (the relevant language rule or context).
 * - [help]: an optional actionable suggestion on *how* to fix the issue, usually with an example.
 */
@JvmRecord
data class DiagnosticPresentation(
	val message: String,
	val note: String? = null,
	val help: String? = null,
)

/**
 * Translates structured [DiagnosticCode] values into user-facing [DiagnosticPresentation] text.
 *
 * ### Writing a Localization
 * - Return self-contained messages: a consumer may display any diagnostic on its own (for
 *   example, in an IDE hover) without surrounding diagnostics.
 * - Use plain text rather than Markdown. Wrap code snippets and tokens in backticks (`` `0o77` ``)
 *   so renderers can display them cleanly in both terminals and editors.
 * - Keep one canonical wording per locale; consumers handle medium-specific formatting and
 *   deduplication.
 */
interface DiagnosticLocalizer {
	fun localize(code: DiagnosticCode, zigVersion: ZigVersion): DiagnosticPresentation
}