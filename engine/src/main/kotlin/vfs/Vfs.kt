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
 * A thread-safe virtual file system for one isolated environment (such as a local OS or a
 * container).
 *
 * Disk files change asynchronously while editors hold unsaved buffers and background threads
 * analyze code. [Vfs] separates writes from reads: apply edits and disk refreshes here, then
 * capture an immutable [VfsSnapshot] for concurrent readers.
 *
 * ```kotlin
 * val vfs = DefaultVfs()
 * val mainId = vfs.intern(mainPath)
 * vfs.setOverlay(mainPath, "pub fn main() void {}")
 *
 * val snapshot = vfs.createSnapshot()
 * val result = snapshot.read(mainId)
 * ```
 *
 * ### File and VFS Identity
 *
 * Calling [intern] maps any canonical [VfsPath] to a permanent [FileId] used for all lookups
 * within this VFS and its snapshots.
 *
 * Separate VFS instances assign file IDs independently, so the same ID can refer to different
 * files in two environments. To distinguish them, each VFS has a process-unique [VfsId] (shared
 * by its snapshots) — pair [VfsId] with [FileId] whenever you track files across multiple
 * instances.
 *
 * ### Overlays and Disk Sync
 *
 * Each file in a VFS comes from one of two sources: an in-memory **overlay** (such as an unsaved
 * editor buffer or a virtual file) or the underlying [FileSystem] on disk. When both exist for
 * the same path, the overlay takes precedence:
 *
 * - Call [setOverlay] to shadow a path with in-memory text. The overlay stays active in future
 *   snapshots until you call [removeOverlay].
 * - Disk reads are cached across snapshots, so external edits on disk are not picked up
 *   automatically. Call [sync] when your file watcher reports a disk change (or call
 *   [removeOverlay], which refreshes a [VfsPath.System] path from disk automatically).
 * - If [sync] runs while an overlay is active, the disk cache updates quietly underneath while
 *   the overlay remains visible.
 *
 * To check whether a file is backed by an active overlay without reading from disk, call
 * [VfsSnapshot.hasOverlay].
 *
 * ### Tracking Changes
 *
 * Every mutation method ([setOverlay], [removeOverlay], [sync]) returns `true` only when a file's
 * *visible content* actually changes. Each visible change advances a monotonic [VfsRevision],
 * which you can read from [VfsSnapshot.revision] to tell whether anything changed since your last
 * snapshot.
 *
 * To avoid re-validating stable libraries every time a user edits a source file, you can assign
 * directory subtrees to [Durability] tiers (from volatile [Durability.Low] to stable
 * [Durability.High]) via [DurabilityRule]. Each snapshot tracks the latest revision per tier via
 * [VfsSnapshot.lastChangedAt], letting caches skip work on high-durability inputs when only
 * low-durability files changed.
 *
 * ### Reading and Parsing
 *
 * [Vfs] only stores raw file content; pick the reading layer that fits your use case:
 * - **Raw bytes or UTF-8 text:** call [VfsSnapshot.read] to get [FileData] (useful for binary
 *   assets or `@embedFile`).
 * - **One-off Zig or ZON parsing:** call
 *   [parseZig][com.zigocracy.sdk.engine.parse.parseZig],
 *   [parseZon][com.zigocracy.sdk.engine.parse.parseZon], or
 *   [parseContent][com.zigocracy.sdk.engine.parse.parseContent] for stateless, single-pass tools
 *   such as a CLI.
 * - **Incremental analysis across edits:** share a
 *   [ParseCache][com.zigocracy.sdk.engine.parse.ParseCache] to reuse parse results across
 *   snapshots (such as in an LSP server or IDE).
 *
 * @see VfsSnapshot
 */
sealed interface Vfs {
	// region Identity

	/** Process-unique identifier of this [Vfs], shared by every [VfsSnapshot] it creates. */
	val vfsId: VfsId

	/** Returns the stable [FileId] for [path] within this VFS, allocating one on first sight. */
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

	/** Captures an immutable [VfsSnapshot] of the current VFS state. */
	fun createSnapshot(): VfsSnapshot

	// endregion
}

/**
 * An immutable view of a [Vfs], safe to share across concurrent analysis threads.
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
sealed interface VfsSnapshot {
	/** Process-unique identifier of the [Vfs] that created this snapshot. */
	val vfsId: VfsId

	/** Monotonic [VfsRevision] captured when this snapshot was created. */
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
	 * Returns `true` if [id] has an active overlay in this snapshot. Does not access [FileSystem].
	 *
	 * @see Vfs.setOverlay
	 * @see Vfs.removeOverlay
	 */
	fun hasOverlay(id: FileId): Boolean

	/**
	 * Reads the [VfsReadResult] for [id] in this snapshot.
	 *
	 * Returns the frozen overlay or cached disk entry when present. Otherwise loads an uncached
	 * system path via [FileSystem] and memoizes the result for this snapshot. Returns
	 * [VfsReadResult.NotFound] for an unknown [id] or a virtual path without an active overlay.
	 */
	fun read(id: FileId): VfsReadResult
}