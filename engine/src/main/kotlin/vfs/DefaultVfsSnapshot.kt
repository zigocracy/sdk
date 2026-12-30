package com.zigocracy.sdk.engine.vfs

import java.util.concurrent.ConcurrentHashMap

/**
 * Immutable [VfsSnapshot] implementation over a frozen [VfsState].
 *
 * Uncached [VfsPath.System] reads execute outside locks against [fileSystem], commit via
 * `putIfAbsent` for per-snapshot stability, and notify [onLazyDiskRead] so [DefaultVfs] can
 * populate an empty shared cache slot without overwriting concurrent syncs.
 */
internal class DefaultVfsSnapshot(
	override val vfsId: VfsId,
	private val interner: PathInterner,
	private val frozenState: VfsState,
	private val fileSystem: FileSystem,
	private val onLazyDiskRead: (FileId, VfsReadResult) -> Unit,
) : VfsSnapshot {
	private val memoizedReads = ConcurrentHashMap<Int, VfsReadResult>()

	override val revision: VfsRevision get() = frozenState.revision

	override fun lastChangedAt(durability: Durability): VfsRevision =
		frozenState.lastChangedAt(durability)

	override fun pathOf(id: FileId): VfsPath? = interner.pathOf(id)

	override fun resolveRelative(anchor: FileId, relativePath: String): FileId? {
		val anchorPath = interner.pathOf(anchor) ?: return null
		val parentDir = anchorPath.parent() ?: return null
		val resolved = parentDir.resolve(relativePath) ?: return null
		return interner.intern(resolved)
	}

	override fun hasOverlay(id: FileId): Boolean =
		frozenState.overlays.get(id.raw) != null

	internal fun overlayDiskBytes(id: FileId): FileData.Bytes? =
		frozenState.overlays.get(id.raw)?.matchedDiskBytes

	override fun read(id: FileId): VfsReadResult {
		frozenState.overlays.get(id.raw)?.let { return VfsReadResult.Found(it.data) }
		memoizedReads[id.raw]?.let { return it }
		frozenState.diskCache.get(id.raw)?.let { return it }

		val path = interner.pathOf(id) ?: return VfsReadResult.NotFound
		val loaded = when (path) {
			is VfsPath.Virtual -> VfsReadResult.NotFound
			is VfsPath.System -> fileSystem.read(path)
		}

		val winner = memoizedReads.putIfAbsent(id.raw, loaded) ?: loaded
		if (path is VfsPath.System && winner === loaded) {
			onLazyDiskRead(id, loaded)
		}
		return winner
	}
}