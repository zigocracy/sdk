package com.zigocracy.sdk.engine.parse

import com.zigocracy.sdk.zig.ast.ZigDocument
import com.zigocracy.sdk.zig.ast.toZigAst
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.text.LineMap
import com.zigocracy.sdk.zig.zon.ZonDocument
import com.zigocracy.sdk.zig.zon.toZonAst

/**
 * Immutable parse result of Zig or ZON source text, carrying no file path or VFS identity.
 *
 * Call [parseZig], [parseZon], or [parseContent] for single-pass parsing. For repeated queries
 * across snapshots, use [ParseCache] to share the same instance safely across snapshots and
 * concurrent readers.
 *
 * [stream] is parsed immediately when the instance is created. [lineMap] and the typed `document`
 * on [ParsedZig] and [ParsedZon] are built on first access and cached safely across threads, so
 * passes that only walk [stream] skip AST construction.
 *
 * @see ParseCache
 */
sealed class ParsedContent(
	/**
	 * Decoded UTF-8 source text.
	 *
	 * Original line endings (`\r\n` or `\n`) and any leading UTF-8 BOM are preserved without
	 * normalization. This ensures that [CodeUnits][com.zigocracy.sdk.zig.text.CodeUnits] offsets
	 * match the original file as editors and tools see it.
	 */
	val text: String,

	/** Flat token and node stream parsed from [text]. */
	val stream: SyntaxStream,
) {
	/**
	 * Line-start index for translating UTF-16 offsets into 1-based line and column numbers.
	 *
	 * Computed lazily on first access.
	 */
	val lineMap: LineMap by lazy(LazyThreadSafetyMode.PUBLICATION) {
		LineMap.buildFor(text)
	}
}

/**
 * Parsed Zig source code.
 *
 * @see parseZig
 * @see ParseCache.parseZig
 */
class ParsedZig internal constructor(
	text: String,
	stream: SyntaxStream,
) : ParsedContent(text, stream) {
	/**
	 * Typed, error-tolerant Zig AST built lazily from [stream] and [text].
	 */
	val document: ZigDocument by lazy(LazyThreadSafetyMode.PUBLICATION) {
		stream.toZigAst(text)
	}
}

/**
 * Parsed ZON document.
 *
 * @see parseZon
 * @see ParseCache.parseZon
 */
class ParsedZon internal constructor(
	text: String,
	stream: SyntaxStream,
) : ParsedContent(text, stream) {
	/**
	 * Typed, error-tolerant ZON AST built lazily from [stream] and [text].
	 */
	val document: ZonDocument by lazy(LazyThreadSafetyMode.PUBLICATION) {
		stream.toZonAst(text)
	}
}