package com.zigocracy.sdk.zig.literals

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.text.unicode.CodePoint

class LiteralDecoderTest {

	private fun String.quoted(): String = "\"$this\""

	private fun <T> checkCases(
		vararg cases: Triple<String, String, T>,
		assertMatch: (raw: String, expected: T) -> Unit,
	): List<DynamicTest> = cases.map { (label, raw, expected) ->
		dynamicTest(label) { assertMatch(raw, expected) }
	}

	private fun checkRejected(
		vararg cases: Pair<String, String>,
		decode: (String) -> Any?,
	): List<DynamicTest> = cases.map { (label, raw) ->
		dynamicTest(label) { assertNull(decode(raw)) }
	}

	@Nested
	inner class Strings {

		@TestFactory
		fun `decodes valid UTF-8 strings`() = checkCases(
			Triple("empty", "".quoted(), ""),
			Triple("plain ASCII", "hello, world".quoted(), "hello, world"),
			Triple("direct emoji", "🦀".quoted(), "🦀"),
			Triple("simple escapes", """a\nb\rc\td\\e\'f\"g""".quoted(), "a\nb\rc\td\\e'f\"g"),
			Triple("hex ASCII and NUL", """\x41\x00""".quoted(), "A\u0000"),
			Triple("hex multi-byte UTF-8", """\xC3\xA9""".quoted(), "é"),
			Triple("unicode escape", """\u{1F980}""".quoted(), "🦀"),
		) { raw, expected ->
			assertEquals(expected, LiteralDecoder.decodeString(raw))
		}

		@TestFactory
		fun `returns null for malformed or non-UTF-8 strings`() = checkRejected(
			"unterminated" to "\"unterminated",
			"unknown escape" to """\q""".quoted(),
			"short hex escape" to """\x4""".quoted(),
			"signed hex escape" to """\x+1""".quoted(),
			"non-hex escape" to """\xGG""".quoted(),
			"empty unicode escape" to """\u{}""".quoted(),
			"signed unicode escape" to """\u{+41}""".quoted(),
			"surrogate unicode escape" to """\u{D800}""".quoted(),
			"out-of-range unicode escape" to """\u{110000}""".quoted(),
			"non-UTF-8 byte escape" to """\xFF""".quoted(),
			decode = LiteralDecoder::decodeString,
		)

		@Test
		fun `preserves arbitrary byte escapes in raw byte decoding`() {
			assertArrayEquals(
				byteArrayOf(0xFF.toByte(), 0x00, 0x41),
				LiteralDecoder.decodeStringBytes("""\xFF\x00A""".quoted()),
			)
		}

		@TestFactory
		fun `decodes quoted identifiers`() = checkCases(
			Triple("empty", "@" + "".quoted(), ""),
			Triple("hyphenated", "@" + "foo-bar".quoted(), "foo-bar"),
			Triple("embedded NUL byte", "@" + """a\x00b""".quoted(), "a\u0000b"),
		) { raw, expected ->
			assertEquals(expected, LiteralDecoder.decodeQuotedIdentifier(raw))
		}

		@Test
		fun `joins multiline string parts with LF`() {
			assertEquals(
				"first\nsecond\nthird",
				LiteralDecoder.decodeMultilineString(["""\\first""", """\\second""", """\\third"""]),
			)
		}
	}

	@Nested
	inner class Characters {

		@TestFactory
		fun `decodes valid character literals`() = checkCases(
			Triple("ASCII", "'a'", CodePoint('a'.code)),
			Triple("supplementary Unicode", "'🦀'", CodePoint(0x1F980)),
			Triple("simple escape", """'\n'""", CodePoint('\n'.code)),
			Triple("hex escape", """'\x7f'""", CodePoint(0x7F)),
			Triple("unicode escape", """'\u{1F980}'""", CodePoint(0x1F980)),
		) { raw, expected ->
			assertEquals(expected, LiteralDecoder.decodeChar(raw))
		}

		@TestFactory
		fun `returns null for empty, overlong, or malformed character literals`() = checkRejected(
			"empty" to "''",
			"two ASCII chars" to "'ab'",
			"short hex escape" to """'\x7'""",
			"signed hex escape" to """'\x+1'""",
			"signed unicode escape" to """'\u{+41}'""",
			"surrogate unicode escape" to """'\u{DFFF}'""",
			"out-of-range unicode escape" to """'\u{110000}'""",
			"trailing char after escape" to """'\nX'""",
			decode = LiteralDecoder::decodeChar,
		)
	}

