package com.zigocracy.sdk.engine.vfs

/**
 * Coarse classification of a filesystem I/O failure.
 */
enum class IoErrorKind {
	PermissionDenied,
	ReadFailed,
}

/**
 * Value-typed outcome of reading a file through [FileSystem] or [VfsSnapshot].
 */
sealed interface VfsReadResult {
	@JvmRecord
	data class Found(val data: FileData) : VfsReadResult

	data object NotFound : VfsReadResult

	data object IsDirectory : VfsReadResult

	@JvmRecord
	data class TooLarge(val sizeBytes: Long, val maxBytes: Long) : VfsReadResult

	@JvmRecord
	data class IoError(val kind: IoErrorKind, val message: String) : VfsReadResult

	/**
	 * Returns `true` if [other] represents the same observable outcome, comparing [Found] payloads
	 * across [FileData.Text] and [FileData.Bytes] representations.
	 */
	fun contentEquals(other: VfsReadResult): Boolean = when {
		this is Found && other is Found -> data.contentEquals(other.data)
		else -> this == other
	}
}