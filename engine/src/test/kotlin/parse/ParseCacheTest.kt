package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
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
		val mainParsed1 = requireOk(cache.parseZig(s1, mainId))
		val utilsParsed1 = requireOk(cache.parseZig(s1, utilsId))

		// Edit main.zig (bumps Low revision)
		assertTrue(vfs.setOverlay(mainPath, "pub fn main() !void {}"))
		val s2 = vfs.createSnapshot()

		val mainParsed2 = requireOk(cache.parseZig(s2, mainId))
		val utilsParsed2 = requireOk(cache.parseZig(s2, utilsId))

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
		val p1 = requireOk(cache.parseZig(vfs.createSnapshot(), id))
		val p2 = requireOk(cache.parseZig(vfs.createSnapshot(), id))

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
		val fromDisk = requireOk(cache.parseZig(vfs.createSnapshot(), id))

		// didOpen with identical text switches FileData.Bytes -> FileData.Text
		vfs.setOverlay(path, "const k = 10;")
		val fromOverlay = requireOk(cache.parseZig(vfs.createSnapshot(), id))
		assertSame(fromDisk, fromOverlay)

		// Edit, save to disk, and didClose switches FileData.Text -> FileData.Bytes
		vfs.setOverlay(path, "const k = 20;")
		val editedOverlay = requireOk(cache.parseZig(vfs.createSnapshot(), id))
		assertNotSame(fromOverlay, editedOverlay)

		fs.putText(path, "const k = 20;")
		vfs.removeOverlay(path)
		val afterClose = requireOk(cache.parseZig(vfs.createSnapshot(), id))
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

		val zonParsed = requireOk(cache.parseZon(snapshot, id))
		assertEquals(listOf(DiagnosticCode.ZonError.NegativeZero), collectSyntaxDiagnostics(zonParsed).map { it.code })
		assertSame(zonParsed, requireOk(cache.parseZon(snapshot, id)))

		val zigParsed = requireOk(cache.parseZig(snapshot, id))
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
		val p1 = requireOk(cache.parseZig(vfs.createSnapshot(), id))

		cache.evict(id)
		val p2 = requireOk(cache.parseZig(vfs.createSnapshot(), id))
		assertNotSame(p1, p2)

		fs.remove(path)
		vfs.sync(path)
		assertEquals(ParseResult.NotFound, cache.parseZig(vfs.createSnapshot(), id))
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
			requireOk(parseZig(snapshot, hotId))
		).toLong()

		// Budget fits one file, not two
		val cache = DefaultParseCache(maxWeight = singleWeight)
		val hot = requireOk(cache.parseZig(snapshot, hotId))
		repeat(5) { assertSame(hot, requireOk(cache.parseZig(snapshot, hotId))) }

		val cold = requireOk(cache.parseZig(snapshot, coldId))
		cache.cleanUp()

		// Weight cap keeps at most one entry; W-TinyLFU retains the hot file and evicts the cold one
		assertEquals(1L, cache.estimatedSize())
		assertSame(hot, requireOk(cache.parseZig(snapshot, hotId)))
		assertNotSame(cold, requireOk(cache.parseZig(snapshot, coldId)))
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

	private fun <T : ParsedContent> requireOk(result: ParseResult<T>): T =
		assertInstanceOf<ParseResult.Ok<T>>(result).content
}