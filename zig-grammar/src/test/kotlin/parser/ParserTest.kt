package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ParserTest {

	@Nested
	inner class FileStructure {

		@Test
		fun `parses an empty file into a single File node with no diagnostics`() {
			val stream = assertTree(
				source = "",
				expectedTree = """
					File
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `keeps top-level doc comments directly inside File before declarations`() {
			val source = """
				//! module docs
				const a = 1;
				const b = 2;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  TopLevelDocComment "//! module docs"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "b"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "2"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class FileRecovery {

		@Test
		fun `wraps garbage tokens between declarations into one UnexpectedTokens node`() {
			val source = "@ # $ const y = 2;"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  UnexpectedTokens
					    UnrecognizedToken "@"
					    UnrecognizedToken "#"
					    UnrecognizedToken "$"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "y"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "2"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.UnrecognizedToken),
				startOffset = 0,
				width = "@ # $".length,
			)
		}
	}
}