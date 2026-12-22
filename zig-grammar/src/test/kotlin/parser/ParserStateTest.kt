package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.syntax.NodeEvent
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.TokenEvent
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class ParserStateTest {

	private fun stateOf(source: String): ParserState = ParserState(StringTextStream(source))

	@Nested
	inner class LookaheadAndTrivia {

		@Test
		fun `skips layout trivia while peeking ahead across multiple tokens`() {
			val state = stateOf("// header\n  const   x = 1;")

			assertFalse(state.atEnd())
			assertEquals(TokenKind.ConstKeyword, state.current())
			assertEquals(TokenKind.ConstKeyword, state.peek(0))
			assertEquals(TokenKind.Identifier, state.peek(1))
			assertEquals(TokenKind.Assign, state.peek(2))
			assertEquals(TokenKind.IntegerLiteral, state.peek(3))
			assertEquals(TokenKind.Semicolon, state.peek(4))
			assertNull(state.peek(5))

			// Read-only lookahead must not advance the current position
			assertEquals(TokenKind.ConstKeyword, state.current())
		}

		@Test
		fun `keeps doc comments and top-level doc comments visible to grammar rules`() {
			val state = stateOf("//! module docs\n// regular comment\n/// item docs\nconst x;")

			assertEquals(TokenKind.TopLevelDocComment, state.current())
			assertEquals(TokenKind.DocComment, state.peek(1))
			assertEquals(TokenKind.ConstKeyword, state.peek(2))
			assertEquals(TokenKind.Identifier, state.peek(3))
		}

		@Test
		fun `handles long runs of layout trivia without lookahead limit`() {
			val manyTriviaLines = buildString {
				repeat(20) { i -> append("  // comment $i\n") }
				append("const")
			}
			val state = stateOf(manyTriviaLines)

			assertEquals(TokenKind.ConstKeyword, state.current())
			assertNull(state.peek(1))
		}

		@Test
		fun `rejects negative lookahead distance`() {
			val state = stateOf("const x = 1;")

			assertThrows(IllegalArgumentException::class.java) {
				state.peek(-1)
			}
		}
	}

	@Nested
	inner class RootEntryPoints {

		@Test
		fun `captures leading and trailing layout trivia inside the root node`() {
			val source = "  // before\nconst x;\n// after  "
			val state = stateOf(source)

			val root = state.startRoot()
			while (!state.atEnd()) {
				state.bump()
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(TokenKind.Whitespace, stream.events.first().kind)
			assertEquals(NodeKind.File, stream.events.last().kind)
			// Last event before the root node should be the trailing comment
			assertEquals(TokenKind.Comment, stream.events[stream.events.lastIndex - 1].kind)
		}

		@Test
		fun `produces a valid empty root for empty input`() {
			val state = stateOf("")

			assertTrue(state.atEnd())
			assertNull(state.current())

			val root = state.startRoot()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(listOf(NodeEvent(NodeKind.File, slotCount = 0)), stream.events)
			assertEquals(0, stream.computeTotalWidth())
			assertFalse(stream.cursor().down())
		}

		@Test
		fun `captures trivia-only input inside the root node`() {
			val source = "  // just a comment\n  "
			val state = stateOf(source)

			assertTrue(state.atEnd())

			val root = state.startRoot()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(NodeKind.File, stream.events.last().kind)
			assertTrue(stream.cursor().down())
		}
	}

	@Nested
	inner class RegularNodeBoundaries {

		@Test
		fun `leaves leading layout trivia outside a regular node on its parent`() {
			val source = "  const x;"
			val state = stateOf(source)

			val root = state.startRoot()
			val decl = state.start()
			state.bump() // const
			state.bump() // x
			state.bump() // ;
			state.finish(decl, NodeKind.VarDeclaration)
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())

			val cursor = stream.cursor()
			assertEquals(NodeKind.File, cursor.event.kind)

			// First child of File is the leading whitespace, not part of VarDeclaration
			assertTrue(cursor.down())
			assertEquals(TokenEvent(TokenKind.Whitespace, width = 2), cursor.event)

			// Second child of File is VarDeclaration starting directly with `const`
			assertTrue(cursor.forward())
			assertEquals(NodeKind.VarDeclaration, cursor.event.kind)
			assertTrue(cursor.down())
			assertEquals(TokenKind.ConstKeyword, cursor.event.kind)
		}

		@Test
		fun `supports nested rules and abandoning an unused mark`() {
			val source = "const x = 1;"
			val state = stateOf(source)

			val root = state.startRoot()
			val decl = state.start()
			state.bump() // const
			state.bump() // x
			state.bump() // =

			// Open a speculative mark and intentionally skip finish() on it
			@Suppress("UNUSED_VARIABLE")
			val abandonedMark = state.start()
			val literal = state.start()
			state.bump() // 1
			state.finish(literal, NodeKind.LiteralExpression)

			state.bump() // ;
			state.finish(decl, NodeKind.VarDeclaration)
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			val nodeKinds = stream.events.filterIsInstance<NodeEvent>().map { it.kind }
			assertEquals(
				listOf(NodeKind.LiteralExpression, NodeKind.VarDeclaration, NodeKind.File),
				nodeKinds
			)
		}

		@Test
		fun `supports closing the same mark multiple times for left-recursive chains`() {
			val source = "a.b"
			val state = stateOf(source)

			val root = state.startRoot()
			val lhs = state.start()
			state.bump() // a
			state.finish(lhs, NodeKind.IdentifierExpression)

			state.bump() // .
			state.bump() // b
			state.finish(lhs, NodeKind.PlaceholderExpression)

			val stream = state.finishRoot(root, NodeKind.File)

			val cursor = stream.cursor()
			assertTrue(cursor.down())
			assertEquals(NodeKind.PlaceholderExpression, cursor.event.kind)
			assertEquals(3, stream.computeWidthAt(cursor.index))

			// Children of the outer left-recursive node: IdentifierExpression("a"), ".", "b"
			assertTrue(cursor.down())
			assertEquals(NodeKind.IdentifierExpression, cursor.event.kind)
			assertEquals(1, stream.computeWidthAt(cursor.index))

			assertTrue(cursor.forward())
			assertEquals(TokenKind.Dot, cursor.event.kind)

			assertTrue(cursor.forward())
			assertEquals(TokenKind.Identifier, cursor.event.kind)
			assertFalse(cursor.forward())
		}

		@Test
		fun `handles an empty regular node without breaking cursor navigation`() {
			val source = "const"
			val state = stateOf(source)

			val root = state.startRoot()
			val emptyExpr = state.start()
			state.finish(emptyExpr, NodeKind.PlaceholderExpression)
			state.bump() // const
			val stream = state.finishRoot(root, NodeKind.File)

			val cursor = stream.cursor()
			assertTrue(cursor.down())
			assertEquals(NodeEvent(NodeKind.PlaceholderExpression, slotCount = 0), cursor.event)
			assertEquals(0, stream.computeWidthAt(cursor.index))
			assertFalse(cursor.down())

			assertTrue(cursor.forward())
			assertEquals(TokenKind.ConstKeyword, cursor.event.kind)
		}

		@Test
		fun `node helper opens and closes a boundary even on early return`() {
			val source = "  42"
			val state = stateOf(source)

			fun parseWithEarlyReturn() {
				state.node(NodeKind.LiteralExpression) {
					state.bump()
					return
				}
			}

			val root = state.startRoot()
			parseWithEarlyReturn()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			val cursor = stream.cursor()
			assertTrue(cursor.down())
			assertEquals(TokenKind.Whitespace, cursor.event.kind)
			assertTrue(cursor.forward())
			assertEquals(NodeEvent(NodeKind.LiteralExpression, slotCount = 1), cursor.event)
		}
	}

	@Nested
	inner class TokenConsumption {

		@Test
		fun `eat consumes matching token and leaves stream untouched on mismatch`() {
			val source = "  const x"
			val state = stateOf(source)

			val root = state.startRoot()

			// Mismatch must not consume tokens or flush leading trivia prematurely
			assertFalse(state.eat(TokenKind.VarKeyword))
			assertEquals(TokenKind.ConstKeyword, state.current())

			val decl = state.start()
			assertTrue(state.eat(TokenKind.ConstKeyword))
			assertTrue(state.eat(TokenKind.Identifier))
			state.finish(decl, NodeKind.VarDeclaration)

			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			val cursor = stream.cursor()
			assertTrue(cursor.down())
			assertEquals(TokenKind.Whitespace, cursor.event.kind)
			assertTrue(cursor.forward())
			assertEquals(NodeKind.VarDeclaration, cursor.event.kind)
		}

		@Test
		fun `bump returns null at EOF without adding extra events`() {
			val state = stateOf("x")

			val root = state.startRoot()
			assertEquals(TokenKind.Identifier, state.bump())
			assertTrue(state.atEnd())
			assertNull(state.bump())
			assertNull(state.bump())

			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(
				listOf(
					TokenEvent(TokenKind.Identifier, width = 1),
					NodeEvent(NodeKind.File, slotCount = 1),
				),
				stream.events
			)
		}

		@Test
		fun `forwards lexer diagnostics to the built stream`() {
			val source = "  \"unterminated"
			val state = stateOf(source)

			val root = state.startRoot()
			assertEquals(TokenKind.StringLiteral, state.bump())
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(1, stream.diagnostics.size)
			val diagnostic = stream.diagnostics.single()
			assertEquals(DiagnosticCode.StringError.UnterminatedString, diagnostic.code)
			assertEquals(source.length, diagnostic.startOffset)
			assertEquals(0, diagnostic.width)
		}
	}

	@Nested
	inner class ErrorRecovery {

		@Test
		fun `expect inserts a synthetic token at the end of the previous token without consuming the next construct`() {
			val source = "const x = 1\nconst y = 2;"
			val state = stateOf(source)

			val root = state.startRoot()
			val firstDecl = state.start()
			state.bump() // const
			state.bump() // x
			state.bump() // =
			state.bump() // 1
			state.expect(TokenKind.Semicolon)
			state.finish(firstDecl, NodeKind.VarDeclaration)

			// The next declaration's keyword must remain untouched for the caller
			assertEquals(TokenKind.ConstKeyword, state.current())

			val secondDecl = state.start()
			while (!state.atEnd()) state.bump()
			state.finish(secondDecl, NodeKind.VarDeclaration)

			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.diagnostics.size)
			val diagnostic = stream.diagnostics.single()
			assertEquals(DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon), diagnostic.code)
			assertEquals("const x = 1".length, diagnostic.startOffset)
			assertEquals(0, diagnostic.width)

			// Synthetic semicolon is inside the first declaration, before the newline
			val cursor = stream.cursor()
			assertTrue(cursor.down())
			assertEquals(NodeKind.VarDeclaration, cursor.event.kind)

			assertTrue(cursor.down())
			while (cursor.forward()) {
				// walk to the last child of the first declaration
			}
			val syntheticSemi = assertInstanceOf<TokenEvent>(cursor.event)
			assertTrue(syntheticSemi.isSynthetic)
			assertEquals(TokenKind.Semicolon, syntheticSemi.kind)

			assertTrue(cursor.up())
			assertTrue(cursor.forward())
			assertEquals(TokenKind.Newline, cursor.event.kind)
		}

		@Test
		fun `expect wraps a single unexpected non-barrier token and consumes the expected token`() {
			val source = "const x = = 5;"
			val state = stateOf(source)

			val root = state.startRoot()
			val decl = state.start()
			state.bump() // const
			state.bump() // x
			state.expect(TokenKind.Assign) // matches first '='
			state.expect(TokenKind.IntegerLiteral) // skips second '=' into UnexpectedTokens, consumes '5'
			state.expect(TokenKind.Semicolon)
			state.finish(decl, NodeKind.VarDeclaration)

			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.diagnostics.size)
			val diagnostic = stream.diagnostics.single()
			assertEquals(DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Assign), diagnostic.code)
			assertEquals(source.lastIndexOf('='), diagnostic.startOffset)
			assertEquals(1, diagnostic.width)

			assertTrue(stream.events.any { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
		}

		@Test
		fun `expect does not skip a token protected by an active barrier`() {
			val source = "const x\nconst ;"
			val state = stateOf(source)
			val barrier = TokenSet.of(TokenKind.ConstKeyword)

			val root = state.startRoot()
			state.withBarrier(barrier) {
				val decl = state.start()
				state.bump() // const
				state.bump() // x
				// peek(1) is ';', but current 'const' is protected by the barrier
				state.expect(TokenKind.Semicolon)
				state.finish(decl, NodeKind.VarDeclaration)
			}

			assertEquals(TokenKind.ConstKeyword, state.current())
			while (!state.atEnd()) state.bump()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				stream.diagnostics.single().code
			)
			assertFalse(stream.events.any { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
		}

		@Test
		fun `suppresses cascading diagnostics until a valid token is consumed`() {
			val source = "const x = \nconst y = 2"
			val state = stateOf(source)

			val root = state.startRoot()

			val firstDecl = state.start()
			state.bump() // const
			state.bump() // x
			state.bump() // =
			state.emitPlaceholder(NodeKind.PlaceholderExpression, DiagnosticCode.ParserError.ExpectedExpression)
			state.expect(TokenKind.Semicolon) // cascading diagnostic suppressed, synthetic ';' still emitted
			state.finish(firstDecl, NodeKind.VarDeclaration)

			val secondDecl = state.start()
			state.bump() // const -> clears recovery suppression
			state.bump() // y
			state.bump() // =
			state.bump() // 2
			state.expect(TokenKind.Semicolon) // new independent error is reported
			state.finish(secondDecl, NodeKind.VarDeclaration)

			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(2, stream.diagnostics.size)
			assertEquals(DiagnosticCode.ParserError.ExpectedExpression, stream.diagnostics[0].code)
			assertEquals("const x =".length, stream.diagnostics[0].startOffset)
			assertEquals(DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon), stream.diagnostics[1].code)
			assertEquals(source.length, stream.diagnostics[1].startOffset)
		}

		@Test
		fun `withBarrier restores outer barriers even on early return`() {
			val state = stateOf("const ;")
			val outerBarrier = TokenSet.of(TokenKind.VarKeyword)
			val innerBarrier = TokenSet.of(TokenKind.ConstKeyword)

			fun enterAndReturnEarly() {
				state.withBarrier(outerBarrier) {
					state.withBarrier(innerBarrier) {
						return
					}
				}
			}

			enterAndReturnEarly()

			// After returning, ConstKeyword is no longer protected, so single-token deletion applies
			val root = state.startRoot()
			state.expect(TokenKind.Semicolon)
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.UnexpectedToken(TokenKind.ConstKeyword),
				stream.diagnostics.single().code
			)
		}
	}

	@Nested
	inner class ListRecovery {

		@Test
		fun `repeatUntil groups consecutive unexpected tokens into one node and resumes on syncOn`() {
			val source = "@ # $ const y;"
			val state = stateOf(source)
			val memberStart = TokenSet.of(TokenKind.ConstKeyword)

			val root = state.startRoot()
			state.repeatUntil(stop = TokenSet.EMPTY, syncOn = memberStart) {
				if (state.current() == TokenKind.ConstKeyword) {
					val decl = state.start()
					state.bump() // const
					state.expect(TokenKind.Identifier)
					state.expect(TokenKind.Semicolon)
					state.finish(decl, NodeKind.VarDeclaration)
				}
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.events.count { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
			assertEquals(1, stream.events.count { it is NodeEvent && it.kind == NodeKind.VarDeclaration })

			assertEquals(1, stream.diagnostics.size)
			val diagnostic = stream.diagnostics.single()
			assertEquals(DiagnosticCode.ParserError.UnexpectedToken(TokenKind.UnrecognizedToken), diagnostic.code)
			assertEquals(0, diagnostic.startOffset)
			assertEquals("@ # $".length, diagnostic.width)
		}

		@Test
		fun `repeatUntil exits without consuming tokens owned by an outer barrier`() {
			val source = "{ const a; pub }"
			val state = stateOf(source)
			val outerDeclStart = TokenSet.of(TokenKind.PubKeyword)
			val stmtStart = TokenSet.of(TokenKind.ConstKeyword)

			val root = state.startRoot()
			state.withBarrier(outerDeclStart) {
				state.expect(TokenKind.LeftBrace)
				state.repeatUntil(stop = TokenSet.of(TokenKind.RightBrace), syncOn = stmtStart) {
					if (state.current() == TokenKind.ConstKeyword) {
						val decl = state.start()
						state.bump() // const
						state.expect(TokenKind.Identifier)
						state.expect(TokenKind.Semicolon)
						state.finish(decl, NodeKind.VarDeclaration)
					}
				}
				state.expect(TokenKind.RightBrace)
			}

			// 'pub' belongs to the outer barrier and must remain available to the caller
			assertEquals(TokenKind.PubKeyword, state.current())
			while (!state.atEnd()) state.bump()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertFalse(stream.events.any { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				stream.diagnostics.single().code
			)
		}

		@Test
		fun `repeatUntil keeps balanced nested brackets together while skipping unexpected tokens`() {
			val source = "(1, 2) const y;"
			val state = stateOf(source)
			val memberStart = TokenSet.of(TokenKind.ConstKeyword)

			val root = state.startRoot()
			// RightParen is in stop, but the ')' closing '(1, 2)' must not stop the garbage skip early
			state.repeatUntil(stop = TokenSet.of(TokenKind.RightParen), syncOn = memberStart) {
				if (state.current() == TokenKind.ConstKeyword) {
					val decl = state.start()
					state.bump() // const
					state.expect(TokenKind.Identifier)
					state.expect(TokenKind.Semicolon)
					state.finish(decl, NodeKind.VarDeclaration)
				}
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.events.count { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
			assertEquals(1, stream.events.count { it is NodeEvent && it.kind == NodeKind.VarDeclaration })
			assertEquals(1, stream.diagnostics.size)
			val diagnostic = stream.diagnostics.single()
			assertEquals(DiagnosticCode.ParserError.UnexpectedToken(TokenKind.LeftParen), diagnostic.code)
			assertEquals(0, diagnostic.startOffset)
			assertEquals("(1, 2)".length, diagnostic.width)
		}

		private fun assertSkippedSpan(
			source: String,
			expectedSkipped: String,
			expectedNext: TokenKind?,
			recoveryStop: TokenSet,
		) {
			val state = stateOf(source)
			val root = state.startRoot()
			state.wrapUnexpectedTokens(recoveryStop)
			assertEquals(expectedNext, state.current())
			while (!state.atEnd()) state.bump()
			val stream = state.finishRoot(root, NodeKind.File)

			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.diagnostics.size)
			assertEquals(expectedSkipped.length, stream.diagnostics.single().width)
		}

		@Test
		fun `resets unclosed parens on semicolon and resumes on next statement`() {
			assertSkippedSpan(
				source = "== ((1, 2; const y;",
				expectedSkipped = "== ((1, 2;",
				expectedNext = TokenKind.ConstKeyword,
				recoveryStop = TokenSet.of(TokenKind.RightBrace, TokenKind.ConstKeyword),
			)
		}

		@Test
		fun `stops unclosed parens at enclosing right brace and top-level pub`() {
			assertSkippedSpan(
				source = "== ((1, 2 } pub",
				expectedSkipped = "== ((1, 2",
				expectedNext = TokenKind.RightBrace,
				recoveryStop = TokenSet.of(TokenKind.RightBrace, TokenKind.PubKeyword),
			)
			assertSkippedSpan(
				source = "== ((1, 2\npub const y;",
				expectedSkipped = "== ((1, 2",
				expectedNext = TokenKind.PubKeyword,
				recoveryStop = TokenSet.of(TokenKind.PubKeyword, TokenKind.ConstKeyword),
			)
		}

		@Test
		fun `tracks paren, bracket, and brace depths independently`() {
			assertSkippedSpan(
				source = "== (1, 2] ) const y;",
				expectedSkipped = "== (1, 2] )",
				expectedNext = TokenKind.ConstKeyword,
				recoveryStop = TokenSet.of(TokenKind.RightParen, TokenKind.ConstKeyword),
			)
		}

		@Test
		fun `keeps semicolons inside nested braces intact while skipping`() {
			assertSkippedSpan(
				source = "== ({ const a = 1; }) const y;",
				expectedSkipped = "== ({ const a = 1; })",
				expectedNext = TokenKind.ConstKeyword,
				recoveryStop = TokenSet.of(TokenKind.RightParen, TokenKind.ConstKeyword),
			)
		}

		@Test
		fun `repeatUntil terminates even when parseElement consumes nothing`() {
			val source = "foo bar"
			val state = stateOf(source)

			val root = state.startRoot()
			state.repeatUntil(stop = TokenSet.EMPTY) {
				// Deliberately consume nothing to verify guaranteed progress
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertTrue(state.atEnd())
			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.events.count { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Identifier),
				stream.diagnostics.single().code
			)
		}

		@Test
		fun `repeatUntil consumes at least one token when stalled on a sync token`() {
			val source = "foo bar"
			val state = stateOf(source)
			val identSync = TokenSet.of(TokenKind.Identifier)

			val root = state.startRoot()
			state.repeatUntil(stop = TokenSet.EMPTY, syncOn = identSync) {
				// Deliberately consume nothing even though current() is in syncOn
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertTrue(state.atEnd())
			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(2, stream.events.count { it is NodeEvent && it.kind == NodeKind.UnexpectedTokens })
		}

		@Test
		fun `delimited skips a stray token before opener and still parses body`() {
			val source = "foo (bar)"
			val state = stateOf(source)
			var bodyRan = false

			val root = state.startRoot()
			state.delimited(TokenKind.LeftParen, TokenKind.RightParen) {
				bodyRan = true
				assertEquals(TokenKind.Identifier, state.current())
				state.bump()
			}
			val stream = state.finishRoot(root, NodeKind.File)

			assertTrue(bodyRan)
			assertTrue(state.atEnd())
			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Identifier),
				stream.diagnostics.single().code,
			)
		}

		@Test
		fun `delimited inserts synthetic pair on missing opener without stealing enclosing closer`() {
			val source = ")"
			val state = stateOf(source)
			var bodyRan = false

			val root = state.startRoot()
			state.withBarrier(TokenSet.of(TokenKind.RightParen)) {
				state.delimited(TokenKind.LeftParen, TokenKind.RightParen) {
					bodyRan = true
				}
			}
			assertEquals(TokenKind.RightParen, state.current())
			state.bump()
			val stream = state.finishRoot(root, NodeKind.File)

			assertFalse(bodyRan)
			assertEquals(source.length, stream.computeTotalWidth())
			assertEquals(1, stream.diagnostics.size)
			assertEquals(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
				stream.diagnostics.single().code,
			)
			val syntheticTokens = stream.events.filterIsInstance<TokenEvent>().filter { it.isSynthetic }
			assertEquals(listOf(TokenKind.LeftParen, TokenKind.RightParen), syntheticTokens.map { it.kind })
		}
	}
}