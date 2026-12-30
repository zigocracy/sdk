package com.zigocracy.sdk.engine.vfs

/**
 * Process-unique identifier for a [Vfs] instance, shared by every [VfsSnapshot] it creates.
 *
 * Separate [Vfs] instances assign [FileId] values independently, so the same [FileId] can refer to
 * different files across environments (such as a local OS and a container). Pair [VfsId] with
 * [FileId] to identify a file across multiple [Vfs] instances.
 *
 * @see Vfs
 * @see FileId
 */
@JvmInline
value class VfsId internal constructor(internal val raw: Long) : Comparable<VfsId> {
	override fun compareTo(other: VfsId): Int = raw.compareTo(other.raw)

	override fun toString(): String = "VfsId($raw)"
}