package com.zigocracy.sdk.engine.vfs

/**
 * Monotonic version counter incremented whenever observable content in a [Vfs] changes.
 */
@JvmInline
value class VfsRevision(val value: Long) : Comparable<VfsRevision> {
	override fun compareTo(other: VfsRevision): Int = value.compareTo(other.value)

	operator fun inc(): VfsRevision = VfsRevision(value + 1L)

	companion {
		val INITIAL = VfsRevision(0L)
	}
}