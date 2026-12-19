package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.parser.assertTree
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ExpressionParserTest {

	@Nested
	inner class PrimaryExpressions {

		@Test
		fun `parses identifiers including blank identifier underscore`() {
			val source = """
				const a = other;
				const b = _;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    IdentifierExpression
					      Identifier "other"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "b"
					    Assign "="
					    IdentifierExpression
					      BlankIdentifier "_"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses all scalar literal forms and groups multiline string parts into one literal`() {
			val source = """
				const i = 10;
				const f = 3.14;
				const c = 'a';
				const s = "hello";
				const m =
				    \\first line
				    \\second line
				;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "i"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "10"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "f"
					    Assign "="
					    LiteralExpression
					      FloatLiteral "3.14"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "c"
					    Assign "="
					    LiteralExpression
					      CharLiteral "'a'"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "s"
					    Assign "="
					    LiteralExpression
					      StringLiteral "\"hello\""
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "m"
					    Assign "="
					    LiteralExpression
					      MultilineStringPart "\\\\first line"
					      MultilineStringPart "\\\\second line"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses nested grouped expressions`() {
			val stream = assertTree(
				source = "const x = ((42));",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    GroupedExpression
					      LeftParen "("
					      GroupedExpression
					        LeftParen "("
					        LiteralExpression
					          IntegerLiteral "42"
					        RightParen ")"
					      RightParen ")"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class ExpressionRecovery {

		@Test
		fun `closes unclosed grouped expression at semicolon barrier`() {
			val stream = assertTree(
				source = "const x = (42;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    GroupedExpression
					      LeftParen "("
					      LiteralExpression
					        IntegerLiteral "42"
					      RightParen [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				startOffset = "const x = (42".length,
			)
		}
	}
}