package com.zigocracy.sdk.engine.vfs

import java.util.concurrent.atomic.AtomicLong

/**
 * Default thread-safe [Vfs] implementation backed by a [FileSystem].
 *
 * @param fileSystem Backend used to read [VfsPath.System] entries from disk.
 * @param durabilityRules Prefix rules assigning [Durability] tiers. Unmatched paths default to
 *   [Durability.Low].
 */
class DefaultVfs(
	private val fileSystem: FileSystem = OsFileSystem(),
	durabilityRules: List<DurabilityRule> = emptyList(),
) : Vfs {
	override val vfsId: VfsId = VfsId(nextVfsId.incrementAndGet())

	private val sortedRules: List<DurabilityRule> =
		durabilityRules.sortedByDescending { it.prefix.raw.length }

	private val interner = PathInterner()

	// Lock hierarchy: always acquire diskSyncLock before stateLock.
	private val diskSyncLock = Any()
	private val stateLock = Any()

	@Volatile
	private var state: VfsState = VfsState.INITIAL

	override fun intern(path: VfsPath): FileId = interner.intern(path)

	override fun pathOf(id: FileId): VfsPath? = interner.pathOf(id)

	override fun durabilityOf(path: VfsPath): Durability {
		for (rule in sortedRules) {
			if (rule.prefix.isPrefixOf(path)) return rule.durability
		}
		return Durability.Low
	}

	override fun setOverlay(path: VfsPath, text: String): Boolean {
		val id = interner.intern(path)
		val newOverlay = FileData.Text(text)
		val durability = durabilityOf(path)

		synchronized(stateLock) {
			val current = state
			val existingOverlay = current.overlays.get(id.raw)
			if (existingOverlay != null) {
				if (existingOverlay.data.text == text) return false
				state = current.withBumpedRevision(
					durability = durability,
					overlays = current.overlays.set(id.raw, OverlayEntry(newOverlay, matchedDiskBytes = null)),
				)
				return true
			}

			val cachedDisk = current.diskCache.get(id.raw)
			if (cachedDisk is VfsReadResult.Found && cachedDisk.data.contentEquals(newOverlay)) {
				val matchedBytes = cachedDisk.data as? FileData.Bytes
				state = current.withTables(
					overlays = current.overlays.set(id.raw, OverlayEntry(newOverlay, matchedBytes)),
				)
				return false
			}

			state = current.withBumpedRevision(
				durability = durability,
				overlays = current.overlays.set(id.raw, OverlayEntry(newOverlay, matchedDiskBytes = null)),
			)
			return true
		}
	}

	override fun removeOverlay(path: VfsPath): Boolean {
		val id = interner.lookupId(path) ?: return false
		if (state.overlays.get(id.raw) == null) return false

		val durability = durabilityOf(path)
		if (path is VfsPath.Virtual) {
			synchronized(stateLock) {
				val current = state
				if (current.overlays.get(id.raw) == null) return false
				state = current.withBumpedRevision(
					durability = durability,
					overlays = current.overlays.set(id.raw, null),
				)
				return true
			}
		}

		val systemPath = path as VfsPath.System
		synchronized(diskSyncLock) {
			if (state.overlays.get(id.raw) == null) return false
			val freshDisk = fileSystem.read(systemPath)

			synchronized(stateLock) {
				val current = state
				val removedOverlay = current.overlays.get(id.raw) ?: return false
				val updatedOverlays = current.overlays.set(id.raw, null)
				val updatedDiskCache = current.diskCache.set(id.raw, freshDisk)
				val changed = !VfsReadResult.Found(removedOverlay.data).contentEquals(freshDisk)

				state = if (changed) {
					current.withBumpedRevision(
						durability = durability,
						overlays = updatedOverlays,
						diskCache = updatedDiskCache,
					)
				} else {
					current.withTables(
						overlays = updatedOverlays,
						diskCache = updatedDiskCache,
					)
				}
				return changed
			}
		}
	}

	override fun sync(path: VfsPath.System): Boolean {
		val id = interner.lookupId(path) ?: return false
		val durability = durabilityOf(path)

		synchronized(diskSyncLock) {
			val freshDisk = fileSystem.read(path)

			synchronized(stateLock) {
				val current = state
				val prevDisk = current.diskCache.get(id.raw)
				if (prevDisk != null && prevDisk.contentEquals(freshDisk)) {
					return false
				}

				val updatedDiskCache = current.diskCache.set(id.raw, freshDisk)
				if (current.overlays.get(id.raw) != null) {
					state = current.withTables(diskCache = updatedDiskCache)
					return false
				}

				state = current.withBumpedRevision(
					durability = durability,
					diskCache = updatedDiskCache,
				)
				return true
			}
		}
	}

	override fun createSnapshot(): VfsSnapshot = DefaultVfsSnapshot(
		vfsId = vfsId,
		interner = interner,
		frozenState = state,
		fileSystem = fileSystem,
		onLazyDiskRead = ::tryPopulateDiskCache,
	)

	private fun tryPopulateDiskCache(id: FileId, result: VfsReadResult) {
		synchronized(stateLock) {
			val current = state
			if (current.diskCache.get(id.raw) == null) {
				state = current.withTables(diskCache = current.diskCache.set(id.raw, result))
			}
		}
	}

	companion {
		private val nextVfsId = AtomicLong(0L)
	}
}