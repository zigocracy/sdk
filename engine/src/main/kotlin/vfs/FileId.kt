package com.zigocracy.sdk.engine.vfs

/**
 * Opaque identifier for a canonical [VfsPath] inside a single [Vfs].
 *
 * [Vfs.intern] assigns a [FileId] to any valid path — whether it refers to an existing file,
 * a directory, or a missing path. The mapping is permanent: an assigned ID is never reassigned
 * to another path when files are moved or deleted.
 *
 * @see Vfs
 * @see VfsId
 */
@JvmInline
value class FileId internal constructor(internal val raw: Int) : Comparable<FileId> {
	override fun compareTo(other: FileId): Int = raw.compareTo(other.raw)

	override fun toString(): String = "FileId($raw)"
}