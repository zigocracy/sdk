package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.FileData
import com.zigocracy.sdk.engine.vfs.FileSystem
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.IoErrorKind
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class ParseCacheTest {

	@Nested
	inner class DiskCaching {
		@Test
		fun `deduplicates identical disk files across separate Vfs instances`() {
			val fs1 = InMemoryFileSystem()
			val fs2 = InMemoryFileSystem()
			val vfs1 = DefaultVfs(fs1)
			val vfs2 = DefaultVfs(fs2)
			val cache = DefaultParseCache()

			val hostPath = requireSystem("c:/repo/main/src/utils.zig")
			val containerPath = requireSystem("/workspace/src/utils.zig")
			val sharedSource = "pub fn add(a: i32, b: i32) i32 { return a + b; }\n"
			fs1.putText(hostPath, sharedSource)
			fs2.putText(containerPath, sharedSource)

			val parsed1 = requireOk(cache.parseZig(vfs1.createSnapshot(), vfs1.intern(hostPath)))
			val parsed2 = requireOk(cache.parseZig(vfs2.createSnapshot(), vfs2.intern(containerPath)))

			assertSame(parsed1, parsed2)
		}

		@Test
		fun `distinguishes LF, CRLF, and leading UTF-8 BOM`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()

			val lfPath = requireSystem("c:/proj/lf.zig")
			val crlfPath = requireSystem("c:/proj/crlf.zig")
			val bomPath = requireSystem("c:/proj/bom.zig")
			val lfText = "const a = 1;\nconst b = 2;"
			val crlfText = "const a = 1;\r\nconst b = 2;"
			val bomText = "\uFEFFconst a = 1;\nconst b = 2;"
			fs.putText(lfPath, lfText)
			fs.putText(crlfPath, crlfText)
			fs.putText(bomPath, bomText)

			val snap = vfs.createSnapshot()
			val lfParsed = requireOk(cache.parseZig(snap, vfs.intern(lfPath)))
			val crlfParsed = requireOk(cache.parseZig(snap, vfs.intern(crlfPath)))
			val bomParsed = requireOk(cache.parseZig(snap, vfs.intern(bomPath)))

			assertNotSame(lfParsed, crlfParsed)
			assertNotSame(lfParsed, bomParsed)
			assertNotSame(crlfParsed, bomParsed)
			assertEquals(lfText, lfParsed.text)
			assertEquals(crlfText, crlfParsed.text)
			assertEquals(bomText, bomParsed.text)
		}

		@Test
		fun `caches Zig and Zon modes independently via typed methods and default parse dispatch`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()
			val path = requireSystem("c:/proj/build.zig.zon")
			val id = vfs.intern(path)

			fs.putText(path, ".{ .x = -0 }")
			val snapshot = vfs.createSnapshot()

			val zonParsed = requireOk(cache.parseZon(snapshot, id))
			assertEquals(listOf(DiagnosticCode.ZonError.NegativeZero), collectSyntaxDiagnostics(zonParsed).map { it.code })
			assertSame(zonParsed, requireOk(cache.parse(snapshot, id, ParseMode.Zon)))

			val zigParsed = requireOk(cache.parseZig(snapshot, id))
			assertNotSame(zonParsed, zigParsed)
			assertSame(zigParsed, requireOk(cache.parse(snapshot, id, ParseMode.Zig)))
		}

		@Test
		fun `handles custom FileSystem returning FileData Text including invalid UTF-16 surrogates`() {
			val validPath = requireSystem("c:/custom/valid.zig")
			val surrogatePath = requireSystem("c:/custom/surrogate.zig")
			val unpaired = "const s = \"\uD800\";"
			val customFs = object : FileSystem {
				override fun read(path: VfsPath.System): VfsReadResult = when (path) {
					validPath -> VfsReadResult.Found(FileData.Text("const ok = 1;"))
					surrogatePath -> VfsReadResult.Found(FileData.Text(unpaired))
					else -> VfsReadResult.NotFound
				}
			}

			val vfs = DefaultVfs(customFs)
			val cache = DefaultParseCache()
			val snap = vfs.createSnapshot()

			val p1 = requireOk(cache.parseZig(snap, vfs.intern(validPath)))
			val p2 = requireOk(cache.parseZig(snap, vfs.intern(validPath)))
			assertSame(p1, p2)

			val pSurrogate = requireOk(cache.parseZig(snap, vfs.intern(surrogatePath)))
			assertEquals(unpaired, pSurrogate.text)
		}
	}

	@Nested
	inner class OverlayBehavior {
		@Test
		fun `isolates overlays by VfsId when two Vfs instances assign the same FileId`() {
			val vfs1 = DefaultVfs(InMemoryFileSystem())
			val vfs2 = DefaultVfs(InMemoryFileSystem())
			val cache = DefaultParseCache()

			val path = requireSystem("c:/proj/main.zig")
			val id1 = vfs1.intern(path)
			val id2 = vfs2.intern(path)
			assertEquals(id1, id2)

			vfs1.setOverlay(path, "pub const v = 1;")
			vfs2.setOverlay(path, "pub const v = 2;")

			val parsed1 = requireOk(cache.parseZig(vfs1.createSnapshot(), id1))
			val parsed2 = requireOk(cache.parseZig(vfs2.createSnapshot(), id2))

			assertNotSame(parsed1, parsed2)
			assertEquals("pub const v = 1;", parsed1.text)
			assertEquals("pub const v = 2;", parsed2.text)

			assertSame(parsed1, requireOk(cache.parseZig(vfs1.createSnapshot(), id1)))
			assertSame(parsed2, requireOk(cache.parseZig(vfs2.createSnapshot(), id2)))
		}

		@Test
		fun `unmodified open overlays reuse cached disk parses without displacing edited overlays`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)

			val dirtyPath = requireSystem("c:/proj/dirty.zig")
			val dirtyId = vfs.intern(dirtyPath)
			val dirtyText = generateLargeZig("dirty", count = 20)

			// Budget fits one 20-function file (~53 KB estimated), not five additional files.
			val cache = DefaultParseCache(maxOverlayBytes = 80_000L, maxDiskBytes = 10_000_000L)
			vfs.setOverlay(dirtyPath, dirtyText)
			val dirtyParsed = requireOk(cache.parseZig(vfs.createSnapshot(), dirtyId))

			// Populate disk cache for five read-only files, then open all five without edits.
			for (i in 1..5) {
				val stdPath = requireSystem("c:/std/mod_$i.zig")
				val stdText = generateLargeZig("std_$i", count = 20)
				fs.putText(stdPath, stdText)
				val stdId = vfs.intern(stdPath)
				val fromDisk = requireOk(cache.parseZig(vfs.createSnapshot(), stdId))

				vfs.setOverlay(stdPath, stdText)
				val fromOpenTab = requireOk(cache.parseZig(vfs.createSnapshot(), stdId))
				assertSame(fromDisk, fromOpenTab)
			}

			// Opening five unmodified files must not evict the actively edited overlay.
			assertSame(dirtyParsed, requireOk(cache.parseZig(vfs.createSnapshot(), dirtyId)))
		}

		@Test
		fun `unmodified open overlay stays isolated from external disk sync`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()
			val path = requireSystem("c:/proj/open_readonly.zig")
			val id = vfs.intern(path)

			fs.putText(path, "pub const version = 1;")
			val opened = requireOk(cache.parseZig(vfs.createSnapshot(), id))

			vfs.setOverlay(path, "pub const version = 1;")
			fs.putText(path, "pub const version = 2;")
			vfs.sync(path)

			val whileOpen = requireOk(cache.parseZig(vfs.createSnapshot(), id))
			assertSame(opened, whileOpen)
			assertEquals("pub const version = 1;", whileOpen.text)

			vfs.removeOverlay(path)
			val afterClose = requireOk(cache.parseZig(vfs.createSnapshot(), id))
			assertNotSame(opened, afterClose)
			assertEquals("pub const version = 2;", afterClose.text)
		}

		@Test
		fun `repeated overlay edits do not displace cached disk files`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)

			val stdPath = requireSystem("c:/std/core.zig")
			val stdText = generateLargeZig("core", count = 20)
			fs.putText(stdPath, stdText)
			val stdId = vfs.intern(stdPath)

			val editPath = requireSystem("c:/proj/main.zig")
			val editId = vfs.intern(editPath)

			// Disk budget fits std/core.zig (~53 KB estimated), not twenty extra edited files.
			val cache = DefaultParseCache(maxOverlayBytes = 1_000_000L, maxDiskBytes = 80_000L)
			val stdParsed = requireOk(cache.parseZig(vfs.createSnapshot(), stdId))

			for (step in 1..20) {
				vfs.setOverlay(editPath, generateLargeZig("edit_$step", count = 20))
				requireOk(cache.parseZig(vfs.createSnapshot(), editId))
			}

			assertSame(stdParsed, requireOk(cache.parseZig(vfs.createSnapshot(), stdId)))
		}
	}

	@Nested
	inner class EvictionAndBudgets {
		@Test
		fun `evictOverlay removes all modes for target file only without touching other Vfs or disk`() {
			val fs = InMemoryFileSystem()
			val vfs1 = DefaultVfs(fs)
			val vfs2 = DefaultVfs(InMemoryFileSystem())
			val cache = DefaultParseCache()

			val diskPath = requireSystem("c:/proj/disk.zig")
			fs.putText(diskPath, "const d = 1;")
			val diskId = vfs1.intern(diskPath)
			val diskParsed = requireOk(cache.parseZig(vfs1.createSnapshot(), diskId))

			val pathA = requireSystem("c:/proj/a.zon")
			val pathB = requireSystem("c:/proj/b.zig")
			val idA1 = vfs1.intern(pathA)
			val idB1 = vfs1.intern(pathB)
			val idA2 = vfs2.intern(pathA)

			vfs1.setOverlay(pathA, ".{ .a = 1 }")
			vfs1.setOverlay(pathB, "const b = 1;")
			vfs2.setOverlay(pathA, ".{ .a = 2 }")

			val a1Zig = requireOk(cache.parseZig(vfs1.createSnapshot(), idA1))
			val a1Zon = requireOk(cache.parseZon(vfs1.createSnapshot(), idA1))
			val b1 = requireOk(cache.parseZig(vfs1.createSnapshot(), idB1))
			val a2Zon = requireOk(cache.parseZon(vfs2.createSnapshot(), idA2))

			cache.evictOverlay(vfs1.vfsId, idA1)

			assertNotSame(a1Zig, requireOk(cache.parseZig(vfs1.createSnapshot(), idA1)))
			assertNotSame(a1Zon, requireOk(cache.parseZon(vfs1.createSnapshot(), idA1)))
			assertSame(b1, requireOk(cache.parseZig(vfs1.createSnapshot(), idB1)))
			assertSame(a2Zon, requireOk(cache.parseZon(vfs2.createSnapshot(), idA2)))
			assertSame(diskParsed, requireOk(cache.parseZig(vfs1.createSnapshot(), diskId)))
		}

		@Test
		fun `evictOverlays clears every overlay of target Vfs without touching another Vfs or disk`() {
			val fs = InMemoryFileSystem()
			val vfs1 = DefaultVfs(fs)
			val vfs2 = DefaultVfs(InMemoryFileSystem())
			val cache = DefaultParseCache()

			val diskPath = requireSystem("c:/proj/disk.zig")
			fs.putText(diskPath, "const d = 1;")
			val diskId = vfs1.intern(diskPath)
			val diskParsed = requireOk(cache.parseZig(vfs1.createSnapshot(), diskId))

			val pathA = requireSystem("c:/proj/a.zig")
			val pathB = requireSystem("c:/proj/b.zig")
			val idA1 = vfs1.intern(pathA)
			val idB1 = vfs1.intern(pathB)
			val idA2 = vfs2.intern(pathA)

			vfs1.setOverlay(pathA, "const a = 1;")
			vfs1.setOverlay(pathB, "const b = 1;")
			vfs2.setOverlay(pathA, "const a = 2;")

			val a1 = requireOk(cache.parseZig(vfs1.createSnapshot(), idA1))
			val b1 = requireOk(cache.parseZig(vfs1.createSnapshot(), idB1))
			val a2 = requireOk(cache.parseZig(vfs2.createSnapshot(), idA2))

			cache.evictOverlays(vfs1.vfsId)

			assertNotSame(a1, requireOk(cache.parseZig(vfs1.createSnapshot(), idA1)))
			assertNotSame(b1, requireOk(cache.parseZig(vfs1.createSnapshot(), idB1)))
			assertSame(a2, requireOk(cache.parseZig(vfs2.createSnapshot(), idA2)))
			assertSame(diskParsed, requireOk(cache.parseZig(vfs1.createSnapshot(), diskId)))
		}

		@Test
		fun `clear evicts both overlay and disk caches while leaving Vfs readable`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()

			val diskPath = requireSystem("c:/proj/disk.zig")
			val overlayPath = requireSystem("c:/proj/overlay.zig")
			fs.putText(diskPath, "const d = 1;")
			vfs.setOverlay(overlayPath, "const o = 2;")

			val diskId = vfs.intern(diskPath)
			val overlayId = vfs.intern(overlayPath)
			val snap = vfs.createSnapshot()

			val disk1 = requireOk(cache.parseZig(snap, diskId))
			val overlay1 = requireOk(cache.parseZig(snap, overlayId))

			cache.clear()

			assertNotSame(disk1, requireOk(cache.parseZig(snap, diskId)))
			assertNotSame(overlay1, requireOk(cache.parseZig(snap, overlayId)))
		}

		@Test
		fun `rejects non-positive memory budgets`() {
			assertThrows<IllegalArgumentException> { DefaultParseCache(maxOverlayBytes = 0L) }
			assertThrows<IllegalArgumentException> { DefaultParseCache(maxOverlayBytes = -1L) }
			assertThrows<IllegalArgumentException> { DefaultParseCache(maxDiskBytes = 0L) }
			assertThrows<IllegalArgumentException> { DefaultParseCache(maxDiskBytes = -1L) }
		}

		@Test
		fun `evicts cold disk entries while retaining frequently accessed hot files under budget`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)

			val hotPath = requireSystem("c:/proj/hot.zig")
			val coldPath = requireSystem("c:/proj/cold.zig")
			fs.putText(hotPath, generateLargeZig("hot", count = 20))
			fs.putText(coldPath, generateLargeZig("cold", count = 20))

			val hotId = vfs.intern(hotPath)
			val coldId = vfs.intern(coldPath)
			val snapshot = vfs.createSnapshot()

			// Budget fits one 20-function file (~53 KB estimated), not two (~106 KB).
			val cache = DefaultParseCache(maxOverlayBytes = 80_000L, maxDiskBytes = 80_000L)
			val hot = requireOk(cache.parseZig(snapshot, hotId))
			repeat(10) { assertSame(hot, requireOk(cache.parseZig(snapshot, hotId))) }

			val cold = requireOk(cache.parseZig(snapshot, coldId))
			assertSame(hot, requireOk(cache.parseZig(snapshot, hotId)))
			assertNotSame(cold, requireOk(cache.parseZig(snapshot, coldId)))
		}
	}

	@Nested
	inner class FailureModesAndConcurrency {
		@Test
		fun `reports all VFS and UTF-8 failures and invalidates stale overlays when a file disappears`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()

			val badUtf8Path = requireSystem("c:/proj/bad.zig")
			fs.putBytes(badUtf8Path, byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
			val badUtf8Id = vfs.intern(badUtf8Path)

			val dirPath = requireSystem("c:/proj/dir")
			fs.putDirectory(dirPath)
			val dirId = vfs.intern(dirPath)

			val largePath = requireSystem("c:/proj/big.zig")
			fs.putResult(largePath, VfsReadResult.TooLarge(sizeBytes = 20_000_000L, maxBytes = 16_000_000L))
			val largeId = vfs.intern(largePath)

			val ioErrPath = requireSystem("c:/proj/locked.zig")
			fs.putResult(ioErrPath, VfsReadResult.IoError(IoErrorKind.PermissionDenied, "denied"))
			val ioErrId = vfs.intern(ioErrPath)

			val disappearingPath = requireSystem("c:/proj/temp.zig")
			val disappearingId = vfs.intern(disappearingPath)
			vfs.setOverlay(disappearingPath, "const x = 1;")
			val beforeDelete = requireOk(cache.parseZig(vfs.createSnapshot(), disappearingId))
			vfs.removeOverlay(disappearingPath)

			val snapshot = vfs.createSnapshot()
			assertEquals(ParseResult.InvalidUtf8, cache.parseZig(snapshot, badUtf8Id))
			assertEquals(ParseResult.IsDirectory, cache.parseZig(snapshot, dirId))
			assertEquals(ParseResult.TooLarge(20_000_000L, 16_000_000L), cache.parseZig(snapshot, largeId))
			assertEquals(ParseResult.IoError(IoErrorKind.PermissionDenied, "denied"), cache.parseZig(snapshot, ioErrId))
			assertEquals(ParseResult.NotFound, cache.parseZig(snapshot, disappearingId))

			// Re-creating the overlay after the file disappeared must not resurrect the stale entry.
			vfs.setOverlay(disappearingPath, "const x = 1;")
			assertNotSame(beforeDelete, requireOk(cache.parseZig(vfs.createSnapshot(), disappearingId)))
		}

		@Test
		fun `deduplicates concurrent parses on virtual threads for both disk and overlay files`() {
			val fs = InMemoryFileSystem()
			val vfs = DefaultVfs(fs)
			val cache = DefaultParseCache()

			val largeSource = generateLargeZig("compute", count = 200)
			val diskPath = requireSystem("c:/proj/concurrent_disk.zig")
			val overlayPath = requireSystem("c:/proj/concurrent_overlay.zig")
			fs.putText(diskPath, largeSource)
			vfs.setOverlay(overlayPath, largeSource + "\npub const edited = true;\n")

			val diskId = vfs.intern(diskPath)
			val overlayId = vfs.intern(overlayPath)
			val snapshot = vfs.createSnapshot()

			val threads = 8
			Executors.newVirtualThreadPerTaskExecutor().use { executor ->
				val diskStart = CountDownLatch(1)
				val diskFutures = List(threads) {
					executor.submit<ParsedZig> {
						diskStart.await()
						requireOk(cache.parseZig(snapshot, diskId))
					}
				}
				diskStart.countDown()
				val diskResults = diskFutures.map { it.get() }
				for (result in diskResults) {
					assertSame(diskResults.first(), result)
				}

				val overlayStart = CountDownLatch(1)
				val overlayFutures = List(threads) {
					executor.submit<ParsedZig> {
						overlayStart.await()
						requireOk(cache.parseZig(snapshot, overlayId))
					}
				}
				overlayStart.countDown()
				val overlayResults = overlayFutures.map { it.get() }
				for (result in overlayResults) {
					assertSame(overlayResults.first(), result)
				}
			}
		}
	}

	private fun generateLargeZig(prefix: String, count: Int): String = buildString {
		for (i in 0 until count) {
			append("pub fn ${prefix}_$i(a: i32, b: i32) i32 { return a + b + $i; }\n")
		}
	}

	private fun requireSystem(raw: String): VfsPath.System {
		val path = VfsPath.System.parse(raw)
		assertNotNull(path)
		return path
	}

	private fun <T : ParsedContent> requireOk(result: ParseResult<T>): T =
		assertInstanceOf<ParseResult.Ok<T>>(result).content
}