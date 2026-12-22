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
 * A thread-safe virtual file system for a Zig workspace.
 *
 * A workspace mixes files on disk, unsaved overlays, and virtual files. Reading directly from a
 * changing workspace while background analysis runs causes races and torn reads. [Vfs] splits
 * writes from reads: you apply edits and disk refreshes to [Vfs], then take an immutable
 * [VfsSnapshot] for analysis.
 *
 * Operations fall into three groups:
 * - **Path identity ([intern], [pathOf]):** maps each [VfsPath] to an eternal 4-byte [FileId]
 *   used by snapshots, graphs, and caches.
 * - **Overlays and disk sync ([setOverlay], [removeOverlay], [sync]):** updates workspace state
 *   and returns `true` only when the file's *visible content* changes.
 * - **Snapshots ([createSnapshot]):** captures an immutable [VfsSnapshot] for concurrent readers.
 *
 * ```kotlin
 * val vfs = DefaultVfs()
 * val id = vfs.intern(mainPath)
 * vfs.setOverlay(mainPath, "pub fn main() void {}")
 *
 * val snapshot = vfs.createSnapshot()
 * val result = snapshot.read(id)
 * ```
 *
 * ### Working with Overlays and Disk Sync
 * Call [setOverlay] to shadow a file with in-memory text. The overlay stays active across new
 * snapshots until you call [removeOverlay]. When files change on disk, call [sync] to refresh
 * the shared cache. Any active overlay remains visible, so syncing an overlaid file refreshes
 * the disk cache silently and returns `false`.
 *
 * ### Tracking Changes
 * Every change to visible content advances a monotonic [VfsRevision]. Grouping stable paths like
 * the Zig standard library under [Durability.High] lets downstream caches skip re-checking them
 * when only [Durability.Low] project files change. Unchanged writes return `false` and leave all
 * revisions untouched.
 *
 * ### Reading and Parsing Files
 * Once you hold a [VfsSnapshot], choose the layer that fits your task:
 * - For raw bytes or text (such as `@embedFile`), call [VfsSnapshot.read] to get [FileData].
 * - For single-pass Zig or ZON parsing (such as CLI tools), call
 *   [ParsedFile.parse][com.zigocracy.sdk.engine.parse.ParsedFile.parse].
 * - For repeated queries across edits (such as an LSP server), share a
 *   [ParseCache][com.zigocracy.sdk.engine.parse.ParseCache].
 *
 * @see VfsSnapshot
 */
interface Vfs {
	// region Path Identity

	/** Returns the eternal [FileId] for [path], allocating one on first sight. */
	fun intern(path: VfsPath): FileId

	/** Returns the canonical [VfsPath] for [id], or `null` if [id] is unknown to this VFS. */
	fun pathOf(id: FileId): VfsPath?

	/**
	 * Resolves the [Durability] tier for [path] using the configured [DurabilityRule]s.
	 *
	 * The rule with the longest matching segment prefix wins. Unmatched paths — including all
	 * virtual paths — default to [Durability.Low].
	 */
	fun durabilityOf(path: VfsPath): Durability

	// endregion

	// region Overlays and Sync

	/**
	 * Installs or updates an in-memory text overlay for [path].
	 *
	 * The overlay shadows the underlying [FileSystem] entry in subsequent snapshots until you
	 * call [removeOverlay].
	 *
	 * @return `true` if the file's visible content changed and the revision advanced; `false`
	 *   when [text] already matches the visible content.
	 * @see removeOverlay
	 */
	fun setOverlay(path: VfsPath, text: String): Boolean

	/**
	 * Removes an active overlay for [path].
	 *
	 * For a system path, refreshes the file from [FileSystem] so external disk edits made while
	 * the overlay was active become visible immediately.
	 *
	 * @return `true` if the file's visible content changed and the revision advanced; `false` if
	 *   no overlay was active or the refreshed disk content matches the removed overlay.
	 * @see setOverlay
	 */
	fun removeOverlay(path: VfsPath): Boolean

	/**
	 * Refreshes [path] from [FileSystem] and updates the shared disk cache.
	 *
	 * Uninterned paths are ignored. When an overlay is active on [path], the disk cache refreshes
	 * silently while the overlay remains visible.
	 *
	 * @return `true` if the file's visible content changed and the revision advanced.
	 */
	fun sync(path: VfsPath.System): Boolean

	// endregion

	// region Snapshots

	/** Captures an immutable [VfsSnapshot] of the current workspace state. */
	fun createSnapshot(): VfsSnapshot

	// endregion
}

/**
 * An immutable workspace view shared across concurrent analysis threads.
 *
 * Active overlays and previously cached disk entries are frozen when the snapshot is created.
 * Uncached system paths load lazily through [FileSystem] on first access and stay memoized for
 * this snapshot's lifetime. Repeated calls to [read] for the same [FileId] always return the same
 * [VfsReadResult].
 *
 * ```kotlin
 * val snapshot = vfs.createSnapshot()
 * val mainResult = snapshot.read(mainId)
 * val utilId = snapshot.resolveRelative(mainId, "utils.zig")
 * val utilResult = utilId?.let(snapshot::read)
 * ```
 *
 * @see Vfs.createSnapshot
 */
interface VfsSnapshot {
	val revision: VfsRevision

	/**
	 * Returns the latest [VfsRevision] at which any file with durability at least [durability]
	 * changed, following the cascading rules of [Durability].
	 *
	 * A cached query whose inputs have minimum durability `D` and that was verified at
	 * `verifiedAt` remains valid while `verifiedAt >= lastChangedAt(D)`.
	 */
	fun lastChangedAt(durability: Durability): VfsRevision

	/** Returns the canonical [VfsPath] for [id], or `null` if unknown. */
	fun pathOf(id: FileId): VfsPath?

	/**
	 * Resolves [relativePath] against the parent directory of [anchor] and interns the resulting
	 * path into a [FileId].
	 *
	 * Resolution stays inside the anchor's path space.
	 *
	 * @return the interned [FileId], or `null` if [anchor] is unknown, has no parent directory,
	 *   or [relativePath] is invalid or escapes above the root.
	 */
	fun resolveRelative(anchor: FileId, relativePath: String): FileId?

	/**
	 * Reads the [VfsReadResult] for [id] in this snapshot.
	 *
	 * Returns the frozen overlay or cached disk entry when present. Otherwise loads an uncached
	 * system path via [FileSystem] and memoizes the result for this snapshot. Returns
	 * [VfsReadResult.NotFound] for an unknown [id] or a virtual path without an active overlay.
	 */
	fun read(id: FileId): VfsReadResult
}