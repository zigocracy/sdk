package com.zigocracy.sdk.zig.zon

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertInstanceOf
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import kotlin.text.unicode.CodePoint

class ZonAstTest {

	private fun parseZonAst(source: String): ZonDocument =
		Parser.parseZon(StringTextStream(source)).toZonAst(source)

	@Nested
	inner class OfficialCorpus {

		@TestFactory
		fun `parses every official Zig ZON test file without diagnostics`() =
			Files.list(Path.of("src", "test", "resources", "zig-official-zon-test"))
				.use { stream ->
					stream
						.filter { it.toString().endsWith(".zon") }
						.sorted()
						.toList()
				}
				.map { file ->
					dynamicTest(file.fileName.toString()) {
						val source = Files.readString(file)
						val stream = Parser.parseZon(StringTextStream(source))
						val doc = stream.toZonAst(source)
						assertTrue(
							stream.diagnostics.isEmpty(),
							"Unexpected syntax diagnostics in ${file.fileName}: ${stream.diagnostics}",
						)
						assertTrue(
							doc.astDiagnostics.isEmpty(),
							"Unexpected ZON diagnostics in ${file.fileName}: ${doc.astDiagnostics}",
						)
						assertTrue(
							doc.root !is ZonError,
							"Root value should not be ZonError for ${file.fileName}",
						)
					}
				}
	}

	@Nested
	inner class Values {

		@Test
		fun `decodes build zig zon manifest into typed ZonStruct`() {
			val source = """
				.{
					.name = .zigocracy,
					.version = "0.1.0",
					.minimum_zig_version = "0.16.0",
					.dependencies = .{},
					.paths = .{ "build.zig", "src" },
				}
			""".trimIndent()
			val doc = parseZonAst(source)

			assertTrue(doc.astDiagnostics.isEmpty())
			val struct = assertInstanceOf<ZonStruct>(doc.root)
			assertEquals("zigocracy", assertInstanceOf<ZonEnumLiteral>(struct["name"]).name)
			assertEquals("0.1.0", assertInstanceOf<ZonString>(struct["version"]).value)
			assertEquals("0.16.0", assertInstanceOf<ZonString>(struct["minimum_zig_version"]).value)
			assertInstanceOf<ZonEmpty>(struct["dependencies"])

			val paths = assertInstanceOf<ZonTuple>(struct["paths"])
			assertEquals(["build.zig", "src"], paths.elements.map { assertInstanceOf<ZonString>(it).value })
		}

		@Test
		fun `decodes null and booleans`() {
			assertInstanceOf<ZonNull>(parseZonAst("null").root)
			assertEquals(true, assertInstanceOf<ZonBoolean>(parseZonAst("true").root).value)
			assertEquals(false, assertInstanceOf<ZonBoolean>(parseZonAst("false").root).value)
		}

		@Test
		fun `decodes signed integers and finite floats`() {
			assertEquals(BigInteger.valueOf(-42), assertInstanceOf<ZonInteger>(parseZonAst("-42").root).value)
			val negZero = assertInstanceOf<ZonFloat.Finite>(parseZonAst("-0.0").root).value
			assertEquals(0, BigDecimal("-0.0").compareTo(negZero))
		}

		@Test
		fun `decodes special float identifiers inf, -inf, and nan`() {
			assertEquals(false, assertInstanceOf<ZonFloat.Infinity>(parseZonAst("inf").root).isNegative)
			assertEquals(true, assertInstanceOf<ZonFloat.Infinity>(parseZonAst("-inf").root).isNegative)
			assertInstanceOf<ZonFloat.NaN>(parseZonAst("nan").root)
		}

		@Test
		fun `decodes supplementary Unicode character literals`() {
			assertEquals(CodePoint(0x1F980), assertInstanceOf<ZonChar>(parseZonAst("'🦀'").root).value)
		}

		@TestFactory
		fun `decodes multiline strings across line endings`() = listOf(
			"LF" to "\n",
			"CRLF" to "\r\n",
			"CR" to "\r",
		).map { (label, nl) ->
			dynamicTest(label) {
				val doc = parseZonAst("\\\\first${nl}\\\\second")
				assertTrue(doc.astDiagnostics.isEmpty())
				assertEquals("first\nsecond", assertInstanceOf<ZonString>(doc.root).value)
			}
		}

		@Test
		fun `decodes quoted identifiers for enum literals and struct field names`() {
			val doc = parseZonAst(""".{ .@"kebab-key" = .@"enum-val" }""")

			assertTrue(doc.astDiagnostics.isEmpty())
			val struct = assertInstanceOf<ZonStruct>(doc.root)
			assertEquals("enum-val", assertInstanceOf<ZonEnumLiteral>(struct["kebab-key"]).name)
		}
	}

	@Nested
	inner class Validation {

		@TestFactory
		fun `reports ZON diagnostics for disallowed constructs`() = listOf(
			Triple("negative zero int", "-0", DiagnosticCode.ZonError.NegativeZero),
			Triple("negative nan", "-nan", DiagnosticCode.ZonError.NegativeNaN),
			Triple("null byte in enum literal", """.@"a\x00b"""", DiagnosticCode.ZonError.NullByteInIdentifier),
			Triple("null byte in field name", """.{ .@"a\x00b" = 1 }""", DiagnosticCode.ZonError.NullByteInIdentifier),
			Triple("duplicate struct field", ".{ .a = 1, .a = 2 }", DiagnosticCode.ZonError.DuplicateField("a")),
			Triple("mixed struct and tuple", ".{ .a = 1, 2 }", DiagnosticCode.ZonError.MixedContainerEntries),
			Triple("non-UTF-8 string", """"\xFF"""", DiagnosticCode.ZonError.InvalidUtf8String),
			Triple("binary expression", "1 + 2", DiagnosticCode.ZonError.UnsupportedExpression),
			Triple("if expression", "if (true) 1 else 2", DiagnosticCode.ZonError.UnsupportedExpression),
			Triple("identifier reference", "some_var", DiagnosticCode.ZonError.UnsupportedExpression),
			Triple("logical not", "!true", DiagnosticCode.ZonError.UnsupportedExpression),
		).map { (label, source, expectedCode) ->
			dynamicTest(label) {
				val doc = parseZonAst(source)
				assertEquals([expectedCode], doc.astDiagnostics.map { it.code })
			}
		}

		@Test
		fun `still validates field value when field name is invalid`() {
			val doc = parseZonAst(""".{ .@"a\x00b" = -0 }""")

			assertEquals(
				[DiagnosticCode.ZonError.NullByteInIdentifier, DiagnosticCode.ZonError.NegativeZero],
				doc.astDiagnostics.map { it.code },
			)
		}
	}
}