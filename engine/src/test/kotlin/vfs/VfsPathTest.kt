package com.zigocracy.sdk.engine.vfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertNotNull

class VfsPathTest {
	@TestFactory
	fun `System parse normalizes POSIX, Windows, UNC, and extended-length paths`() = listOf(
		"/home/user/main.zig" to "/home/user/main.zig",
		"/home/user/dir/" to "/home/user/dir",
		"/" to "/",
		"///a//b/./c/../d.zig" to "/a/b/d.zig",
		"""C:\Projects\foo\main.zig""" to "c:/Projects/foo/main.zig",
		"""D:\""" to "d:/",
		"""C:\Projects\foo\""" to "c:/Projects/foo",
		"""c:/Projects/./a/../main.zig""" to "c:/Projects/main.zig",
		"""\\?\C:\Projects\long\main.zig""" to "c:/Projects/long/main.zig",
		"""\\?\UNC\MyServer\Share\src\main.zig""" to "//myserver/share/src/main.zig",
		"""\\SERVER\Share\a\..\b.zig""" to "//server/share/b.zig",
		"//SERVER/Share/" to "//server/share",
	).map { (input, expected) ->
		dynamicTest("parse('$input') -> '$expected'") {
			val parsed = VfsPath.System.parse(input)
			assertNotNull(parsed)
			assertEquals(expected, parsed.raw)
		}
	}

	@TestFactory
	fun `System parse rejects relative, drive-relative, invalid UNC, NUL, and root-escaping paths`() = listOf(
		"empty" to "",
		"relative" to "foo/bar.zig",
		"drive-relative" to "c:foo.zig",
		"drive-relative dot-dot" to "C:../bar.zig",
		"bare drive" to "c:",
		"NUL byte" to "/tmp/a\u0000b.zig",
		"POSIX root escape" to "/a/../../b.zig",
		"Windows root escape" to "c:/a/../../b.zig",
		"UNC missing share" to "//server",
		"UNC empty share" to "//server/",
		"UNC root escape" to "//server/share/../other",
	).map { (name, input) ->
		dynamicTest("reject $name ('$input')") {
			assertNull(VfsPath.System.parse(input))
		}
	}

	@TestFactory
	fun `System fromUri handles editor URI variations and special characters`() = listOf(
		"VS Code Windows lowercase %3A" to ("file:///c%3A/proj/src/main.zig" to "c:/proj/src/main.zig"),
		"IntelliJ Windows uppercase" to ("file:///C:/proj/src/main.zig" to "c:/proj/src/main.zig"),
		"localhost authority" to ("file://localhost/tmp/main.zig" to "/tmp/main.zig"),
		"RFC 8089 UNC 2-slash" to ("file://SERVER/share/main.zig" to "//server/share/main.zig"),
		"RFC 8089 UNC 4-slash" to ("file:////SERVER/share/main.zig" to "//server/share/main.zig"),
		"encoded space" to ("file:///tmp/my%20dir/a.zig" to "/tmp/my dir/a.zig"),
		"encoded hash (not fragment)" to ("file:///tmp/foo%231.zig" to "/tmp/foo#1.zig"),
		"encoded percent" to ("file:///tmp/100%25.zig" to "/tmp/100%.zig"),
		"literal plus preserved" to ("file:///tmp/a+b.zig" to "/tmp/a+b.zig"),
		"UTF-8 Cyrillic percent-encoded" to ("file:///tmp/%D0%BF%D1%80%D0%B8%D0%B2%D0%B5%D1%82.zig" to "/tmp/привет.zig"),
		"brackets" to ("file:///tmp/%5Btest%5D.zig" to "/tmp/[test].zig"),
	).map { (name, pair) ->
		val (uri, expected) = pair
		dynamicTest(name) {
			val parsed = VfsPath.System.fromUri(uri)
			assertNotNull(parsed)
			assertEquals(expected, parsed.raw)
		}
	}

	@TestFactory
	fun `System fromUri rejects malformed URIs`() = listOf(
		"http scheme" to "http://example.com/a.zig",
		"truncated percent" to "file:///tmp/a%2",
		"invalid hex percent" to "file:///tmp/a%ZZ.zig",
		"encoded NUL" to "file:///tmp/a%00b.zig",
		"invalid UTF-8 percent" to "file:///tmp/%FF.zig",
		"drive-relative URI" to "file:///c%3Afoo.zig",
		"raw fragment" to "file:///tmp/main.zig#L10",
		"raw query" to "file:///tmp/main.zig?v=1",
		"encoded slash in authority" to "file://host%2Fshare/a.zig",
		"5-slash UNC ambiguity" to "file://///SERVER/share/a.zig",
	).map { (name, uri) ->
		dynamicTest("reject $name") {
			assertNull(VfsPath.System.fromUri(uri))
		}
	}

	@Test
	fun `parent stops at POSIX, Windows drive, and UNC share roots`() {
		val posixRoot = requireSystem("/")
		assertNull(posixRoot.parent())
		assertEquals(posixRoot, requireSystem("/a.zig").parent())

		val driveRoot = requireSystem("c:/")
		assertNull(driveRoot.parent())
		assertEquals(driveRoot, requireSystem("c:/a.zig").parent())

		val uncRoot = requireSystem("//server/share")
		assertNull(uncRoot.parent())
		assertEquals(uncRoot, requireSystem("//server/share/a.zig").parent())
	}

	@Test
	fun `resolve stays in path space and rejects escapes or invalid relative paths`() {
		val dir = requireSystem("c:/proj/src")
		val resolved = dir.resolve("../lib/util.zig")
		assertNotNull(resolved)
		assertEquals("c:/proj/lib/util.zig", resolved.raw)

		assertNull(dir.resolve("../../../outside.zig"))
		assertNull(dir.resolve(""))
		assertNull(dir.resolve("/abs.zig"))
		assertNull(dir.resolve("d:/other.zig"))
		assertNull(dir.resolve("c:rel.zig"))
		assertNull(dir.resolve("./d:/foo.zig"))
		assertNull(dir.resolve("sub/c:bar.zig"))
		assertNull(dir.resolve("a\u0000b.zig"))

		val virtualDir = VfsPath.Virtual.parse("/virtual/src")
		assertNotNull(virtualDir)
		val resolvedVirtual = virtualDir.resolve("../builtin.zig")
		assertNotNull(resolvedVirtual)
		assertEquals(VfsPath.Virtual.parse("/virtual/builtin.zig"), resolvedVirtual)
		assertNull(virtualDir.resolve("../../../escape.zig"))
	}

	@Test
	fun `isPrefixOf respects segment boundaries and path spaces`() {
		val stdDir = requireSystem("c:/zig/std")
		val stdFile = requireSystem("c:/zig/std/math.zig")
		val stdlibFile = requireSystem("c:/zig/stdlib/math.zig")
		val root = requireSystem("c:/")
		val virtualStd = VfsPath.Virtual.parse("/zig/std/math.zig")
		assertNotNull(virtualStd)

		assertTrue(stdDir.isPrefixOf(stdDir))
		assertTrue(stdDir.isPrefixOf(stdFile))
		assertFalse(stdDir.isPrefixOf(stdlibFile))
		assertTrue(root.isPrefixOf(stdFile))
		assertFalse(stdDir.isPrefixOf(virtualStd))
	}

	@Test
	fun `Virtual parse normalizes valid paths and rejects invalid ones`() {
		val normalized = VfsPath.Virtual.parse("/virtual/a/../builtin.zig")
		assertNotNull(normalized)
		assertEquals("/virtual/builtin.zig", normalized.raw)

		assertNull(VfsPath.Virtual.parse(""))
		assertNull(VfsPath.Virtual.parse("rel.zig"))
		assertNull(VfsPath.Virtual.parse("/a/../../b.zig"))
		assertNull(VfsPath.Virtual.parse("/a\u0000b.zig"))
	}

	private fun requireSystem(raw: String): VfsPath.System {
		val path = VfsPath.System.parse(raw)
		assertNotNull(path)
		return path
	}
}