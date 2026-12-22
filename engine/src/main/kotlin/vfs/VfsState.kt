package com.zigocracy.sdk.engine.vfs

/**
 * Immutable point-in-time state captured by [DefaultVfs.createSnapshot].
 *
 * Maintains the monotonic cascade invariant `highRevision <= mediumRevision <= lowRevision <= revision`.
 */
internal class VfsState(
	val revision: VfsRevision,
	val lowRevision: VfsRevision,
	val mediumRevision: VfsRevision,
	val highRevision: VfsRevision,
	val overlays: PagedTable<FileData.Text>,
	val diskCache: PagedTable<VfsReadResult>,
) {
	fun lastChangedAt(durability: Durability): VfsRevision = when (durability) {
		Durability.Low -> lowRevision
		Durability.Medium -> mediumRevision
		Durability.High -> highRevision
	}

	fun withTables(
		overlays: PagedTable<FileData.Text> = this.overlays,
		diskCache: PagedTable<VfsReadResult> = this.diskCache,
	): VfsState = VfsState(
		revision = revision,
		lowRevision = lowRevision,
		mediumRevision = mediumRevision,
		highRevision = highRevision,
		overlays = overlays,
		diskCache = diskCache,
	)

	fun withBumpedRevision(
		durability: Durability,
		overlays: PagedTable<FileData.Text> = this.overlays,
		diskCache: PagedTable<VfsReadResult> = this.diskCache,
	): VfsState {
		val next = revision.inc()
		return VfsState(
			revision = next,
			lowRevision = next,
			mediumRevision = if (durability >= Durability.Medium) next else mediumRevision,
			highRevision = if (durability >= Durability.High) next else highRevision,
			overlays = overlays,
			diskCache = diskCache,
		)
	}

	companion {
		val INITIAL = VfsState(
			revision = VfsRevision.INITIAL,
			lowRevision = VfsRevision.INITIAL,
			mediumRevision = VfsRevision.INITIAL,
			highRevision = VfsRevision.INITIAL,
			overlays = PagedTable.empty(),
			diskCache = PagedTable.empty(),
		)
	}
}