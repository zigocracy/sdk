package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.rules.parseExpression
import com.zigocracy.sdk.zig.syntax.NodeEvent
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.SyntaxStreamCursor
import com.zigocracy.sdk.zig.syntax.TokenEvent
import com.zigocracy.sdk.zig.text.CodeUnits
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * Parses [source] with [Parser.parseSyntax] and asserts that the resulting stream preserves
 * the full source width.
 */
internal fun parseSource(source: String): SyntaxStream {
	val stream = Parser.parseSyntax(StringTextStream(source))
	assertEquals(source.length, stream.computeTotalWidth()) {
		"Stream width must match source length."
	}
	return stream
}

/**
 * Parses [source], asserts that its tree dump matches [expectedTree], and returns the built
 * [SyntaxStream] for follow-up diagnostic assertions.
 */
internal fun assertTree(
	source: String,
	expectedTree: String,
	includeTrivia: Boolean = false,
): SyntaxStream {
	val stream = parseSource(source)
	assertEquals(expectedTree.trimIndent(), stream.dumpTree(source, includeTrivia))
	return stream
}

/**
 * Parses a standalone expression [source] with [parseExpression] and asserts that its tree dump
 * matches [expectedTree] (without the outer `File` wrapper).
 */
internal fun assertExprTree(
	source: String,
	expectedTree: String,
	includeTrivia: Boolean = false,
): SyntaxStream {
	val state = ParserState(StringTextStream(source))
	val root = state.startRoot()
	state.parseExpression()
	val stream = state.finishRoot(root, NodeKind.File)
	assertEquals(source.length, stream.computeTotalWidth()) {
		"Stream width must match source length."
	}
	val actual = stream.dumpTree(source, includeTrivia)
		.removePrefix("File\n")
		.replace(Regex("(?m)^  "), "")
	assertEquals(expectedTree.trimIndent(), actual)
	return stream
}

internal fun assertNoDiagnostics(stream: SyntaxStream) {
	assertTrue(stream.diagnostics.isEmpty()) {
		"Expected no diagnostics, but found: ${stream.diagnostics}"
	}
}

internal fun assertSingleDiagnostic(
	stream: SyntaxStream,
	code: DiagnosticCode,
	startOffset: CodeUnits,
	width: CodeUnits = 0,
) {
	assertEquals(1, stream.diagnostics.size) {
		"Expected 1 diagnostic, but found ${stream.diagnostics.size}: ${stream.diagnostics}"
	}
	val diagnostic = stream.diagnostics.single()
	assertEquals(code, diagnostic.code)
	assertEquals(startOffset, diagnostic.startOffset)
	assertEquals(width, diagnostic.width)
}

internal fun SyntaxStream.dumpTree(source: String, includeTrivia: Boolean = false): String {
	val lines = mutableListOf<String>()
	var offset = 0

	fun visit(cursor: SyntaxStreamCursor, depth: Int) {
		val indent = "  ".repeat(depth)
		when (val event = cursor.event) {
			is TokenEvent -> {
				val start = offset
				offset += event.width
				if (!includeTrivia && event.kind.isLayoutTrivia) return
				if (event.isSynthetic) {
					lines += "$indent${event.kind} [synthetic]"
				} else {
					val escaped = source.substring(start, offset)
						.replace("\\", "\\\\")
						.replace("\"", "\\\"")
						.replace("\n", "\\n")
						.replace("\r", "\\r")
						.replace("\t", "\\t")
					lines += "$indent${event.kind} \"$escaped\""
				}
			}

			is NodeEvent -> {
				lines += "$indent${event.kind}"
				if (cursor.down()) {
					do {
						visit(cursor, depth + 1)
					} while (cursor.forward())
					cursor.up()
				}
			}
		}
	}

	visit(cursor(), depth = 0)
	return lines.joinToString("\n")
}