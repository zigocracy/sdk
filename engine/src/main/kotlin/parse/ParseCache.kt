package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.VfsId
import com.zigocracy.sdk.engine.vfs.VfsSnapshot

/**
 * Thread-safe cache of [ParsedContent] results reused across [VfsSnapshot] revisions.
 *
 * Repeated calls for unchanged file content return the same cached instance without decoding or
 * re-parsing. Call [evictOverlay] when an editor closes a file, or [evictOverlays] when an entire
 * [Vfs][com.zigocracy.sdk.engine.vfs.Vfs] is disposed.
 *
 * ```kotlin
 * val cache = DefaultParseCache()
 * val s1 = vfs.createSnapshot()
 * val utils1 = cache.parseZig(s1, utilsId)
 *
 * // Editing main.zig creates a new snapshot, while utils.zig stays cached.
 * vfs.setOverlay(mainPath, "pub fn main() !void {}")
 * val s2 = vfs.createSnapshot()
 * val utils2 = cache.parseZig(s2, utilsId)
 * ```
 *
 * For single-pass tools that inspect each file once, call [parseZig], [parseZon], or
 * [parseContent] instead.
 *
 * @see DefaultParseCache
 */
interface ParseCache {
	/** Parses [fileId] in [snapshot] as Zig source code, reusing a cached result when unchanged. */
	fun parseZig(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZig>

	/** Parses [fileId] in [snapshot] as a ZON document, reusing a cached result when unchanged. */
	fun parseZon(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZon>

	/** Parses [fileId] in [snapshot] using [mode], reusing a cached result when unchanged. */
	fun parse(snapshot: VfsSnapshot, fileId: FileId, mode: ParseMode): ParseResult<ParsedContent> = when (mode) {
		ParseMode.Zig -> parseZig(snapshot, fileId)
		ParseMode.Zon -> parseZon(snapshot, fileId)
	}

	/** Evicts cached overlay entries for `(vfsId, fileId)` across all grammar modes. */
	fun evictOverlay(vfsId: VfsId, fileId: FileId)

	/** Evicts all cached overlay entries belonging to [vfsId]. */
	fun evictOverlays(vfsId: VfsId)

	/** Evicts all cached entries. */
	fun clear()
}