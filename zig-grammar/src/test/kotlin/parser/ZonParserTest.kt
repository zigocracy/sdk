package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.cst.CstNode
import com.zigocracy.sdk.zig.cst.toCst
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ZonParserTest {

	private fun parseZon(source: String): SyntaxStream {
		val stream = Parser.parseZon(StringTextStream(source))
		assertSyntaxStreamInvariants(stream, source)
		return stream
	}

	private fun SyntaxStream.rootChildNodes(): List<CstNode> =
		toCst().children.filterIsInstance<CstNode>()

	@Nested
	inner class ValidZon {

		@Test
		fun `parses a build zig zon struct with comments`() {
			val source = """
				// Package manifest
				.{
					.name = .zigocracy,
					.version = "0.1.0",
					.minimum_zig_version = "0.16.0",
					.dependencies = .{},
					.paths = .{ "build.zig", "src" },
				}
				// Trailing comment
			""".trimIndent()
			val stream = parseZon(source)

			assertTrue(stream.diagnostics.isEmpty())
			assertEquals(NodeKind.File, stream.toCst().kind)
			assertEquals([NodeKind.InitializerExpression], stream.rootChildNodes().map { it.kind })
		}

		@Test
		fun `parses primitive and special numeric ZON roots`() {
			val samples = listOf(
				"true" to NodeKind.IdentifierExpression,
				"false" to NodeKind.IdentifierExpression,
				"null" to NodeKind.IdentifierExpression,
				"inf" to NodeKind.IdentifierExpression,
				"nan" to NodeKind.IdentifierExpression,
				"-inf" to NodeKind.UnaryExpression,
				"-42" to NodeKind.UnaryExpression,
				"'a'" to NodeKind.LiteralExpression,
				".@\"quoted-enum\"" to NodeKind.DotIdentifierExpression,
				".{}" to NodeKind.InitializerExpression,
			)

			for ((source, expectedKind) in samples) {
				val stream = parseZon(source)
				assertTrue(stream.diagnostics.isEmpty(), "Expected no diagnostics for: $source")
				assertEquals([expectedKind], stream.rootChildNodes().map { it.kind }, "Root child for: $source")
			}
		}

		@Test
		fun `parses multiline string as root ZON expression`() {
			val source = """
				\\line one
				\\line two
			""".trimIndent()
			val stream = parseZon(source)

			assertTrue(stream.diagnostics.isEmpty())
			assertEquals([NodeKind.LiteralExpression], stream.rootChildNodes().map { it.kind })
		}
	}

	@Nested
	inner class Recovery {

		@Test
		fun `reports expected expression on empty file`() {
			val stream = parseZon("")

			assertEquals([NodeKind.PlaceholderExpression], stream.rootChildNodes().map { it.kind })
			assertEquals([DiagnosticCode.ParserError.ExpectedExpression], stream.diagnostics.map { it.code })
		}

		@Test
		fun `wraps leading garbage and still parses the root expression`() {
			val stream = parseZon("; .{ .a = 1 }")

			assertEquals(
				[NodeKind.UnexpectedTokens, NodeKind.InitializerExpression],
				stream.rootChildNodes().map { it.kind },
			)
			assertEquals(
				[DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Semicolon)],
				stream.diagnostics.map { it.code },
			)
		}

		@Test
		fun `wraps leading doc comments and still parses the root expression`() {
			val docCases = listOf(
				"/// doc\n.{ .a = 1 }" to TokenKind.DocComment,
				"//! top doc\n.{ .a = 1 }" to TokenKind.TopLevelDocComment,
			)

			for ((source, expectedToken) in docCases) {
				val stream = parseZon(source)
				assertEquals(
					[NodeKind.UnexpectedTokens, NodeKind.InitializerExpression],
					stream.rootChildNodes().map { it.kind },
				)
				assertEquals(
					[DiagnosticCode.ParserError.UnexpectedToken(expectedToken)],
					stream.diagnostics.map { it.code },
				)
			}
		}

		@Test
		fun `wraps trailing tokens after the root expression`() {
			val stream = parseZon(".{ .a = 1 } extra ;")

			assertEquals(
				[NodeKind.InitializerExpression, NodeKind.UnexpectedTokens],
				stream.rootChildNodes().map { it.kind },
			)
			assertEquals(
				[DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Identifier)],
				stream.diagnostics.map { it.code },
			)
		}

		@Test
		fun `recovers when file contains only unexpected tokens`() {
			val stream = parseZon("; ;")

			assertEquals(
				[NodeKind.UnexpectedTokens, NodeKind.PlaceholderExpression],
				stream.rootChildNodes().map { it.kind },
			)
			assertEquals(
				[DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Semicolon)],
				stream.diagnostics.map { it.code },
			)
		}
	}
}