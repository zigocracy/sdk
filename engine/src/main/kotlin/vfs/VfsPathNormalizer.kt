package com.zigocracy.sdk.engine.vfs

import java.util.HexFormat

/**
 * Lexical normalizer backing [VfsPath.System] and [VfsPath.Virtual].
 *
 * Operates strictly on strings so Windows drive letters, UNC shares, `\\?\` extended-length
 * prefixes, and `file://` URIs normalize identically on Windows, Linux, and macOS.
 */
internal object VfsPathNormalizer {
	private data class RootSplit(val root: String, val rest: String)

	fun parseSystem(path: String): String? {
		if (path.isEmpty() || '\u0000' in path) return null

		val stripped = stripWindowsExtendedPrefix(path)
		val slashed = stripped.replace('\\', '/')
		val parsed = extractSystemRoot(slashed) ?: return null
		return normalizeSegments(parsed.root, parsed.rest, rejectDriveSegments = true)
	}

	fun parseVirtual(path: String): String? {
		if (path.isEmpty() || '\u0000' in path) return null
		val slashed = path.replace('\\', '/')
		if (!slashed.startsWith('/')) return null
		return normalizeSegments("/", slashed.substring(1), rejectDriveSegments = false)
	}

	// Examples of URI normalization:
	// - "file:///c%3A/proj/main.zig"     -> "c:/proj/main.zig"
	// - "file:///C:/proj/main.zig"       -> "c:/proj/main.zig"
	// - "file://SERVER/Share/main.zig"   -> "//server/share/main.zig"
	// - "file:///tmp/foo%231.zig"        -> "/tmp/foo#1.zig"
	fun parseFileUri(uri: String): String? {
		if (!uri.startsWith("file://", ignoreCase = true)) return null
		val afterScheme = uri.substring(7)
		if ('?' in afterScheme || '#' in afterScheme) return null

		val slashIdx = afterScheme.indexOf('/')
		if (slashIdx < 0) return null

		val rawAuthority = afterScheme.substring(0, slashIdx)
		val rawPath = afterScheme.substring(slashIdx)
		val decodedPath = percentDecodeUtf8(rawPath) ?: return null
		if ('\u0000' in decodedPath) return null

		val candidate = if (rawAuthority.isEmpty() || rawAuthority.equals("localhost", ignoreCase = true)) {
			if (decodedPath.startsWith("///")) return null
			if (decodedPath.length >= 3 && decodedPath[0] == '/' && isDrivePrefix(decodedPath, 1)) {
				decodedPath.substring(1)
			} else {
				decodedPath
			}
		} else {
			val decodedAuthority = percentDecodeUtf8(rawAuthority) ?: return null
			if ('/' in decodedAuthority || '\\' in decodedAuthority) return null
			"//$decodedAuthority$decodedPath"
		}

		return parseSystem(candidate)
	}

	fun computeParent(canonical: String): String? {
		val rootLen = rootLength(canonical)
		if (canonical.length <= rootLen) return null

		val lastSlash = canonical.lastIndexOf('/')
		return if (lastSlash <= rootLen) {
			canonical.substring(0, rootLen)
		} else {
			canonical.substring(0, lastSlash)
		}
	}

	fun resolveRelative(
		canonicalBase: String,
		relative: String,
		rejectDriveSegments: Boolean,
	): String? {
		if (relative.isEmpty() || '\u0000' in relative) return null
		val slashed = relative.replace('\\', '/')
		if (slashed.startsWith('/') || isDrivePrefix(slashed, 0)) return null

		val rootLen = rootLength(canonicalBase)
		val root = canonicalBase.substring(0, rootLen)
		val tail = if (canonicalBase.length > rootLen) {
			val start = if (canonicalBase[rootLen] == '/') rootLen + 1 else rootLen
			canonicalBase.substring(start)
		} else {
			""
		}

		val initialSegments = if (tail.isEmpty()) emptyList() else tail.split('/')
		return normalizeSegments(root, slashed, initialSegments, rejectDriveSegments)
	}

	private fun isAsciiLetter(c: Char): Boolean = (c in 'a'..'z') || (c in 'A'..'Z')

	private fun isDrivePrefix(s: String, offset: Int): Boolean =
		offset + 1 < s.length && isAsciiLetter(s[offset]) && s[offset + 1] == ':'

