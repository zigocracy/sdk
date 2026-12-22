package com.zigocracy.sdk.engine.vfs

/**
 * Coarse classification of a [FileSystem] read failure, allowing callers to distinguish access
 * errors from general I/O errors without inspecting OS exceptions.
 */
enum class IoErrorKind {
	/** The host OS denied permission to read the file. */
	PermissionDenied,

	/** Any other I/O or path-conversion failure during reading. */
	ReadFailed,
}

/**
 * Value-typed outcome of reading a file through [FileSystem] or [VfsSnapshot].
 */
sealed interface VfsReadResult {
	/** File content was read successfully. */
	@JvmRecord
	data class Found(val data: FileData) : VfsReadResult

	/** No file exists at the requested path, or the virtual path has no active overlay. */
	data object NotFound : VfsReadResult

	/** The path refers to a directory rather than a regular file. */
	data object IsDirectory : VfsReadResult

	/** The file exceeded the configured [FileSystem] size limit before its bytes were loaded. */
	@JvmRecord
	data class TooLarge(val sizeBytes: Long, val maxBytes: Long) : VfsReadResult

	/** Reading failed with an OS or path error. */
	@JvmRecord
	data class IoError(val kind: IoErrorKind, val message: String) : VfsReadResult

	/**
	 * Returns `true` if [other] represents the same read outcome, comparing [Found] payloads
	 * across [FileData.Text] and [FileData.Bytes].
	 */
	fun contentEquals(other: VfsReadResult): Boolean = when {
		this is Found && other is Found -> data.contentEquals(other.data)
		else -> this == other
	}
}