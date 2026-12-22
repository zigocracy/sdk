package com.zigocracy.sdk.zig.scanner.impl

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.scanner.ScanResult
import com.zigocracy.sdk.zig.scanner.runScanner
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class CharScannerTest {

	@Nested
	inner class HappyPath {

		@ParameterizedTest(name = "matches valid character literal {0}")
		@ValueSource(strings = ["'a'", "' '", "'Ж'", "'🦀'", "'\\n'", "'\\u{1F980}'"])
		fun `matches ASCII, BMP, supplementary Unicode, and escaped char literals`(text: String) {
			val result = runScanner(text, CharScanner)

			assertEquals(TokenKind.CharLiteral, result.kind)
			assertEquals(text.length, result.width)
			assertTrue(result.diagnostics.isEmpty())
		}
	}

	@Nested
	inner class Diagnostics {

		@Test
		fun `reports EmptyCharLiteral on empty quotes`() {
			val result = runScanner("''", CharScanner)

			assertEquals(TokenKind.CharLiteral, result.kind)
			assertEquals(2, result.width)
			assertEquals(listOf(DiagnosticCode.CharError.EmptyCharLiteral), result.diagnostics.map { it.code })
		}

		@ParameterizedTest(name = "reports OverlongCharLiteral on {0}")
		@ValueSource(strings = ["'ab'", "'🦀😀'", "'a🦀'"])
		fun `reports OverlongCharLiteral when more than one Unicode code point is present`(text: String) {
			val result = runScanner(text, CharScanner)

			assertEquals(TokenKind.CharLiteral, result.kind)
			assertEquals(text.length, result.width)
			assertEquals(listOf(DiagnosticCode.CharError.OverlongCharLiteral), result.diagnostics.map { it.code })
		}

		@Test
		fun `returns NoMatch when input does not start with a single quote`() {
			assertTrue(CharScanner.scan(StringTextStream("abc")) is ScanResult.NoMatch)
		}
	}
}