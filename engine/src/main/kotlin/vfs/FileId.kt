package com.zigocracy.sdk.engine.vfs

/**
 * Opaque, process-eternal identifier for a canonical [VfsPath].
 *
 * IDs are assigned monotonically by [Vfs] and are never recycled, even when the underlying file
 * is deleted or moved.
 */
@JvmInline
value class FileId internal constructor(internal val raw: Int) : Comparable<FileId> {
	override fun compareTo(other: FileId): Int = raw.compareTo(other.raw)

	override fun toString(): String = "FileId($raw)"
}