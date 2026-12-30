package com.zigocracy.sdk.engine.vfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class VfsContractTest {
	@Test
	fun `interning is deterministic and resolveRelative uses anchor parent directory`() {
		val vfs = DefaultVfs(InMemoryFileSystem())
		val mainPath = systemPath("c:/proj/src/main.zig")
		val utilPath = systemPath("c:/proj/lib/util.zig")

		val mainId = vfs.intern(mainPath)
		assertEquals(mainId, vfs.intern(mainPath))
		assertEquals(mainPath, vfs.pathOf(mainId))

		val snapshot = vfs.createSnapshot()
		val resolvedId = snapshot.resolveRelative(mainId, "../lib/util.zig")
		assertNotNull(resolvedId)
		assertEquals(utilPath, snapshot.pathOf(resolvedId))

		assertNull(snapshot.resolveRelative(mainId, "../../../../outside.zig"))
		assertNull(snapshot.resolveRelative(mainId, ""))

		val virtualMain = virtualPath("/virtual/src/main.zig")
		val virtualMainId = vfs.intern(virtualMain)
		val resolvedVirtual = snapshot.resolveRelative(virtualMainId, "helper.zig")
		assertNotNull(resolvedVirtual)
		assertEquals(virtualPath("/virtual/src/helper.zig"), snapshot.pathOf(resolvedVirtual))
	}

	@Test
	fun `setOverlay does not read disk for uncached files and early-cuts off when matching disk cache`() {
		val readCount = AtomicInteger(0)
		val backing = InMemoryFileSystem()
		val countingFs = object : FileSystem {
			override fun read(path: VfsPath.System): VfsReadResult {
				readCount.incrementAndGet()
				return backing.read(path)
			}
		}

		val vfs = DefaultVfs(countingFs)
		val uncached = systemPath("c:/proj/uncached.zig")
		backing.putText(uncached, "const a = 1;")

		assertTrue(vfs.setOverlay(uncached, "const a = 1;"))
		assertEquals(0, readCount.get())
		assertEquals(VfsRevision(1L), vfs.createSnapshot().revision)

		assertFalse(vfs.setOverlay(uncached, "const a = 1;"))
		assertEquals(VfsRevision(1L), vfs.createSnapshot().revision)

		val cached = systemPath("c:/proj/cached.zig")
		backing.putText(cached, "const b = 2;")
		val cachedId = vfs.intern(cached)
		assertEquals("const b = 2;", readText(vfs.createSnapshot().read(cachedId)))
		assertEquals(1, readCount.get())

		assertFalse(vfs.setOverlay(cached, "const b = 2;"))
		assertEquals(VfsRevision(1L), vfs.createSnapshot().revision)

		backing.putText(cached, "const b = 999;")
		assertFalse(vfs.sync(cached))
		assertEquals("const b = 2;", readText(vfs.createSnapshot().read(cachedId)))
	}

	@Test
	fun `removeOverlay handles didSave early cutoff, unsaved revert, external disk edit, and virtual files`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val file = systemPath("c:/proj/main.zig")
		val id = vfs.intern(file)
		fs.putText(file, "v1")

		assertEquals("v1", readText(vfs.createSnapshot().read(id)))

		// Unsaved edit -> didClose reverts to disk v1 and bumps revision
		assertTrue(vfs.setOverlay(file, "v2"))
		val revAfterEdit = vfs.createSnapshot().revision
		assertTrue(vfs.removeOverlay(file))
		assertTrue(vfs.createSnapshot().revision > revAfterEdit)
		assertEquals("v1", readText(vfs.createSnapshot().read(id)))

		// Saved edit (disk updated to v2) -> didClose does NOT bump revision (early cutoff)
		assertTrue(vfs.setOverlay(file, "v2"))
		fs.putText(file, "v2")
		val revBeforeClose = vfs.createSnapshot().revision
		assertFalse(vfs.removeOverlay(file))
		assertEquals(revBeforeClose, vfs.createSnapshot().revision)
		assertEquals("v2", readText(vfs.createSnapshot().read(id)))

		// External disk change while overlay active (git checkout v3) -> didClose sees v3
		assertTrue(vfs.setOverlay(file, "v2-dirty"))
		fs.putText(file, "v3-external")
		assertTrue(vfs.removeOverlay(file))
		assertEquals("v3-external", readText(vfs.createSnapshot().read(id)))

		// Virtual file overlay lifecycle
		val virtualFile = virtualPath("/untitled/1.zig")
		val virtualId = vfs.intern(virtualFile)
		assertEquals(VfsReadResult.NotFound, vfs.createSnapshot().read(virtualId))
		assertTrue(vfs.setOverlay(virtualFile, "const v = 1;"))
		assertEquals("const v = 1;", readText(vfs.createSnapshot().read(virtualId)))
		assertTrue(vfs.removeOverlay(virtualFile))
		assertEquals(VfsReadResult.NotFound, vfs.createSnapshot().read(virtualId))
	}

	@Test
	fun `sync tracks NotFound to Found to NotFound transitions and early-cuts off repeated IoError`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val file = systemPath("c:/proj/new.zig")

		// Uninterned path sync is a no-op
		assertFalse(vfs.sync(file))
		assertEquals(VfsRevision.INITIAL, vfs.createSnapshot().revision)

		val id = vfs.intern(file)
		assertEquals(VfsReadResult.NotFound, vfs.createSnapshot().read(id))

		fs.putText(file, "const created = true;")
		assertTrue(vfs.sync(file))
		assertEquals("const created = true;", readText(vfs.createSnapshot().read(id)))

		// Unchanged sync does not bump revision
		assertFalse(vfs.sync(file))

		// Repeated identical IoError does not bump revision
		fs.putResult(file, VfsReadResult.IoError(IoErrorKind.PermissionDenied, "locked"))
		assertTrue(vfs.sync(file))
		assertFalse(vfs.sync(file))

		// Deletion transition back to NotFound
		fs.remove(file)
		assertTrue(vfs.sync(file))
		assertEquals(VfsReadResult.NotFound, vfs.createSnapshot().read(id))
	}

	@Test
	fun `durability revisions cascade from High to Medium to Low and respect longest prefix`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(
			fileSystem = fs,
			durabilityRules = listOf(
				DurabilityRule(systemPath("c:/zig"), Durability.Medium),
				DurabilityRule(systemPath("c:/zig/std"), Durability.High),
				DurabilityRule(systemPath("c:/proj/build.zig.zon"), Durability.Medium),
			),
		)

		val lowFile = systemPath("c:/proj/src/main.zig")
		val mediumFile = systemPath("c:/proj/build.zig.zon")
		val highFile = systemPath("c:/zig/std/math.zig")

		assertEquals(Durability.Low, vfs.durabilityOf(lowFile))
		assertEquals(Durability.Medium, vfs.durabilityOf(mediumFile))
		assertEquals(Durability.High, vfs.durabilityOf(highFile))

		// Low mutation only advances Low
		assertTrue(vfs.setOverlay(lowFile, "low-1"))
		val s1 = vfs.createSnapshot()
		assertEquals(VfsRevision(1L), s1.lastChangedAt(Durability.Low))
		assertEquals(VfsRevision(0L), s1.lastChangedAt(Durability.Medium))
		assertEquals(VfsRevision(0L), s1.lastChangedAt(Durability.High))

		// Medium mutation advances Medium and Low, leaves High untouched
		assertTrue(vfs.setOverlay(mediumFile, "med-1"))
		val s2 = vfs.createSnapshot()
		assertEquals(VfsRevision(2L), s2.lastChangedAt(Durability.Low))
		assertEquals(VfsRevision(2L), s2.lastChangedAt(Durability.Medium))
		assertEquals(VfsRevision(0L), s2.lastChangedAt(Durability.High))

		// High mutation (including opening a std file in editor) cascades to High, Medium, and Low
		assertTrue(vfs.setOverlay(highFile, "high-1"))
		val s3 = vfs.createSnapshot()
		assertEquals(VfsRevision(3L), s3.lastChangedAt(Durability.Low))
		assertEquals(VfsRevision(3L), s3.lastChangedAt(Durability.Medium))
		assertEquals(VfsRevision(3L), s3.lastChangedAt(Durability.High))
	}

	@Test
	fun `slow lazy read in old snapshot does not overwrite newer sync in shared diskCache`() {
		val target = systemPath("c:/proj/racy.zig")
		val diskContent = AtomicReference("v1")
		val firstReadStarted = CountDownLatch(1)
		val releaseFirstRead = CountDownLatch(1)
		val readCalls = AtomicInteger(0)

		val controlledFs = object : FileSystem {
			override fun read(path: VfsPath.System): VfsReadResult {
				val call = readCalls.incrementAndGet()
				val text = diskContent.get()
				if (call == 1) {
					firstReadStarted.countDown()
					assertTrue(releaseFirstRead.await(5, TimeUnit.SECONDS))
				}
				return VfsReadResult.Found(FileData.Bytes.copyOf(text.encodeToByteArray()))
			}
		}

		val vfs = DefaultVfs(controlledFs)
		val id = vfs.intern(target)
		val snapshot1 = vfs.createSnapshot()

		Executors.newVirtualThreadPerTaskExecutor().use { executor ->
			val slowRead = executor.submit<VfsReadResult> { snapshot1.read(id) }
			assertTrue(firstReadStarted.await(5, TimeUnit.SECONDS))

			// While snapshot1 is paused mid-read of v1, disk updates to v2 and sync runs
			diskContent.set("v2")
			assertTrue(vfs.sync(target))
			val snapshot2 = vfs.createSnapshot()
			assertEquals("v2", readText(snapshot2.read(id)))

			// Let snapshot1 finish its stale v1 read
			releaseFirstRead.countDown()
			assertEquals("v1", readText(slowRead.get(5, TimeUnit.SECONDS)))
		}

		// snapshot1 remains stable on v1; snapshot2 and new snapshot3 see v2
		assertEquals("v1", readText(snapshot1.read(id)))
		assertEquals("v2", readText(vfs.createSnapshot().read(id)))
	}

	@Test
	fun `concurrent sync calls serialize disk I-O so stale read never overwrites newer version`() {
		val target = systemPath("c:/proj/sync_race.zig")
		val diskContent = AtomicReference("v1")
		val firstReadStarted = CountDownLatch(1)
		val releaseFirstRead = CountDownLatch(1)
		val readCalls = AtomicInteger(0)

		val controlledFs = object : FileSystem {
			override fun read(path: VfsPath.System): VfsReadResult {
				val call = readCalls.incrementAndGet()
				val text = diskContent.get()
				if (call == 1) {
					firstReadStarted.countDown()
					assertTrue(releaseFirstRead.await(5, TimeUnit.SECONDS))
				}
				return VfsReadResult.Found(FileData.Bytes.copyOf(text.encodeToByteArray()))
			}
		}

		val vfs = DefaultVfs(controlledFs)
		val id = vfs.intern(target)

		Executors.newVirtualThreadPerTaskExecutor().use { executor ->
			val firstSync = executor.submit<Boolean> { vfs.sync(target) }
			assertTrue(firstReadStarted.await(5, TimeUnit.SECONDS))

			// Disk updates to v2 and second sync starts while first sync is mid-read
			diskContent.set("v2")
			val secondSyncEntered = CountDownLatch(1)
			val secondSync = executor.submit<Boolean> {
				secondSyncEntered.countDown()
				vfs.sync(target)
			}
			assertTrue(secondSyncEntered.await(5, TimeUnit.SECONDS))

			releaseFirstRead.countDown()
			assertTrue(firstSync.get(5, TimeUnit.SECONDS))
			assertTrue(secondSync.get(5, TimeUnit.SECONDS))
		}

		assertEquals("v2", readText(vfs.createSnapshot().read(id)))
	}

	@Test
	fun `snapshot safely reads newly interned FileIds beyond its frozen PagedTable page count`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)

		// Snapshot taken while only page 0 exists
		val earlyId = vfs.intern(systemPath("c:/proj/file_0.zig"))
		val snapshot = vfs.createSnapshot()

		// Intern > 1024 files to allocate page 1 in Vfs
		var lastId = earlyId
		for (i in 1..1030) {
			val p = systemPath("c:/proj/file_$i.zig")
			fs.putText(p, "file-$i")
			lastId = vfs.intern(p)
		}

		assertEquals("file-1030", readText(snapshot.read(lastId)))
	}

	@Test
	fun `concurrent interning and snapshot reads on virtual threads stay consistent`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val paths = (0 until 64).map { i ->
			systemPath("c:/proj/mod_$i.zig").also { fs.putText(it, "mod-$i") }
		}

		Executors.newVirtualThreadPerTaskExecutor().use { executor ->
			val tasks = (0 until 16).map { worker ->
				executor.submit {
					val snap = vfs.createSnapshot()
					for (i in paths.indices) {
						val id = vfs.intern(paths[i])
						assertEquals(paths[i], snap.pathOf(id))
						if (worker == 0 && i % 8 == 0) {
							vfs.setOverlay(paths[i], "overlay-$i")
						}
						val res = snap.read(id)
						assertInstanceOf<VfsReadResult.Found>(res)
					}
				}
			}
			for (task in tasks) task.get(10, TimeUnit.SECONDS)
		}
	}

	@Test
	fun `each DefaultVfs allocates a distinct VfsId propagated to its snapshots`() {
		val vfsA = DefaultVfs(InMemoryFileSystem())
		val vfsB = DefaultVfs(InMemoryFileSystem())

		assertNotEquals(vfsA.vfsId, vfsB.vfsId)
		assertEquals(vfsA.vfsId, vfsA.createSnapshot().vfsId)
		assertEquals(vfsB.vfsId, vfsB.createSnapshot().vfsId)
	}

	@Test
	fun `hasOverlay reflects frozen overlay state for disk, virtual, and unknown files`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val diskFile = systemPath("c:/proj/main.zig")
		val virtualFile = virtualPath("/untitled/1.zig")
		fs.putText(diskFile, "const a = 1;")

		val diskId = vfs.intern(diskFile)
		val virtualId = vfs.intern(virtualFile)

		val before = vfs.createSnapshot()
		assertFalse(before.hasOverlay(diskId))
		assertFalse(before.hasOverlay(virtualId))
		assertFalse(before.hasOverlay(FileId(999)))

		vfs.setOverlay(diskFile, "const a = 2;")
		vfs.setOverlay(virtualFile, "const b = 3;")

		val withOverlays = vfs.createSnapshot()
		assertFalse(before.hasOverlay(diskId))
		assertTrue(withOverlays.hasOverlay(diskId))
		assertTrue(withOverlays.hasOverlay(virtualId))

		vfs.removeOverlay(diskFile)
		vfs.removeOverlay(virtualFile)

		val after = vfs.createSnapshot()
		assertFalse(after.hasOverlay(diskId))
		assertFalse(after.hasOverlay(virtualId))
		assertTrue(withOverlays.hasOverlay(diskId))
	}

	private fun systemPath(raw: String): VfsPath.System {
		val path = VfsPath.System.parse(raw)
		assertNotNull(path)
		return path
	}

	private fun virtualPath(raw: String): VfsPath.Virtual {
		val path = VfsPath.Virtual.parse(raw)
		assertNotNull(path)
		return path
	}

	private fun readText(result: VfsReadResult): String {
		val found = assertInstanceOf<VfsReadResult.Found>(result)
		val decoded = assertInstanceOf<TextDecodeResult.Ok>(found.data.decodeUtf8())
		return decoded.text
	}
}