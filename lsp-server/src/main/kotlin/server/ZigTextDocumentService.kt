package com.zigocracy.sdk.lsp.server

import com.zigocracy.sdk.engine.parse.DefaultParseCache
import com.zigocracy.sdk.engine.parse.ParseCache
import com.zigocracy.sdk.engine.parse.ParseMode
import com.zigocracy.sdk.engine.parse.ParseResult
import com.zigocracy.sdk.engine.vfs.DefaultVfs
import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.Vfs
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsSnapshot
import com.zigocracy.sdk.lsp.analysis.LspDiagnosticCollector
import com.zigocracy.sdk.lsp.analysis.LspTokenCollector
import org.eclipse.lsp4j.*
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException
import org.eclipse.lsp4j.jsonrpc.messages.ResponseError
import org.eclipse.lsp4j.jsonrpc.messages.ResponseErrorCode
import org.eclipse.lsp4j.services.LanguageClient
import org.eclipse.lsp4j.services.TextDocumentService
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal class ZigTextDocumentService(
	private val server: ZigocracyLanguageServer,
	private val vfs: Vfs = DefaultVfs(),
	private val parseCache: ParseCache = DefaultParseCache(),
) : TextDocumentService {
	private data class OpenDocument(
		val uri: String,
		val path: VfsPath,
		val fileId: FileId,
		val mode: ParseMode,
		val publishSequence: Long,
	)

	private var client: LanguageClient? = null
	private val openDocuments = ConcurrentHashMap<String, OpenDocument>()
	private val diagnosticTasks = ConcurrentHashMap<String, CompletableFuture<*>>()
	private val sequenceCounter = AtomicLong(0L)

	fun connect(client: LanguageClient) {
		this.client = client
	}

	override fun didOpen(params: DidOpenTextDocumentParams) {
		if (server.isServerShutdown()) return

		val uri = params.textDocument.uri
		val path = LspUriMapper.toVfsPath(uri) ?: return
		val fileId = vfs.intern(path)
		val uriWithoutQuery = uri.substringBefore('#').substringBefore('?')
		val mode = if (uriWithoutQuery.endsWith(".zon")) {
			ParseMode.Zon
		} else {
			ParseMode.forPath(path, params.textDocument.languageId)
		}

		// Always publish diagnostics on didOpen even when setOverlay early-cuts off against
		// diskCache, because the client just opened the tab and expects fresh diagnostics.
		vfs.setOverlay(path, params.textDocument.text)
		val doc = OpenDocument(uri, path, fileId, mode, sequenceCounter.incrementAndGet())
		openDocuments[uri] = doc

		triggerDiagnostics(doc, vfs.createSnapshot())
	}

	override fun didChange(params: DidChangeTextDocumentParams) {
		if (server.isServerShutdown()) return

		val uri = params.textDocument.uri
		val existing = openDocuments[uri] ?: return
		val change = params.contentChanges.firstOrNull() ?: return

		if (!vfs.setOverlay(existing.path, change.text)) return

		val updated = existing.copy(publishSequence = sequenceCounter.incrementAndGet())
		openDocuments[uri] = updated
		triggerDiagnostics(updated, vfs.createSnapshot())
	}

	override fun didSave(params: DidSaveTextDocumentParams) {
		if (server.isServerShutdown()) return

		val doc = openDocuments[params.textDocument.uri] ?: return
		val systemPath = doc.path as? VfsPath.System ?: return
		vfs.sync(systemPath)
	}

	override fun didClose(params: DidCloseTextDocumentParams) {
		if (server.isServerShutdown()) return

		val uri = params.textDocument.uri
		val closed = openDocuments.remove(uri) ?: return
		diagnosticTasks.remove(uri)?.cancel(true)

		vfs.removeOverlay(closed.path)
		if (closed.path is VfsPath.Virtual) {
			parseCache.evict(closed.fileId)
		}

		// Clear diagnostics synchronously on close so stale entries never linger after external
		// disk edits until workspace-wide analysis owns closed files.
		client?.publishDiagnostics(PublishDiagnosticsParams(uri, emptyList()))
	}

	internal fun onWatchedFilesChanged(changes: List<FileEvent>) {
		if (server.isServerShutdown()) return

		for (event in changes) {
			val path = LspUriMapper.toVfsPath(event.uri) as? VfsPath.System ?: continue
			vfs.sync(path)
		}
	}

	override fun semanticTokensFull(params: SemanticTokensParams): CompletableFuture<SemanticTokens> {
		if (server.isServerShutdown()) {
			return rejectIfShutdown()
		}

		val doc = openDocuments[params.textDocument.uri]
			?: return CompletableFuture.completedFuture(SemanticTokens(emptyList()))
		val snapshot = vfs.createSnapshot()

		return CompletableFuture.supplyAsync {
			when (val parsed = parseCache.parse(snapshot, doc.fileId, doc.mode)) {
				is ParseResult.Parsed -> SemanticTokens(LspTokenCollector(parsed.file).collectAndEncode())
				else -> SemanticTokens(emptyList())
			}
		}
	}

	fun shutdown() {
		openDocuments.clear()
		parseCache.clear()

		val iterator = diagnosticTasks.values.iterator()
		while (iterator.hasNext()) {
			val task = iterator.next()
			task.cancel(true)
			iterator.remove()
		}
	}

	private fun triggerDiagnostics(doc: OpenDocument, snapshot: VfsSnapshot) {
		diagnosticTasks.remove(doc.uri)?.cancel(true)

		lateinit var task: CompletableFuture<Void>
		task = CompletableFuture.supplyAsync {
			computeDiagnosticsForFile(doc.uri, doc.fileId, doc.mode, snapshot)
		}.thenAccept { lspDiagnostics ->
			if (openDocuments[doc.uri]?.publishSequence == doc.publishSequence) {
				client?.publishDiagnostics(PublishDiagnosticsParams(doc.uri, lspDiagnostics))
			}
		}
		diagnosticTasks[doc.uri] = task
		task.whenComplete { _, _ -> diagnosticTasks.remove(doc.uri, task) }
	}

	internal fun computeDiagnosticsForFile(
		uri: String,
		fileId: FileId,
		mode: ParseMode,
		snapshot: VfsSnapshot,
	): List<Diagnostic> = try {
		when (val result = parseCache.parse(snapshot, fileId, mode)) {
			is ParseResult.Parsed -> {
				val collector = LspDiagnosticCollector(result.file, server.clientSupportsRelatedInformation)
				collector.collectAndEncode(uri)
			}
			is ParseResult.NotFound, is ParseResult.IsDirectory -> emptyList()
			is ParseResult.TooLarge -> listOf(
				createStatusDiagnostic(
					"File exceeds ${result.maxBytes} byte limit (${result.sizeBytes} bytes)",
					DiagnosticSeverity.Warning,
				)
			)
			is ParseResult.InvalidUtf8 -> listOf(
				createStatusDiagnostic("File contains invalid UTF-8", DiagnosticSeverity.Error)
			)
			is ParseResult.IoError -> listOf(
				createStatusDiagnostic("Cannot read file (${result.message})", DiagnosticSeverity.Warning)
			)
		}
	} catch (e: Exception) {
		listOf(createStatusDiagnostic("Internal analysis error (${e.localizedMessage ?: e::class.simpleName})", DiagnosticSeverity.Warning))
	}

	private fun <T> rejectIfShutdown(): CompletableFuture<T> {
		val failedFuture = CompletableFuture<T>()
		val error = ResponseError(
			ResponseErrorCode.InvalidRequest,
			"Request Rejected: Language server is shutting down.",
			null
		)
		failedFuture.completeExceptionally(ResponseErrorException(error))
		return failedFuture
	}

	companion {
		private val zeroPosition = Position(0, 0)
		private val zeroRange = Range(zeroPosition, zeroPosition)
		private const val diagnosticSource = "zigocracy"

		private fun createStatusDiagnostic(message: String, severity: DiagnosticSeverity): Diagnostic =
			Diagnostic(zeroRange, message).apply {
				this.severity = severity
				source = diagnosticSource
			}
	}
}