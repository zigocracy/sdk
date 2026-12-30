package com.zigocracy.sdk.lsp.server

import com.zigocracy.sdk.engine.parse.DefaultParseCache
import com.zigocracy.sdk.engine.parse.ParseMode
import com.zigocracy.sdk.engine.parse.ParseResult
import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.InMemoryFileSystem
import com.zigocracy.sdk.engine.vfs.IoErrorKind
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.MessageActionItem
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.ShowMessageRequestParams
import org.eclipse.lsp4j.TextDocumentContentChangeEvent
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.TextDocumentItem
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier
import org.eclipse.lsp4j.services.LanguageClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ZigTextDocumentServiceTest {
	@Test
	fun `didOpen always publishes diagnostics with original URI even on VFS early cutoff`() {
		val fs = InMemoryFileSystem()
		val path = VfsPath.System.parse("c:/proj/broken.zig")
		assertNotNull(path)
		fs.putText(path, "const x = ;")

		val vfs = DefaultVfs(fs)
		// Pre-populate diskCache so setOverlay returns false (early cutoff)
		val id = vfs.intern(path)
		vfs.createSnapshot().read(id)

		val client = RecordingLanguageClient()
		val server = ZigocracyLanguageServer(onExit = {}, vfs = vfs, parseCache = DefaultParseCache())
		server.connect(client)

		val clientUri = "file:///c%3A/proj/broken.zig"
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(clientUri, "zig", 1, "const x = ;"))
		)

		val published = client.awaitDiagnostics()
		assertEquals(clientUri, published.uri)
		assertTrue(published.diagnostics.isNotEmpty())
	}

	@Test
	fun `didOpen on zon file runs ZON validation and didClose clears diagnostics synchronously`() {
		val vfs = DefaultVfs(InMemoryFileSystem())
		val client = RecordingLanguageClient()
		val server = ZigocracyLanguageServer(onExit = {}, vfs = vfs, parseCache = DefaultParseCache())
		server.connect(client)

		val zonUri = "file:///c%3A/proj/build.zig.zon"
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(zonUri, "zig", 1, ".{ .x = -0 }"))
		)
		val zonDiag = client.awaitDiagnostics()
		assertEquals(zonUri, zonDiag.uri)
		assertTrue(zonDiag.diagnostics.isNotEmpty())

		// Non-file git diff URI with query string still classifies build.zig.zon as ZON
		val gitZonUri = "git:/c:/proj/build.zig.zon?ref=HEAD"
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(gitZonUri, "zig", 1, ".{ .x = -0 }"))
		)
		val gitZonDiag = client.awaitDiagnostics()
		assertEquals(gitZonUri, gitZonDiag.uri)
		assertTrue(gitZonDiag.diagnostics.isNotEmpty())
		server.textDocumentService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(gitZonUri)))
		assertTrue(client.awaitDiagnostics().diagnostics.isEmpty())

		server.textDocumentService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(zonUri)))
		val clearedZon = client.awaitDiagnostics()
		assertEquals(zonUri, clearedZon.uri)
		assertTrue(clearedZon.diagnostics.isEmpty())

		val untitledUri = "untitled:Untitled-1"
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(untitledUri, "zig", 1, "const a = ;"))
		)
		assertTrue(client.awaitDiagnostics().diagnostics.isNotEmpty())

		server.textDocumentService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(untitledUri)))
		val clearedUntitled = client.awaitDiagnostics()
		assertEquals(untitledUri, clearedUntitled.uri)
		assertTrue(clearedUntitled.diagnostics.isEmpty())
	}

	@Test
	fun `didClose removes overlay so VFS reverts to disk state and clears editor diagnostics`() {
		val fs = InMemoryFileSystem()
		val path = VfsPath.System.parse("c:/proj/clean.zig")
		assertNotNull(path)
		fs.putText(path, "pub fn main() void {}")

		val vfs = DefaultVfs(fs)
		val cache = DefaultParseCache()
		val client = RecordingLanguageClient()
		val server = ZigocracyLanguageServer(onExit = {}, vfs = vfs, parseCache = cache)
		server.connect(client)

		val uri = "file:///c%3A/proj/clean.zig"
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(uri, "zig", 1, "pub fn main() void {}"))
		)
		assertTrue(client.awaitDiagnostics().diagnostics.isEmpty())

		server.textDocumentService.didChange(
			DidChangeTextDocumentParams(
				VersionedTextDocumentIdentifier(uri, 2),
				listOf(TextDocumentContentChangeEvent("const broken = ;")),
			)
		)
		assertTrue(client.awaitDiagnostics().diagnostics.isNotEmpty())
		val fileId = vfs.intern(path)
		val beforeClose = assertInstanceOf<ParseResult.Ok<*>>(cache.parseZig(vfs.createSnapshot(), fileId)).content

		server.textDocumentService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(uri)))
		val cleared = client.awaitDiagnostics()
		assertEquals(uri, cleared.uri)
		assertTrue(cleared.diagnostics.isEmpty())

		// VFS overlay was removed and reverted to clean disk content; L1 overlay was evicted.
		val diskResult = vfs.createSnapshot().read(fileId)
		assertTrue(diskResult is VfsReadResult.Found)
		vfs.setOverlay(path, "const broken = ;")
		val afterReopen = assertInstanceOf<ParseResult.Ok<*>>(cache.parseZig(vfs.createSnapshot(), fileId)).content
		assertNotSame(beforeClose, afterReopen)
	}

	@Test
	fun `surfaces Zig AST diagnostics in source order alongside parser diagnostics`() {
		val vfs = DefaultVfs(InMemoryFileSystem())
		val client = RecordingLanguageClient()
		val server = ZigocracyLanguageServer(onExit = {}, vfs = vfs, parseCache = DefaultParseCache())
		server.connect(client)

		val uri = "file:///c%3A/proj/ast_errors.zig"
		val source = """
			const a = .{ .x = 1, 2 };
			const b = ;
		""".trimIndent()
		server.textDocumentService.didOpen(
			DidOpenTextDocumentParams(TextDocumentItem(uri, "zig", 1, source))
		)

		val published = client.awaitDiagnostics()
		assertEquals(uri, published.uri)
		assertEquals(2, published.diagnostics.size)
		assertEquals(0, published.diagnostics[0].range.start.line)
		assertEquals(1, published.diagnostics[1].range.start.line)
	}

	@Test
	fun `surfaces diagnostics for TooLarge, InvalidUtf8, and IoError while returning empty for NotFound`() {
		val fs = InMemoryFileSystem()
		val vfs = DefaultVfs(fs)
		val service = ZigTextDocumentService(
			server = ZigocracyLanguageServer(onExit = {}, vfs = vfs, parseCache = DefaultParseCache()),
			vfs = vfs,
			parseCache = DefaultParseCache(),
		)

		val largePath = VfsPath.System.parse("c:/proj/big.zig")!!
		fs.putResult(largePath, VfsReadResult.TooLarge(20_000_000L, 16_000_000L))
		val largeId = vfs.intern(largePath)

		val invalidPath = VfsPath.System.parse("c:/proj/bad.zig")!!
		fs.putBytes(invalidPath, byteArrayOf(0xFF.toByte()))
		val invalidId = vfs.intern(invalidPath)

		val ioPath = VfsPath.System.parse("c:/proj/locked.zig")!!
		fs.putResult(ioPath, VfsReadResult.IoError(IoErrorKind.PermissionDenied, "locked"))
		val ioId = vfs.intern(ioPath)

		val missingId = vfs.intern(VfsPath.System.parse("c:/proj/missing.zig")!!)
		val snapshot = vfs.createSnapshot()

		val largeDiags = service.computeDiagnosticsForFile("file:///c:/proj/big.zig", largeId, ParseMode.Zig, snapshot)
		assertEquals(1, largeDiags.size)
		assertEquals(DiagnosticSeverity.Warning, largeDiags[0].severity)

		val invalidDiags = service.computeDiagnosticsForFile("file:///c:/proj/bad.zig", invalidId, ParseMode.Zig, snapshot)
		assertEquals(1, invalidDiags.size)
		assertEquals(DiagnosticSeverity.Error, invalidDiags[0].severity)

		val ioDiags = service.computeDiagnosticsForFile("file:///c:/proj/locked.zig", ioId, ParseMode.Zig, snapshot)
		assertEquals(1, ioDiags.size)
		assertEquals(DiagnosticSeverity.Warning, ioDiags[0].severity)

		val missingDiags = service.computeDiagnosticsForFile("file:///c:/proj/missing.zig", missingId, ParseMode.Zig, snapshot)
		assertTrue(missingDiags.isEmpty())
	}

	private class RecordingLanguageClient : LanguageClient {
		private val queue = LinkedBlockingQueue<PublishDiagnosticsParams>()

		fun awaitDiagnostics(): PublishDiagnosticsParams {
			val item = queue.poll(5, TimeUnit.SECONDS)
			assertNotNull(item, "Expected publishDiagnostics within timeout")
			return item
		}

		override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams) {
			queue.put(diagnostics)
		}

		override fun telemetryEvent(`object`: Any?) {}
		override fun showMessage(messageParams: MessageParams?) {}
		override fun showMessageRequest(requestParams: ShowMessageRequestParams?): CompletableFuture<MessageActionItem?> =
			CompletableFuture.completedFuture(null)
		override fun logMessage(message: MessageParams?) {}
	}
}