package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.VfsPath

/**
 * Grammar mode used when parsing a workspace file into a [ParsedFile].
 */
enum class ParseMode {
	/** Standard Zig source file (`.zig`). */
	Zig,

	/** Zig Object Notation document (`.zon`), including AST validation diagnostics. */
	Zon;

	companion {
		/**
		 * Selects a [ParseMode] for a workspace or editor path.
		 *
		 * Matches a lowercase `.zon` suffix case-sensitively for all paths, and falls back to a
		 * case-insensitive [languageId] check (`"zon"`) only for [VfsPath.Virtual].
		 */
		fun forPath(path: VfsPath, languageId: String? = null): ParseMode = when {
			path.raw.endsWith(".zon") -> Zon
			path is VfsPath.Virtual && languageId.equals("zon", ignoreCase = true) -> Zon
			else -> Zig
		}
	}
}