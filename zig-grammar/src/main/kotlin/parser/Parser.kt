package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.text.TextStream

object Parser {
	/**
	 * Parses source text from [stream] into a [SyntaxStream] with collected diagnostics.
	 */
	fun parseSyntax(stream: TextStream): SyntaxStream {
		val state = ParserState(stream)

		return parseFile(state)
	}

	private fun parseFile(state: ParserState): SyntaxStream {
		val rootMark = state.startRoot()

		while (!state.atEnd()) {
			state.bump()
		}

		return state.finishRoot(rootMark, NodeKind.File)
	}
}