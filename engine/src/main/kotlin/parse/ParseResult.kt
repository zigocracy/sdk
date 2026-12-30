package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.IoErrorKind

/**
 * Outcome of reading, decoding, and parsing a file from a
 * [VfsSnapshot][com.zigocracy.sdk.engine.vfs.VfsSnapshot].
 *
 * @param T parsed content type returned in [Ok].
 */
sealed interface ParseResult<out T : ParsedContent> {
	/** File was read, decoded as valid UTF-8, and parsed into [content]. */
	@JvmRecord
	data class Ok<out T : ParsedContent>(val content: T) : ParseResult<T>

	/** File ID is unknown to the snapshot or has no visible content. */
	data object NotFound : ParseResult<Nothing>

	/** Path points to a directory rather than a regular file. */
	data object IsDirectory : ParseResult<Nothing>

	/** File exceeded the backing file system's size limit before being loaded. */
	@JvmRecord
	data class TooLarge(val sizeBytes: Long, val maxBytes: Long) : ParseResult<Nothing>

	/** Raw file bytes were not valid UTF-8. */
	data object InvalidUtf8 : ParseResult<Nothing>

	/** Underlying file system reported an I/O failure. */
	@JvmRecord
	data class IoError(val kind: IoErrorKind, val message: String) : ParseResult<Nothing>
}