	@Nested
	inner class Numbers {

		@TestFactory
		fun `decodes integers across all Zig bases`() = checkCases(
			Triple("zero", "0", BigInteger.ZERO),
			Triple("decimal with underscores", "1_000_000", BigInteger.valueOf(1_000_000)),
			Triple("hexadecimal", "0x2a", BigInteger.valueOf(0x2A)),
			Triple("binary", "0b1010_0101", BigInteger.valueOf(0b1010_0101)),
			Triple("octal", "0o755", BigInteger.valueOf(493)),
			Triple(
				"u128 max",
				"0xffff_ffff_ffff_ffff_ffff_ffff_ffff_ffff",
				BigInteger("340282366920938463463374607431768211455"),
			),
		) { raw, expected ->
			assertEquals(expected, LiteralDecoder.decodeInteger(raw))
		}

		@TestFactory
		fun `returns null for malformed integers`() = checkRejected(
			"empty" to "",
			"prefix only" to "0x",
			"invalid binary digit" to "0b102",
			"invalid octal digit" to "0o8",
			"leading minus" to "-42",
			"leading plus" to "+1",
			"sign after prefix" to "0x-1",
			decode = LiteralDecoder::decodeInteger,
		)

		@TestFactory
		fun `decodes decimal and hexadecimal floats with arbitrary precision`() = checkCases(
			Triple("decimal", "3.14", BigDecimal("3.14")),
			Triple("underscores", "1_000.5_0", BigDecimal("1000.50")),
			Triple("scientific notation", "1e-5", BigDecimal("1e-5")),
			Triple(
				"f128 precision pi",
				"3.14159265358979323846264338327950288",
				BigDecimal("3.14159265358979323846264338327950288"),
			),
			Triple("beyond Double max exponent", "1e1000", BigDecimal("1e1000")),
			Triple("hex float with positive exponent", "0x1.fp3", BigDecimal("15.5")),
			Triple("hex float without exponent", "0x1.8", BigDecimal("1.5")),
			Triple("hex float with negative exponent", "0x1p-2", BigDecimal("0.25")),
			Triple("hex float with trailing zero bits", "0x1.0p0", BigDecimal.ONE),
			Triple("hex float zero", "0x0.0p0", BigDecimal.ZERO),
		) { raw, expected ->
			val decoded = LiteralDecoder.decodeFloat(raw)
			assertEquals(0, expected.compareTo(decoded), "Expected $expected, got $decoded")
		}

		@Test
		fun `decodes smallest f128 subnormal hex float without trailing zeros`() {
			val decoded = LiteralDecoder.decodeFloat("0x1p-16494")
			assertEquals(16494, decoded?.scale())
			assertEquals(BigInteger.valueOf(5).pow(16494), decoded?.unscaledValue())
		}

		@TestFactory
		fun `returns null for malformed floats and unsupported bases`() = checkRejected(
			"empty" to "",
			"non-numeric" to "not_a_float",
			"NaN identifier" to "NaN",
			"Infinity identifier" to "Infinity",
			"leading minus" to "-3.14",
			"Java f suffix" to "1.0f",
			"Java d suffix" to "1.0d",
			"binary float" to "0b1.1",
			"octal float" to "0o7.7",
			"hex float double dot" to "0x1.2.3p0",
			"hex float missing exponent digits" to "0x1p",
			"hex float exponent beyond limit" to "0x1p100001",
			"hex float negative exponent beyond limit" to "0x1p-100001",
			decode = LiteralDecoder::decodeFloat,
		)
	}
}