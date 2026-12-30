package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.VfsPath

/** Grammar mode used when parsing source text into a [ParsedContent]. */
enum class ParseMode {
	/** Standard Zig source file (`.zig`). */
	Zig,

	/** Zig Object Notation document (`.zon`). */
	Zon;

	companion {
		/**
		 * Selects a [ParseMode] for [path].
		 *
		 * Matches a lowercase `.zon` suffix case-sensitively for all paths. For [VfsPath.Virtual],
		 * falls back to a case-insensitive [languageId] check (`"zon"`).
		 */
		fun forPath(path: VfsPath, languageId: String? = null): ParseMode = when {
			path.raw.endsWith(".zon") -> Zon
			path is VfsPath.Virtual && languageId.equals("zon", ignoreCase = true) -> Zon
			else -> Zig
		}
	}
}