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
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * Parses [source] with [Parser.parseSyntax] and asserts all [SyntaxStream] structural invariants.
 */
internal fun parseSource(source: String): SyntaxStream {
	val stream = Parser.parseSyntax(StringTextStream(source))
	assertSyntaxStreamInvariants(stream, source)
	return stream
}

/**
 * Verifies all geometric and structural invariants of [stream] against [source]:
 * 1. Total token width equals [source] length (lossless).
 * 2. The last event is a single root [NodeEvent] spanning the entire event array.
 * 3. Every [TokenEvent] has `width == 0` when synthetic and `width > 0` otherwise.
 * 4. Every [NodeEvent]'s `slotCount` cleanly partitions its direct children with no overlap.
 * 5. Every diagnostic span lies within `0..source.length`.
 */
internal fun assertSyntaxStreamInvariants(stream: SyntaxStream, source: String) {
	val events = stream.events
	assertAll(
		{
			assertEquals(source.length, stream.computeTotalWidth()) {
				"Stream width must match source length."
			}
		},
		{
			assertTrue(events.isNotEmpty()) { "SyntaxStream must contain at least a root NodeEvent." }
			val root = events.last()
			assertTrue(root is NodeEvent) { "Last event must be the root NodeEvent, found $root." }
			assertEquals(events.size - 1, (root as NodeEvent).slotCount) {
				"Root NodeEvent.slotCount must cover all preceding events."
			}
		},
		{
			for (i in events.indices) {
				when (val event = events[i]) {
					is TokenEvent -> if (event.isSynthetic) {
						assertEquals(0, event.width) { "Synthetic token at $i must have width 0." }
					} else {
						assertTrue(event.width > 0) { "Real token at $i must have positive width." }
					}

					is NodeEvent -> {
						val start = i - event.slotCount
						assertTrue(event.slotCount >= 0 && start >= 0) {
							"NodeEvent at $i has invalid slotCount=${event.slotCount}."
						}
						var childIdx = i - 1
						while (childIdx >= start) {
							val child = events[childIdx]
							childIdx -= if (child is NodeEvent) child.slotCount + 1 else 1
						}
						assertEquals(start - 1, childIdx) {
							"NodeEvent at $i (slotCount=${event.slotCount}) has misaligned children."
						}
					}
				}
			}
		},
		{
			for (diag in stream.diagnostics) {
				assertTrue(diag.startOffset in 0..source.length) {
					"Diagnostic startOffset ${diag.startOffset} out of bounds for length ${source.length}."
				}
				assertTrue(diag.width >= 0 && diag.startOffset + diag.width <= source.length) {
					"Diagnostic span [${diag.startOffset}, ${diag.startOffset + diag.width}) exceeds length ${source.length}."
				}
			}
		},
	)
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
	assertSyntaxStreamInvariants(stream, source)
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