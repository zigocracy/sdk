package com.zigocracy.sdk.engine.vfs

/**
 * Opaque, process-eternal identifier for a canonical [VfsPath].
 *
 * [Vfs.intern] assigns a stable [FileId] to any valid path — including paths that do not exist on
 * disk or point to a directory — and IDs are never recycled when a file is deleted or moved.
 */
@JvmInline
value class FileId internal constructor(internal val raw: Int) : Comparable<FileId> {
	override fun compareTo(other: FileId): Int = raw.compareTo(other.raw)

	override fun toString(): String = "FileId($raw)"
}