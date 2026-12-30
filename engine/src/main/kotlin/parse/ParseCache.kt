package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.VfsSnapshot

/**
 * Thread-safe cache of [ParsedContent] results reused across consecutive [VfsSnapshot] revisions.
 *
 * Re-parsing every file on each keystroke wastes CPU and memory. As long as a file's content stays
 * unchanged, [parseZig], [parseZon], and [parse] return the cached instance without decoding or
 * re-parsing.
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
 * If a file becomes missing, unreadable, too large, or invalid UTF-8, its old entry is evicted
 * automatically. For single-pass tools that inspect each file once, call [parseZig], [parseZon],
 * or [parseContent] instead.
 *
 * @see DefaultParseCache
 * @see parseContent
 */
interface ParseCache {
	/**
	 * Returns a cached [ParsedZig] when [fileId] has unchanged content in [snapshot], or parses it
	 * as Zig source code and stores the result.
	 */
	fun parseZig(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZig>

	/**
	 * Returns a cached [ParsedZon] when [fileId] has unchanged content in [snapshot], or parses it
	 * as a ZON document and stores the result.
	 */
	fun parseZon(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZon>

	/**
	 * Returns a cached [ParsedContent] when [fileId] has unchanged content in [snapshot], or
	 * parses it in [mode] and stores the result.
	 */
	fun parse(snapshot: VfsSnapshot, fileId: FileId, mode: ParseMode): ParseResult<ParsedContent> = when (mode) {
		ParseMode.Zig -> parseZig(snapshot, fileId)
		ParseMode.Zon -> parseZon(snapshot, fileId)
	}

	/** Evicts all cached parses for [fileId] across every [ParseMode]. */
	fun evict(fileId: FileId)

	/**
	 * Evicts every cached parse in a thread-safe manner while leaving the backing
	 * [Vfs][com.zigocracy.sdk.engine.vfs.Vfs] untouched.
	 */
	fun clear()
}