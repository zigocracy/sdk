package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.IoErrorKind
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull

class ParseTest {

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

		val zigOk: ParseResult.Ok<ParsedZig> = assertInstanceOf(parseZig(snapshot, zigId))
		assertTrue(zigOk.content.stream.diagnostics.isEmpty())
		assertTrue(zigOk.content.document.astDiagnostics.isEmpty())
		assertTrue(collectSyntaxDiagnostics(zigOk.content).isEmpty())

		val zonOk: ParseResult.Ok<ParsedZon> = assertInstanceOf(parseZon(snapshot, zonId))
		assertTrue(zonOk.content.stream.diagnostics.isEmpty())
		assertEquals(listOf(DiagnosticCode.ZonError.NegativeZero), zonOk.content.document.astDiagnostics.map { it.code })
		assertEquals(listOf(DiagnosticCode.ZonError.NegativeZero), collectSyntaxDiagnostics(zonOk.content).map { it.code })

		val dynamicZon = assertInstanceOf<ParseResult.Ok<ParsedContent>>(parseContent(snapshot, zonId, ParseMode.Zon))
		assertInstanceOf<ParsedZon>(dynamicZon.content)

		assertEquals(ParseResult.InvalidUtf8, parseContent(snapshot, invalidUtf8Id, ParseMode.Zig))
		assertEquals(ParseResult.IsDirectory, parseContent(snapshot, dirId, ParseMode.Zig))
		assertEquals(
			ParseResult.TooLarge(20_000_000L, 16_000_000L),
			parseContent(snapshot, largeId, ParseMode.Zig),
		)
		assertEquals(
			ParseResult.IoError(IoErrorKind.PermissionDenied, "denied"),
			parseContent(snapshot, ioErrId, ParseMode.Zig),
		)
		assertEquals(ParseResult.NotFound, parseContent(snapshot, missingId, ParseMode.Zig))
	}

	@Test
	fun `collectSyntaxDiagnostics merges parser and AST diagnostics in source order`() {
		val source = """
			const a = .{ .x = 1, 2 };
			const b = ;
		""".trimIndent()
		val parsed = parseZig(source)

		// Parser error is on line 2, AST error (MixedInitializerEntries) is on line 1.
		assertEquals(1, parsed.stream.diagnostics.size)
		assertEquals(listOf(DiagnosticCode.ZigAstError.MixedInitializerEntries), parsed.document.astDiagnostics.map { it.code })

		val combined = collectSyntaxDiagnostics(parsed)
		assertEquals(
			listOf(
				DiagnosticCode.ZigAstError.MixedInitializerEntries,
				DiagnosticCode.ParserError.ExpectedExpression,
			),
			combined.map { it.code },
		)
		assertTrue(combined[0].startOffset < combined[1].startOffset)
	}

	@Test
	fun `preserves CRLF and leading UTF-8 BOM and caches lazy views`() {
		val text = "\uFEFFconst a = 1;\r\nconst b = 2;"
		val parsed = parseZig(text)

		assertEquals(text, parsed.text)
		assertSame(parsed.lineMap, parsed.lineMap)
		assertSame(parsed.document, parsed.document)
		assertEquals(2, parsed.lineMap.getLineCount())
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
}