package com.zigocracy.sdk.engine.vfs

import java.nio.file.Path

/**
 * Canonical, platform-independent absolute path within the VFS.
 *
 * Normalization is strictly lexical — no filesystem I/O or symlink resolution is performed.
 */
sealed interface VfsPath {
	val raw: String

	/**
	 * Returns the parent directory path, or `null` if this path is already a root
	 * (`/`, `c:/`, or a UNC share root `//host/share`).
	 */
	fun parent(): VfsPath?

	/**
	 * Resolves [relative] against this directory path within the same path space.
	 *
	 * Returns `null` if [relative] is empty, absolute, contains a NUL byte or drive prefix,
	 * or escapes above the root via `..`.
	 */
	fun resolve(relative: String): VfsPath?

	/**
	 * Returns `true` if this path equals [other] or is an ancestor directory of [other]
	 * on a segment boundary.
	 */
	fun isPrefixOf(other: VfsPath): Boolean {
		if (this::class != other::class) return false
		if (raw == other.raw) return true
		val prefix = if (raw.endsWith('/')) raw else "$raw/"
		return other.raw.startsWith(prefix)
	}

	/**
	 * An absolute path backed by the host filesystem (POSIX, Windows drive, or UNC share).
	 *
	 * Uses `/` separators, collapses `.` and `..`, lowercases Windows drive letters (`c:/...`)
	 * and UNC host/share names (`//host/share/...`), strips `\\?\` extended-length prefixes, and
	 * rejects drive-relative paths (`c:foo`).
	 */
	@JvmInline
	value class System internal constructor(override val raw: String) : VfsPath {
		override fun parent(): System? = VfsPathNormalizer.computeParent(raw)?.let(::System)

		override fun resolve(relative: String): System? =
			VfsPathNormalizer.resolveRelative(raw, relative, rejectDriveSegments = true)?.let(::System)

		override fun toString(): String = raw

		companion {
			/**
			 * Parses and lexically normalizes an absolute OS path, or returns `null` if invalid.
			 */
			fun parse(path: String): System? =
				VfsPathNormalizer.parseSystem(path)?.let(::System)

			/**
			 * Parses a `file://` URI (including VS Code's `file:///c%3A/...` and RFC 8089 UNC URIs)
			 * into a canonical [System] path, or returns `null` if malformed.
			 */
			fun fromUri(uri: String): System? =
				VfsPathNormalizer.parseFileUri(uri)?.let(::System)

			/**
			 * Converts a host [Path] to a canonical [System] path.
			 */
			fun of(path: Path): System {
				val absolute = path.toAbsolutePath().toString()
				return requireNotNull(parse(absolute)) { "Cannot convert path to VfsPath.System: $absolute" }
			}
		}
	}

	/**
	 * An absolute in-memory path (e.g., `/builtin.zig` or `/untitled/1.zig`) that is never
	 * resolved against [OsFileSystem].
	 */
	@JvmInline
	value class Virtual internal constructor(override val raw: String) : VfsPath {
		override fun parent(): Virtual? = VfsPathNormalizer.computeParent(raw)?.let(::Virtual)

		override fun resolve(relative: String): Virtual? =
			VfsPathNormalizer.resolveRelative(raw, relative, rejectDriveSegments = false)?.let(::Virtual)

		override fun toString(): String = raw

		companion {
			/**
			 * Parses and lexically normalizes an absolute virtual path starting with `/`,
			 * or returns `null` if invalid.
			 */
			fun parse(path: String): Virtual? =
				VfsPathNormalizer.parseVirtual(path)?.let(::Virtual)
		}
	}
}