package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class EnglishDiagnosticLocalizerTest {

	@Nested
	inner class ParserErrors {

		@Test
		fun `formats expected token messages with readable names and symbols`() {
			val semicolon = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon)
			)
			val keyword = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.ConstKeyword)
			)
			val identifier = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier)
			)
			val underscore = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedToken(TokenKind.BlankIdentifier)
			)

			assertEquals("Expected semicolon `;`", semicolon.message)
			assertEquals("Expected keyword `const`", keyword.message)
			assertEquals("Expected identifier", identifier.message)
			assertEquals("Expected underscore `_`", underscore.message)

			assertNull(semicolon.note)
			assertNull(semicolon.help)
		}

		@Test
		fun `formats unexpected token and expected expression messages`() {
			val unexpected = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Assign)
			)
			val declaration = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedDeclaration
			)
			val expression = EnglishDiagnosticLocalizer.localize(
				DiagnosticCode.ParserError.ExpectedExpression
			)

			assertEquals("Unexpected assignment operator `=`", unexpected.message)
			assertNull(unexpected.note)
			assertNull(unexpected.help)

			assertEquals("Expected declaration", declaration.message)
			assertNull(declaration.note)
			assertNull(declaration.help)

			assertEquals("Expected expression", expression.message)
			assertNull(expression.note)
			assertNull(expression.help)
		}

		@Test
		fun `describes every token kind cleanly without trailing spaces or raw enum names`() {
			for (kind in TokenKind.entries) {
				val expected = EnglishDiagnosticLocalizer.localize(
					DiagnosticCode.ParserError.ExpectedToken(kind)
				)
				val unexpected = EnglishDiagnosticLocalizer.localize(
					DiagnosticCode.ParserError.UnexpectedToken(kind)
				)

				assertTrue(expected.message.startsWith("Expected "), "Bad prefix for $kind: ${expected.message}")
				assertTrue(unexpected.message.startsWith("Unexpected "), "Bad prefix for $kind: ${unexpected.message}")
				assertEquals(expected.message.trim(), expected.message, "Untrimmed message for $kind")
				assertFalse(kind.name in expected.message, "Raw enum name leaked for $kind: ${expected.message}")
				assertNull(expected.note)
				assertNull(expected.help)
			}
		}
	}
}