package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.parser.rules.EXPRESSION_START
import com.zigocracy.sdk.zig.parser.rules.parseContainerMembers
import com.zigocracy.sdk.zig.parser.rules.parseExpression
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.text.TextStream

object Parser {
	/**
	 * Parses a Zig source file from [stream] into a [SyntaxStream].
	 */
	fun parseSyntax(stream: TextStream): SyntaxStream {
		val state = ParserState(stream)
		val rootMark = state.startRoot()
		state.parseContainerMembers()
		return state.finishRoot(rootMark, NodeKind.File)
	}

	/**
	 * Parses a ZON file (a single root expression followed by EOF) from [stream] into a
	 * [SyntaxStream].
	 */
	fun parseZon(stream: TextStream): SyntaxStream {
		val state = ParserState(stream)
		val rootMark = state.startRoot()
		if (!state.atEnd() && state.current() !in EXPRESSION_START) {
			state.wrapUnexpectedTokens(EXPRESSION_START)
		}
		state.parseExpression()
		if (!state.atEnd()) {
			state.wrapUnexpectedTokens(TokenSet.EMPTY)
		}
		return state.finishRoot(rootMark, NodeKind.File)
	}
}