package com.zigocracy.sdk.engine.vfs

/**
 * Assigns a [Durability] tier to all paths under [prefix].
 *
 * When multiple rules match a path, the rule with the longest [prefix] wins.
 */
@JvmRecord
data class DurabilityRule(
	val prefix: VfsPath,
	val durability: Durability,
)

/**
 * Mutable coordinator for workspace file identity, in-memory editor overlays, and disk cache
 * synchronization.
 *
 * Analysis passes do not read from [Vfs] directly; instead they obtain an immutable [VfsSnapshot]
 * via [createSnapshot].
 */
interface Vfs {
	/**
	 * Interns [path] into its eternal [FileId], allocating a new ID on first sight even if the
	 * file does not currently exist.
	 */
	fun intern(path: VfsPath): FileId

	/** Returns the canonical [VfsPath] for [id], or `null` if unknown to this VFS. */
	fun pathOf(id: FileId): VfsPath?

	/** Returns the effective [Durability] tier for [path]. */
	fun durabilityOf(path: VfsPath): Durability

	/**
	 * Installs or updates an in-memory text overlay for [path] (e.g., LSP `didOpen` / `didChange`).
	 *
	 * Does not synchronously read from [FileSystem] when [path] is not yet cached.
	 *
	 * @return `true` if observable content changed and the revision was incremented; `false` on
	 *   early cutoff when content is unchanged.
	 */
	fun setOverlay(path: VfsPath, text: String): Boolean

	/**
	 * Removes an active in-memory overlay for [path] (e.g., LSP `didClose`).
	 *
	 * For [VfsPath.System], re-reads current disk state so external edits made while the overlay
	 * was active are immediately visible.
	 *
	 * @return `true` if observable content changed and the revision was incremented; `false` if no
	 *   overlay was active or the disk file already matches the removed overlay.
	 */
	fun removeOverlay(path: VfsPath): Boolean

	/**
	 * Re-reads [path] from [FileSystem] and updates the shared disk cache.
	 *
	 * No-op if [path] has never been interned. If an overlay is active on [path], the cache is
	 * refreshed silently without bumping the revision.
	 *
	 * @return `true` if observable content changed and the revision was incremented.
	 */
	fun sync(path: VfsPath.System): Boolean

	/** Captures an immutable [VfsSnapshot] of the current VFS state in O(1). */
	fun createSnapshot(): VfsSnapshot
}

/**
 * Immutable workspace view used by concurrent analysis threads.
 *
 * Overlays and already-cached disk entries are frozen at snapshot creation time. Uncached files
 * are loaded lazily through [FileSystem] outside any lock and memoized for the lifetime of this
 * snapshot so repeated reads of the same [FileId] are strictly deterministic.
 */
interface VfsSnapshot {
	val revision: VfsRevision

	/**
	 * Returns the latest [VfsRevision] at which any file with durability `>=` [durability] changed.
	 *
	 * A cached query depending on inputs with minimum durability `D` and verified at `verifiedAt`
	 * remains valid when `verifiedAt >= lastChangedAt(D)`.
	 */
	fun lastChangedAt(durability: Durability): VfsRevision

	/** Returns the canonical [VfsPath] for [id], or `null` if unknown. */
	fun pathOf(id: FileId): VfsPath?

	/**
	 * Resolves [relativePath] relative to the parent directory of [anchor] and interns the
	 * resulting path into a [FileId].
	 *
	 * Returns `null` if [anchor] is unknown, has no parent directory, or [relativePath] is invalid
	 * or escapes above the root.
	 */
	fun resolveRelative(anchor: FileId, relativePath: String): FileId?

	/** Reads the current state of [id] in this snapshot. */
	fun read(id: FileId): VfsReadResult
}