	private fun stripWindowsExtendedPrefix(path: String): String {
		if (!path.startsWith("""\\?\""")) return path
		val after = path.substring(4)
		if (after.startsWith("""UNC\""", ignoreCase = true)) {
			return """\\""" + after.substring(4)
		}
		return after
	}

	// Examples of root extraction (after backslash -> slash and \\?\ stripping):
	// - "//SERVER/Share/a.zig" -> RootSplit("//server/share", "a.zig")
	// - "C:/proj/main.zig"     -> RootSplit("c:/", "proj/main.zig")
	// - "///usr/lib/std.zig"   -> RootSplit("/", "usr/lib/std.zig")
	// - "c:relative.zig"       -> null (drive-relative rejected)
	private fun extractSystemRoot(slashed: String): RootSplit? {
		if (slashed.startsWith("//") && (slashed.length == 2 || slashed[2] != '/')) {
			val hostEnd = slashed.indexOf('/', startIndex = 2)
			if (hostEnd <= 2) return null
			val host = slashed.substring(2, hostEnd)
			if (host == "." || host == "..") return null

			val shareStart = hostEnd + 1
			if (shareStart >= slashed.length) return null
			val shareEnd = slashed.indexOf('/', startIndex = shareStart)
			val share = if (shareEnd < 0) slashed.substring(shareStart) else slashed.substring(shareStart, shareEnd)
			if (share.isEmpty() || share == "." || share == "..") return null

			val root = "//${host.lowercase()}/${share.lowercase()}"
			val rest = if (shareEnd < 0) "" else slashed.substring(shareEnd + 1)
			return RootSplit(root, rest)
		}

		if (isDrivePrefix(slashed, 0)) {
			if (slashed.length < 3 || slashed[2] != '/') return null
			val root = "${slashed[0].lowercaseChar()}:/"
			return RootSplit(root, slashed.substring(3))
		}

		if (slashed.startsWith('/')) {
			val firstNonSlash = slashed.indexOfFirst { it != '/' }
			val rest = if (firstNonSlash < 0) "" else slashed.substring(firstNonSlash)
			return RootSplit("/", rest)
		}

		return null
	}

	private fun rootLength(canonical: String): Int = when {
		canonical.startsWith("//") -> {
			val hostEnd = canonical.indexOf('/', startIndex = 2)
			val shareEnd = canonical.indexOf('/', startIndex = hostEnd + 1)
			if (shareEnd < 0) canonical.length else shareEnd
		}
		isDrivePrefix(canonical, 0) -> 3
		else -> 1
	}

	private fun normalizeSegments(
		root: String,
		rest: String,
		initialSegments: List<String> = emptyList(),
		rejectDriveSegments: Boolean = false,
	): String? {
		val stack = ArrayList<String>(initialSegments.size + 4)
		stack.addAll(initialSegments)

		var start = 0
		val len = rest.length
		while (start < len) {
			val slash = rest.indexOf('/', startIndex = start)
			val end = if (slash < 0) len else slash
			val segment = rest.substring(start, end)
			start = if (slash < 0) len else slash + 1

			when (segment) {
				"", "." -> continue
				".." -> {
					if (stack.isEmpty()) return null
					stack.removeLast()
				}
				else -> {
					if (rejectDriveSegments && isDrivePrefix(segment, 0)) return null
					stack.add(segment)
				}
			}
		}

		if (stack.isEmpty()) return root
		val joined = stack.joinToString("/")
		return if (root.endsWith('/')) "$root$joined" else "$root/$joined"
	}

	private fun percentDecodeUtf8(input: String): String? {
		if ('%' !in input) return input

		val out = ByteArray(input.length * 3)
		var outSize = 0
		var i = 0
		val len = input.length

		while (i < len) {
			val c = input[i]
			if (c == '%') {
				if (i + 2 >= len) return null
				val c1 = input[i + 1].code
				val c2 = input[i + 2].code
				if (!HexFormat.isHexDigit(c1) || !HexFormat.isHexDigit(c2)) return null
				out[outSize++] = ((HexFormat.fromHexDigit(c1) shl 4) or HexFormat.fromHexDigit(c2)).toByte()
				i += 3
			} else if (c.code < 0x80) {
				out[outSize++] = c.code.toByte()
				i++
			} else {
				val end = if (c.isHighSurrogate() && i + 1 < len && input[i + 1].isLowSurrogate()) i + 2 else i + 1
				val utf8 = try {
					input.substring(i, end).encodeToByteArray(throwOnInvalidSequence = true)
				} catch (_: CharacterCodingException) {
					return null
				}
				for (b in utf8) out[outSize++] = b
				i = end
			}
		}

		return try {
			out.decodeToString(0, outSize, throwOnInvalidSequence = true)
		} catch (_: CharacterCodingException) {
			null
		}
	}
}