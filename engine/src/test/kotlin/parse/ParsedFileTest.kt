package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.IoErrorKind
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull

class ParsedFileTest {
	@Test
	fun `stateless parse handles Zig, ZON, and all VFS and UTF-8 failure modes`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)

		val zigPath = requireSystem("c:/proj/main.zig")
		fs.putText(zigPath, "pub fn main() void {}")
		val zigId = vfs.intern(zigPath)

		val zonPath = requireSystem("c:/proj/build.zig.zon")
		fs.putText(zonPath, ".{ .x = -0 }")
		val zonId = vfs.intern(zonPath)

		val invalidUtf8Path = requireSystem("c:/proj/bad.zig")
		fs.putBytes(invalidUtf8Path, byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
		val invalidUtf8Id = vfs.intern(invalidUtf8Path)

		val dirPath = requireSystem("c:/proj/dir")
		fs.putDirectory(dirPath)
		val dirId = vfs.intern(dirPath)

		val largePath = requireSystem("c:/proj/big.zig")
		fs.putResult(largePath, VfsReadResult.TooLarge(sizeBytes = 20_000_000L, maxBytes = 16_000_000L))
		val largeId = vfs.intern(largePath)

		val ioErrPath = requireSystem("c:/proj/locked.zig")
		fs.putResult(ioErrPath, VfsReadResult.IoError(IoErrorKind.PermissionDenied, "denied"))
		val ioErrId = vfs.intern(ioErrPath)

		val missingId = vfs.intern(requireSystem("c:/proj/missing.zig"))

		val snapshot = vfs.createSnapshot()

		val zigParsed = assertInstanceOf<ParseResult.Parsed>(ParsedFile.parse(snapshot, zigId, ParseMode.Zig))
		assertEquals(zigId, zigParsed.file.sourceFile.fileId)
		assertEquals(zigPath, zigParsed.file.sourceFile.path)
		assertTrue(zigParsed.file.stream.diagnostics.isEmpty())

		val zonParsed = assertInstanceOf<ParseResult.Parsed>(ParsedFile.parse(snapshot, zonId, ParseMode.Zon))
		assertTrue(zonParsed.file.stream.diagnostics.isNotEmpty())

		assertEquals(ParseResult.InvalidUtf8, ParsedFile.parse(snapshot, invalidUtf8Id, ParseMode.Zig))
		assertEquals(ParseResult.IsDirectory, ParsedFile.parse(snapshot, dirId, ParseMode.Zig))
		assertEquals(
			ParseResult.TooLarge(20_000_000L, 16_000_000L),
			ParsedFile.parse(snapshot, largeId, ParseMode.Zig),
		)
		assertEquals(
			ParseResult.IoError(IoErrorKind.PermissionDenied, "denied"),
			ParsedFile.parse(snapshot, ioErrId, ParseMode.Zig),
		)
		assertEquals(ParseResult.NotFound, ParsedFile.parse(snapshot, missingId, ParseMode.Zig))
	}

	private fun requireSystem(raw: String): VfsPath.System {
		val path = VfsPath.System.parse(raw)
		assertNotNull(path)
		return path
	}
}