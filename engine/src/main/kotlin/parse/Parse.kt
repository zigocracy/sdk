package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.TextDecodeResult
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.engine.vfs.VfsSnapshot
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.diagnostics.mergeDiagnostics
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.text.impl.StringTextStream

/** Parses [text] as Zig source code. */
fun parseZig(text: String): ParsedZig =
	ParsedZig(text, Parser.parseSyntax(StringTextStream(text)))

/** Parses [text] as a ZON document. */
fun parseZon(text: String): ParsedZon =
	ParsedZon(text, Parser.parseZon(StringTextStream(text)))

/** Parses [text] using the grammar selected by [mode]. */
fun parseContent(text: String, mode: ParseMode): ParsedContent = when (mode) {
	ParseMode.Zig -> parseZig(text)
	ParseMode.Zon -> parseZon(text)
}

/**
 * Reads [fileId] from [snapshot], decodes it as strict UTF-8, and parses it as Zig source code.
 *
 * Reading an uncached system path may perform blocking disk I/O via [VfsSnapshot.read]. For
 * repeated queries across snapshots, use [ParseCache.parseZig].
 */
fun parseZig(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZig> =
	readAndParse(snapshot, fileId, ::parseZig)

/**
 * Reads [fileId] from [snapshot], decodes it as strict UTF-8, and parses it as a ZON document.
 *
 * Reading an uncached system path may perform blocking disk I/O via [VfsSnapshot.read]. For
 * repeated queries across snapshots, use [ParseCache.parseZon].
 */
fun parseZon(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZon> =
	readAndParse(snapshot, fileId, ::parseZon)

/**
 * Reads [fileId] from [snapshot], decodes it as strict UTF-8, and parses it in [mode].
 *
 * Reading an uncached system path may perform blocking disk I/O via [VfsSnapshot.read]. For
 * repeated queries across snapshots, use [ParseCache.parse].
 */
fun parseContent(
	snapshot: VfsSnapshot,
	fileId: FileId,
	mode: ParseMode,
): ParseResult<ParsedContent> = when (mode) {
	ParseMode.Zig -> parseZig(snapshot, fileId)
	ParseMode.Zon -> parseZon(snapshot, fileId)
}

/**
 * Collects all lexer, parser, and AST diagnostics for [content], ordered stably by
 * `(startOffset, width)`.
 *
 * Calling this function builds `document` on first access so AST validation errors are included.
 * If you only need lexer and parser diagnostics, read `content.stream.diagnostics` directly.
 */
fun collectSyntaxDiagnostics(content: ParsedContent): List<SyntaxDiagnostic> {
	val astDiagnostics = when (content) {
		is ParsedZig -> content.document.astDiagnostics
		is ParsedZon -> content.document.astDiagnostics
	}
	return mergeDiagnostics(content.stream.diagnostics, astDiagnostics)
}

private inline fun <T : ParsedContent> readAndParse(
	snapshot: VfsSnapshot,
	fileId: FileId,
	parseText: (String) -> T,
): ParseResult<T> = when (val readResult = snapshot.read(fileId)) {
	is VfsReadResult.Found -> when (val decoded = readResult.data.decodeUtf8()) {
		is TextDecodeResult.Ok -> ParseResult.Ok(parseText(decoded.text))
		is TextDecodeResult.InvalidUtf8 -> ParseResult.InvalidUtf8
	}
	is VfsReadResult.NotFound -> ParseResult.NotFound
	is VfsReadResult.IsDirectory -> ParseResult.IsDirectory
	is VfsReadResult.TooLarge -> ParseResult.TooLarge(readResult.sizeBytes, readResult.maxBytes)
	is VfsReadResult.IoError -> ParseResult.IoError(readResult.kind, readResult.message)
}