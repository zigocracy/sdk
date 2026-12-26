package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.ZigVersion
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class EnglishDiagnosticLocalizerTest {

	private fun localize(
		code: DiagnosticCode,
		zigVersion: ZigVersion = ZigVersion.LATEST_STABLE,
	): DiagnosticPresentation = EnglishDiagnosticLocalizer.localize(code, zigVersion)

	@Nested
	inner class ParserErrors {

		@Test
		fun `formats expected token messages with readable names and symbols`() {
			val semicolon = localize(DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon))
			val keyword = localize(DiagnosticCode.ParserError.ExpectedToken(TokenKind.ConstKeyword))
			val identifier = localize(DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier))
			val underscore = localize(DiagnosticCode.ParserError.ExpectedToken(TokenKind.BlankIdentifier))

			assertEquals("Expected semicolon `;`", semicolon.message)
			assertEquals("Expected keyword `const`", keyword.message)
			assertEquals("Expected identifier", identifier.message)
			assertEquals("Expected underscore `_`", underscore.message)

			assertNull(semicolon.note)
			assertNull(semicolon.help)
		}

		@Test
		fun `formats unexpected token and expected expression messages`() {
			val unexpected = localize(DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Assign))
			val declaration = localize(DiagnosticCode.ParserError.ExpectedDeclaration)
			val expression = localize(DiagnosticCode.ParserError.ExpectedExpression)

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
				val expected = localize(DiagnosticCode.ParserError.ExpectedToken(kind))
				val unexpected = localize(DiagnosticCode.ParserError.UnexpectedToken(kind))

				assertTrue(expected.message.startsWith("Expected "), "Bad prefix for $kind: ${expected.message}")
				assertTrue(unexpected.message.startsWith("Unexpected "), "Bad prefix for $kind: ${unexpected.message}")
				assertEquals(expected.message.trim(), expected.message, "Untrimmed message for $kind")
				assertFalse(kind.name in expected.message, "Raw enum name leaked for $kind: ${expected.message}")
				assertNull(expected.note)
				assertNull(expected.help)
			}
		}

		@Test
		fun `formats binary operator precedence, spacing, and logical AND diagnostics`() {
			val ambiguous = localize(
				DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.OrKeyword, TokenKind.AndKeyword)
			)
			assertEquals("Ambiguous precedence between keyword `or` and keyword `and`", ambiguous.message)
			assertEquals("These operators do not define a relative precedence in Zig.", ambiguous.note)
			assertEquals(
				"Add parentheses around the left or right operation to make the grouping explicit.",
				ambiguous.help,
			)

			val unchainableCompare = localize(DiagnosticCode.ParserError.UnchainableOperator(TokenKind.Equals))
			assertEquals("Cannot chain equality operator `==`", unchainableCompare.message)
			assertNull(unchainableCompare.note)
			assertEquals(
				"Add parentheses, or combine separate comparisons with `and`, for example `a < b and b < c`.",
				unchainableCompare.help,
			)

			val unchainableShift = localize(DiagnosticCode.ParserError.UnchainableOperator(TokenKind.Shl))
			assertEquals("Cannot chain left shift operator `<<`", unchainableShift.message)
			assertNull(unchainableShift.note)
			assertEquals("Add parentheses to group the operands explicitly.", unchainableShift.help)

			val spacing = localize(DiagnosticCode.ParserError.MismatchedBinaryOperatorWhitespace(TokenKind.Plus))
			assertEquals("Inconsistent spacing around operator `+`", spacing.message)
			assertEquals("Binary operators need matching spacing on both sides.", spacing.note)
			assertEquals(
				"Add spaces on both sides or remove them from both sides, for example `a + b` or `a+b`.",
				spacing.help,
			)

			val logicalAnd = localize(DiagnosticCode.ParserError.InvalidLogicalAnd)
			assertEquals("Zig uses keyword `and` instead of operator `&&`", logicalAnd.message)
			assertNull(logicalAnd.note)
			assertEquals("Replace `&&` with `and`, for example `a and b`.", logicalAnd.help)

			val compoundDestructure = localize(
				DiagnosticCode.ParserError.CompoundDestructuringAssignment(TokenKind.PlusAssign)
			)
			assertEquals("Destructuring cannot use assignment operator `+=`", compoundDestructure.message)
			assertNull(compoundDestructure.note)
			assertEquals(
				"Use `=` for destructuring, or update each variable in a separate assignment.",
				compoundDestructure.help,
			)
		}
	}

	@Nested
	inner class VersionAwareLocalization {
		@Test
		fun `uses version-appropriate bitpack keyword in help text`() {
			val stable = localize(DiagnosticCode.ZigAstError.OpaqueLayout, ZigVersion.V0_17)
			assertEquals("Remove `extern` or `packed` before `opaque`.", stable.help)

			val dev = localize(DiagnosticCode.ZigAstError.OpaqueLayout, ZigVersion.Dev)
			assertEquals("Remove `extern` or `bitpack` before `opaque`.", dev.help)
		}
	}
}