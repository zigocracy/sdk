package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertExprTree
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.parser.assertTree
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class StatementParserTest {

	@Nested
	inner class BlocksAndStatements {

		@Test
		fun `parses empty and nested blocks`() {
			val empty = assertExprTree(
				source = "{}",
				expectedTree = """
					Block
					  LeftBrace "{"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(empty)

			val nested = assertExprTree(
				source = """
					{
					    {
					        const a = 1;
					    }
					    return;
					}
				""".trimIndent(),
				expectedTree = """
					Block
					  LeftBrace "{"
					  Block
					    LeftBrace "{"
					    VarDeclaration
					      ConstKeyword "const"
					      Identifier "a"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					      Semicolon ";"
					    RightBrace "}"
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(nested)
		}

		@Test
		fun `parses local declarations, expression statements, and return expressions inside a block`() {
			val source = """
				{
				    const a = 1;
				    foo(a);
				    return a + 2;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
					  ExpressionStatement
					    CallExpression
					      IdentifierExpression
					        Identifier "foo"
					      ArgumentList
					        LeftParen "("
					        IdentifierExpression
					          Identifier "a"
					        RightParen ")"
					    Semicolon ";"
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					      BinaryExpression
					        IdentifierExpression
					          Identifier "a"
					        Plus "+"
					        LiteralExpression
					          IntegerLiteral "2"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses bare and valued return inside orelse expressions`() {
			val bareReturn = assertTree(
				source = "const x = maybe orelse return;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "maybe"
					      OrelseKeyword "orelse"
					      ReturnExpression
					        ReturnKeyword "return"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(bareReturn)

			val valuedReturn = assertTree(
				source = "const x = maybe orelse return 0 + 1;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "maybe"
					      OrelseKeyword "orelse"
					      ReturnExpression
					        ReturnKeyword "return"
					        BinaryExpression
					          LiteralExpression
					            IntegerLiteral "0"
					          Plus "+"
					          LiteralExpression
					            IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(valuedReturn)
		}
	}

	@Nested
	inner class BlockRecovery {

		@Test
		fun `inserts synthetic semicolon before next statement and before closing brace`() {
			val beforeReturn = assertExprTree(
				source = "{ const a = 1 return a; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon [synthetic]
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					      IdentifierExpression
					        Identifier "a"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = beforeReturn,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ const a = 1".length,
			)

			val beforeBrace = assertExprTree(
				source = "{ foo(1) }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    CallExpression
					      IdentifierExpression
					        Identifier "foo"
					      ArgumentList
					        LeftParen "("
					        LiteralExpression
					          IntegerLiteral "1"
					        RightParen ")"
					    Semicolon [synthetic]
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = beforeBrace,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ foo(1)".length,
			)
		}

		@Test
		fun `closes unclosed block at EOF with a single diagnostic`() {
			val source = "const x = { const a = 1;"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    Block
					      LeftBrace "{"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "a"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace [synthetic]
					    Semicolon [synthetic]
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				startOffset = source.length,
			)
		}

		@Test
		fun `recovers from an unfinished declaration before the next statement`() {
			val source = """
				{
				    const a =
				    return b;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    ReturnExpression
					      ReturnKeyword "return"
					      IdentifierExpression
					        Identifier "b"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)

			val missingExprBeforeConst = """
				{
				    const a =
				    const b = 2;
				}
			""".trimIndent()
			val recoveryStream = assertExprTree(
				source = missingExprBeforeConst,
				expectedTree = """
					Block
					  LeftBrace "{"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    PlaceholderExpression
					    Semicolon [synthetic]
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "b"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "2"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = recoveryStream,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = missingExprBeforeConst.indexOf('=') + 1,
			)
		}

		@Test
		fun `wraps stray tokens inside a block and resynchronizes on the next statement`() {
			val source = """
				{
				    const a = 1;
				    == ;
				    return a;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "a"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
					  UnexpectedTokens
					    Equals "=="
					    Semicolon ";"
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					      IdentifierExpression
					        Identifier "a"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Equals),
				startOffset = source.indexOf("=="),
				width = "== ;".length,
			)
		}
	}
}