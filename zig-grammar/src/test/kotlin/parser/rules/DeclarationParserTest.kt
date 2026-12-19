package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.parser.assertTree
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class DeclarationParserTest {

	@Nested
	inner class VarDeclarations {

		@Test
		fun `parses const declaration with initializer`() {
			val stream = assertTree(
				source = "const x = 42;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "42"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses typed var declaration with doc comments and modifiers`() {
			val source = """
				/// counter docs
				pub extern "c" threadlocal var count: u32 = 0;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    DocComment "/// counter docs"
					    PubKeyword "pub"
					    ExternKeyword "extern"
					    StringLiteral "\"c\""
					    ThreadlocalKeyword "threadlocal"
					    VarKeyword "var"
					    Identifier "count"
					    Colon ":"
					    IdentifierExpression
					      Identifier "u32"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "0"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses extern declaration without initializer`() {
			val stream = assertTree(
				source = "extern var external_flag: bool;",
				expectedTree = """
					File
					  VarDeclaration
					    ExternKeyword "extern"
					    VarKeyword "var"
					    Identifier "external_flag"
					    Colon ":"
					    IdentifierExpression
					      Identifier "bool"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class VarDeclarationRecovery {

		@Test
		fun `repairs unfinished declaration with placeholder and synthetic semicolon while reporting one error`() {
			val stream = assertTree(
				source = "const x = ",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    PlaceholderExpression
					    Semicolon [synthetic]
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "const x =".length,
			)
		}

		@Test
		fun `recovers from missing semicolon before next declaration`() {
			val source = """
				const x = 1
				const y = 2;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon [synthetic]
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
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "const x = 1".length,
			)
		}

		@Test
		fun `protects assign operator with barrier when variable name is missing`() {
			val stream = assertTree(
				source = "const = 5;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier [synthetic]
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "5"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "const".length,
			)
		}

		@Test
		fun `wraps a single stray token before semicolon and keeps parsing`() {
			val source = "const x = 5 , ;"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "5"
					    UnexpectedTokens
					      Comma ","
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Comma),
				startOffset = source.indexOf(','),
				width = 1,
			)
		}

		@Test
		fun `turns incomplete declaration modifiers into PlaceholderDeclaration`() {
			val source = """
				/// docs
				pub 
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  PlaceholderDeclaration
					    DocComment "/// docs"
					    PubKeyword "pub"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedDeclaration,
				startOffset = source.trimEnd().length,
			)
		}
	}
}