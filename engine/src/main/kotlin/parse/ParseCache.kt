package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.VfsSnapshot

/**
 * A thread-safe cache of [ParsedFile] results keyed by `(FileId, ParseMode)`.
 *
 * Re-parsing every file in a workspace on each keystroke wastes CPU and memory. [ParseCache]
 * keeps parsed syntax trees warm across consecutive [VfsSnapshot] revisions. As long as a file's
 * content stays the same, [parse] returns the cached [ParsedFile] without decoding or re-parsing.
 * Opening a file in an overlay with the same text as on disk (or saving and closing it) also
 * reuses the cached parse without re-running the parser.
 *
 * ```kotlin
 * val cache = DefaultParseCache()
 * val s1 = vfs.createSnapshot()
 * val utils1 = cache.parse(s1, utilsId, ParseMode.Zig)
 *
 * // Editing main.zig creates a new snapshot, while utils.zig stays cached.
 * vfs.setOverlay(mainPath, "pub fn main() !void {}")
 * val s2 = vfs.createSnapshot()
 * val utils2 = cache.parse(s2, utilsId, ParseMode.Zig)
 * ```
 *
 * If a file becomes missing, unreadable, too large, or invalid UTF-8, [parse] automatically
 * evicts its old entry. For single-pass tools that inspect each file once, call stateless
 * [ParsedFile.parse] instead.
 *
 * @see DefaultParseCache
 * @see ParsedFile.parse
 */
interface ParseCache {
	/**
	 * Returns a cached [ParsedFile] when [fileId] has unchanged content in [snapshot], or parses
	 * it in [mode] and stores the result.
	 */
	fun parse(snapshot: VfsSnapshot, fileId: FileId, mode: ParseMode): ParseResult

	/** Evicts all cached parses for [fileId] across every [ParseMode]. */
	fun evict(fileId: FileId)

	/**
	 * Evicts every cached parse in a thread-safe manner while leaving the backing
	 * [Vfs][com.zigocracy.sdk.engine.vfs.Vfs] untouched.
	 */
	fun clear()
}