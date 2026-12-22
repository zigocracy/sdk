package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.VfsPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull

class ParseCacheTest {
	@Test
	fun `editing one Low file does not invalidate cached parses of neighboring Low files`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val cache = DefaultParseCache()

		val mainPath = requireSystem("c:/proj/main.zig")
		val utilsPath = requireSystem("c:/proj/utils.zig")
		fs.putText(mainPath, "pub fn main() void {}")
		fs.putText(utilsPath, "pub const answer = 42;")

		val mainId = vfs.intern(mainPath)
		val utilsId = vfs.intern(utilsPath)

		val s1 = vfs.createSnapshot()
		val mainParsed1 = requireParsed(cache.parse(s1, mainId, ParseMode.Zig))
		val utilsParsed1 = requireParsed(cache.parse(s1, utilsId, ParseMode.Zig))

		// Edit main.zig (bumps Low revision)
		assertTrue(vfs.setOverlay(mainPath, "pub fn main() !void {}"))
		val s2 = vfs.createSnapshot()

		val mainParsed2 = requireParsed(cache.parse(s2, mainId, ParseMode.Zig))
		val utilsParsed2 = requireParsed(cache.parse(s2, utilsId, ParseMode.Zig))

		assertNotSame(mainParsed1, mainParsed2)
		assertSame(utilsParsed1, utilsParsed2)
	}

	@Test
	fun `repeated reads of an open Text overlay hit cache despite FileData value-class boxing`() {
		val vfs = DefaultVfs(InMemoryFileSystem())
		val cache = DefaultParseCache()
		val path = requireSystem("c:/proj/editor.zig")
		val id = vfs.intern(path)

		vfs.setOverlay(path, "const x = 1;")
		val p1 = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
		val p2 = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))

		assertSame(p1, p2)
	}

	@Test
	fun `bridges Bytes to Text on didOpen and Text to Bytes on didSave plus didClose without reparsing`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val cache = DefaultParseCache()
		val path = requireSystem("c:/proj/bridge.zig")
		val id = vfs.intern(path)

		fs.putText(path, "const k = 10;")
		val fromDisk = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))

		// didOpen with identical text switches FileData.Bytes -> FileData.Text
		vfs.setOverlay(path, "const k = 10;")
		val fromOverlay = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
		assertSame(fromDisk, fromOverlay)

		// Edit, save to disk, and didClose switches FileData.Text -> FileData.Bytes
		vfs.setOverlay(path, "const k = 20;")
		val editedOverlay = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
		assertNotSame(fromOverlay, editedOverlay)

		fs.putText(path, "const k = 20;")
		vfs.removeOverlay(path)
		val afterClose = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
		assertSame(editedOverlay, afterClose)
	}

	@Test
	fun `caches Zig and Zon modes independently and surfaces ZON validation diagnostics`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val cache = DefaultParseCache()
		val path = requireSystem("c:/proj/build.zig.zon")
		val id = vfs.intern(path)

		fs.putText(path, ".{ .x = -0 }")
		val snapshot = vfs.createSnapshot()

		val zonParsed = requireParsed(cache.parse(snapshot, id, ParseMode.Zon))
		assertTrue(zonParsed.stream.diagnostics.isNotEmpty())
		assertSame(zonParsed, requireParsed(cache.parse(snapshot, id, ParseMode.Zon)))

		val zigParsed = requireParsed(cache.parse(snapshot, id, ParseMode.Zig))
		assertNotSame(zonParsed, zigParsed)
	}

	@Test
	fun `evicts stale entries on file deletion and explicit evict`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val cache = DefaultParseCache()
		val path = requireSystem("c:/proj/temp.zig")
		val id = vfs.intern(path)

		fs.putText(path, "const a = 1;")
		val p1 = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))

		cache.evict(id)
		val p2 = requireParsed(cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
		assertNotSame(p1, p2)

		fs.remove(path)
		vfs.sync(path)
		assertEquals(ParseResult.NotFound, cache.parse(vfs.createSnapshot(), id, ParseMode.Zig))
	}

	@Test
	fun `enforces weight budget deterministically and protects hot entries under W-TinyLFU`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)

		val p1 = requireSystem("c:/proj/hot.zig")
		val p2 = requireSystem("c:/proj/cold.zig")
		val text = "pub fn main() void { const x = 1 + 2; }\n"
		fs.putText(p1, text)
		fs.putText(p2, text)

		val hotId = vfs.intern(p1)
		val coldId = vfs.intern(p2)
		val snapshot = vfs.createSnapshot()

		val singleWeight = DefaultParseCache.computeWeight(
			assertInstanceOf<ParseResult.Parsed>(ParsedFile.parse(snapshot, hotId, ParseMode.Zig)).file
		).toLong()

		// Budget fits one file, not two
		val cache = DefaultParseCache(maxWeight = singleWeight)
		val hot = requireParsed(cache.parse(snapshot, hotId, ParseMode.Zig))
		repeat(5) { assertSame(hot, requireParsed(cache.parse(snapshot, hotId, ParseMode.Zig))) }

		val cold = requireParsed(cache.parse(snapshot, coldId, ParseMode.Zig))
		cache.cleanUp()

		// Weight cap keeps at most one entry; W-TinyLFU retains the hot file and evicts the cold one
		assertEquals(1L, cache.estimatedSize())
		assertSame(hot, requireParsed(cache.parse(snapshot, hotId, ParseMode.Zig)))
		assertNotSame(cold, requireParsed(cache.parse(snapshot, coldId, ParseMode.Zig)))
	}

	@Test
	fun `ParseMode forPath classifies zon files and virtual languageId`() {
		assertEquals(ParseMode.Zon, ParseMode.forPath(requireSystem("c:/proj/build.zig.zon")))
		assertEquals(ParseMode.Zig, ParseMode.forPath(requireSystem("c:/proj/main.zig")))

		val virtual = VfsPath.Virtual.parse("/untitled/1")
		assertNotNull(virtual)
		assertEquals(ParseMode.Zon, ParseMode.forPath(virtual, languageId = "zon"))
		assertEquals(ParseMode.Zig, ParseMode.forPath(virtual, languageId = "zig"))
	}

	private fun requireSystem(raw: String): VfsPath.System {
		val path = VfsPath.System.parse(raw)
		assertNotNull(path)
		return path
	}

	private fun requireParsed(result: ParseResult): ParsedFile =
		assertInstanceOf<ParseResult.Parsed>(result).file
}