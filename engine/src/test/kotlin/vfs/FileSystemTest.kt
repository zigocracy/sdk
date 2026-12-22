package com.zigocracy.sdk.engine.vfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class FileSystemTest {
	@Test
	fun `OsFileSystem reads regular files, NotFound, IsDirectory, and enforces TooLarge`(@TempDir tempDir: Path) {
		val fs = OsFileSystem(maxFileSizeBytes = 64L)

		val smallFile = tempDir.resolve("small.zig")
		Files.writeString(smallFile, "const x = 1;")
		val found = assertInstanceOf<VfsReadResult.Found>(fs.read(VfsPath.System.of(smallFile)))
		assertEquals(TextDecodeResult.Ok("const x = 1;"), found.data.decodeUtf8())

		val missing = tempDir.resolve("missing.zig")
		assertEquals(VfsReadResult.NotFound, fs.read(VfsPath.System.of(missing)))

		assertEquals(VfsReadResult.IsDirectory, fs.read(VfsPath.System.of(tempDir)))

		val bigFile = tempDir.resolve("big.bin")
		Files.write(bigFile, ByteArray(100) { 0x42 })
		val tooLarge = assertInstanceOf<VfsReadResult.TooLarge>(fs.read(VfsPath.System.of(bigFile)))
		assertEquals(100L, tooLarge.sizeBytes)
		assertEquals(64L, tooLarge.maxBytes)
	}

	@Test
	fun `InMemoryFileSystem stores and removes virtualized disk results`() {
		val fs = InMemoryFileSystem()
		val path = VfsPath.System.parse("/workspace/main.zig")!!

		assertEquals(VfsReadResult.NotFound, fs.read(path))

		fs.putText(path, "const a = 42;")
		val found = assertInstanceOf<VfsReadResult.Found>(fs.read(path))
		assertEquals(TextDecodeResult.Ok("const a = 42;"), found.data.decodeUtf8())

		fs.putDirectory(path)
		assertEquals(VfsReadResult.IsDirectory, fs.read(path))

		fs.remove(path)
		assertEquals(VfsReadResult.NotFound, fs.read(path))
	}
}