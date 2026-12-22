package com.zigocracy.sdk.engine.vfs

import java.nio.file.Path

/**
 * A canonical, platform-independent absolute path within the VFS.
 *
 * Paths belong to one of two isolated path spaces: [System] for files backed by [FileSystem], and
 * [Virtual] for in-memory paths that never touch disk. Normalization operates purely on strings,
 * so identical inputs produce the same path across Windows, Linux, and macOS.
 */
sealed interface VfsPath {
	val raw: String

	/**
	 * Returns the parent directory path, or `null` if this path is already a root
	 * (`/`, `c:/`, or a UNC share root `//host/share`).
	 */
	fun parent(): VfsPath?

	/**
	 * Resolves [relative] against this path, treating this path as a directory.
	 *
	 * For example, `c:/proj/src` resolved with `"../lib/util.zig"` yields `c:/proj/lib/util.zig`.
	 * If this path points to a file, call [parent] first.
	 *
	 * @return the normalized path in the same path space, or `null` if [relative] is empty,
	 *   absolute, contains a NUL byte or drive prefix, or escapes above the root.
	 */
	fun resolve(relative: String): VfsPath?

	/**
	 * Returns `true` if this path equals [other] or is an ancestor directory of [other].
	 *
	 * Matching respects segment boundaries: `c:/proj` is a prefix of `c:/proj/a.zig`, but not of
	 * `c:/project/a.zig`. Paths from different path spaces ([System] vs [Virtual]) never match.
	 */
	fun isPrefixOf(other: VfsPath): Boolean {
		if (this::class != other::class) return false
		if (raw == other.raw) return true
		val prefix = if (raw.endsWith('/')) raw else "$raw/"
		return other.raw.startsWith(prefix)
	}

	/**
	 * A canonical absolute path in the system path space (POSIX, Windows drive, or UNC share).
	 *
	 * Normalization uses `/` separators, collapses `.` and `..`, lowercases Windows drive letters
	 * (`c:/...`) and UNC host/share names (`//host/share/...`), strips `\\?\` extended-length
	 * prefixes, and rejects drive-relative paths (`c:foo`).
	 */
	@JvmInline
	value class System internal constructor(override val raw: String) : VfsPath {
		override fun parent(): System? = VfsPathNormalizer.computeParent(raw)?.let(::System)

		override fun resolve(relative: String): System? =
			VfsPathNormalizer.resolveRelative(raw, relative, rejectDriveSegments = true)?.let(::System)

		override fun toString(): String = raw

		companion {
			/** Parses and normalizes an absolute OS path, or returns `null` if invalid. */
			fun parse(path: String): System? =
				VfsPathNormalizer.parseSystem(path)?.let(::System)

			/**
			 * Parses a `file://` URI into a canonical [System] path, or returns `null` if
			 * malformed.
			 *
			 * Supports editor variants such as `file:///c%3A/...` and RFC 8089 UNC URIs. Rejects
			 * URIs containing unencoded `?` query strings or `#` fragments.
			 */
			fun fromUri(uri: String): System? =
				VfsPathNormalizer.parseFileUri(uri)?.let(::System)

			/**
			 * Converts a host [Path] to a canonical [System] path.
			 *
			 * @throws IllegalArgumentException if the absolute path cannot be normalized.
			 */
			fun of(path: Path): System {
				val absolute = path.toAbsolutePath().toString()
				return requireNotNull(parse(absolute)) { "Cannot convert path to VfsPath.System: $absolute" }
			}
		}
	}

	/**
	 * A canonical absolute path in the virtual path space (such as `/builtin.zig` or
	 * `/__untitled/1.zig`).
	 *
	 * Virtual paths live purely in memory and are never read from [FileSystem].
	 */
	@JvmInline
	value class Virtual internal constructor(override val raw: String) : VfsPath {
		override fun parent(): Virtual? = VfsPathNormalizer.computeParent(raw)?.let(::Virtual)

		override fun resolve(relative: String): Virtual? =
			VfsPathNormalizer.resolveRelative(raw, relative, rejectDriveSegments = false)?.let(::Virtual)

		override fun toString(): String = raw

		companion {
			/** Parses and normalizes an absolute virtual path starting with `/`, or returns `null`. */
			fun parse(path: String): Virtual? =
				VfsPathNormalizer.parseVirtual(path)?.let(::Virtual)
		}
	}
}