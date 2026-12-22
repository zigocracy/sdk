package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.IoErrorKind

/**
 * Outcome of reading, decoding, and parsing a workspace file from a [VfsSnapshot][com.zigocracy.sdk.engine.vfs.VfsSnapshot].
 */
sealed interface ParseResult {
	@JvmRecord
	data class Parsed(val file: ParsedFile) : ParseResult

	data object NotFound : ParseResult

	data object IsDirectory : ParseResult

	@JvmRecord
	data class TooLarge(val sizeBytes: Long, val maxBytes: Long) : ParseResult

	data object InvalidUtf8 : ParseResult

	@JvmRecord
	data class IoError(val kind: IoErrorKind, val message: String) : ParseResult
}