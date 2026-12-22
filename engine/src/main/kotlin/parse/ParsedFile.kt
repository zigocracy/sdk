package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.engine.source.SourceFile
import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.TextDecodeResult
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.engine.vfs.VfsSnapshot
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import com.zigocracy.sdk.zig.zon.toZonAst

/**
 * Immutable pair of a decoded [SourceFile] and its parsed [SyntaxStream].
 *
 * Call [ParsedFile.parse] for stateless, single-pass parsing (such as CLI commands that inspect
 * each file once). For repeated queries across snapshots, use [ParseCache].
 *
 * @see ParseCache
 */
@JvmRecord
data class ParsedFile(
	val sourceFile: SourceFile,
	val stream: SyntaxStream,
) {
	companion {
		/**
		 * Reads [fileId] from [snapshot], decodes it as strict UTF-8, and parses it in [mode].
		 */
		fun parse(snapshot: VfsSnapshot, fileId: FileId, mode: ParseMode): ParseResult {
			val path = snapshot.pathOf(fileId) ?: return ParseResult.NotFound
			return when (val readResult = snapshot.read(fileId)) {
				is VfsReadResult.Found -> when (val decoded = readResult.data.decodeUtf8()) {
					is TextDecodeResult.Ok -> ParseResult.Parsed(parseText(fileId, path, decoded.text, mode))
					is TextDecodeResult.InvalidUtf8 -> ParseResult.InvalidUtf8
				}
				is VfsReadResult.NotFound -> ParseResult.NotFound
				is VfsReadResult.IsDirectory -> ParseResult.IsDirectory
				is VfsReadResult.TooLarge -> ParseResult.TooLarge(readResult.sizeBytes, readResult.maxBytes)
				is VfsReadResult.IoError -> ParseResult.IoError(readResult.kind, readResult.message)
			}
		}

		internal fun parseText(
			fileId: FileId,
			path: VfsPath,
			text: String,
			mode: ParseMode,
		): ParsedFile {
			val sourceFile = SourceFile(fileId, path, text)
			val stream = when (mode) {
				ParseMode.Zig -> Parser.parseSyntax(StringTextStream(text))
				ParseMode.Zon -> {
					val raw = Parser.parseZon(StringTextStream(text))
					val zonDoc = raw.toZonAst(text)
					SyntaxStream(raw.events, zonDoc.diagnostics)
				}
			}
			return ParsedFile(sourceFile, stream)
		}
	}
}