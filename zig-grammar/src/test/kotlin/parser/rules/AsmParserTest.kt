package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertExprTree
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class AsmParserTest {

	@Nested
	inner class AsmExpressions {

		@Test
		fun `parses minimal asm and volatile asm with template only`() {
			val stream = assertExprTree(
				source = """asm volatile ("nop")""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  VolatileKeyword "volatile"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"nop\""
					  RightParen ")"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses full asm with outputs, inputs, and struct clobbers`() {
			val source = """
				asm volatile ("syscall"
				    : [ret] "={rax}" (-> usize),
				      [_] "=r" (dest),
				    : [num] "{rax}" (number),
				    : .{ .rcx = true, .r11 = true }
				)
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  VolatileKeyword "volatile"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"syscall\""
					  Colon ":"
					  AsmOutput
					    LeftBracket "["
					    Identifier "ret"
					    RightBracket "]"
					    StringLiteral "\"={rax}\""
					    LeftParen "("
					    SkinnyArrow "->"
					    IdentifierExpression
					      Identifier "usize"
					    RightParen ")"
					  Comma ","
					  AsmOutput
					    LeftBracket "["
					    BlankIdentifier "_"
					    RightBracket "]"
					    StringLiteral "\"=r\""
					    LeftParen "("
					    Identifier "dest"
					    RightParen ")"
					  Comma ","
					  Colon ":"
					  AsmInput
					    LeftBracket "["
					    Identifier "num"
					    RightBracket "]"
					    StringLiteral "\"{rax}\""
					    LeftParen "("
					    IdentifierExpression
					      Identifier "number"
					    RightParen ")"
					  Comma ","
					  AsmClobbers
					    Colon ":"
					    InitializerExpression
					      Dot "."
					      LeftBrace "{"
					      FieldInitializer
					        Dot "."
					        Identifier "rcx"
					        Assign "="
					        IdentifierExpression
					          Identifier "true"
					      Comma ","
					      FieldInitializer
					        Dot "."
					        Identifier "r11"
					        Assign "="
					        IdentifierExpression
					          Identifier "true"
					      RightBrace "}"
					  RightParen ")"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses empty output and input sections with legacy string clobbers`() {
			val source = """asm ("mfence" : : : "memory", "cc")"""
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"mfence\""
					  Colon ":"
					  Colon ":"
					  AsmClobbers
					    Colon ":"
					    LiteralExpression
					      StringLiteral "\"memory\""
					    Comma ","
					    LiteralExpression
					      StringLiteral "\"cc\""
					  RightParen ")"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when asm omits parentheses or template expression`() {
			val missingParens = assertExprTree(
				source = "{ asm volatile; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    AsmExpression
					      AsmKeyword "asm"
					      VolatileKeyword "volatile"
					      LeftParen [synthetic]
					      RightParen [synthetic]
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingParens,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
				startOffset = "{ asm volatile".length,
			)

			val missingTemplate = assertExprTree(
				source = """asm ( : : : "memory")""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  PlaceholderExpression
					  Colon ":"
					  Colon ":"
					  AsmClobbers
					    Colon ":"
					    LiteralExpression
					      StringLiteral "\"memory\""
					  RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = missingTemplate,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "asm (".length,
			)
		}

		@Test
		fun `recovers when asm operand omits constraint string or comma`() {
			val missingConstraint = assertExprTree(
				source = """asm ("nop" : [ret] (-> usize))""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"nop\""
					  Colon ":"
					  AsmOutput
					    LeftBracket "["
					    Identifier "ret"
					    RightBracket "]"
					    StringLiteral [synthetic]
					    LeftParen "("
					    SkinnyArrow "->"
					    IdentifierExpression
					      Identifier "usize"
					    RightParen ")"
					  RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = missingConstraint,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.StringLiteral),
				startOffset = """asm ("nop" : [ret]""".length,
			)

			val missingComma = assertExprTree(
				source = """asm ("nop" : : [a] "r" (x) [b] "r" (y))""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"nop\""
					  Colon ":"
					  Colon ":"
					  AsmInput
					    LeftBracket "["
					    Identifier "a"
					    RightBracket "]"
					    StringLiteral "\"r\""
					    LeftParen "("
					    IdentifierExpression
					      Identifier "x"
					    RightParen ")"
					  Comma [synthetic]
					  AsmInput
					    LeftBracket "["
					    Identifier "b"
					    RightBracket "]"
					    StringLiteral "\"r\""
					    LeftParen "("
					    IdentifierExpression
					      Identifier "y"
					    RightParen ")"
					  RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = missingComma,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Comma),
				startOffset = """asm ("nop" : : [a] "r" (x)""".length,
			)
		}

		@Test
		fun `closes an unclosed asm expression before a following statement`() {
			val source = """
				{
				    asm ("nop"
				    const x = 1;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    AsmExpression
					      AsmKeyword "asm"
					      LeftParen "("
					      LiteralExpression
					        StringLiteral "\"nop\""
					      RightParen [synthetic]
					    Semicolon [synthetic]
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				startOffset = source.indexOf(""""nop"""") + """"nop"""".length,
			)
		}

		@Test
		fun `recovers from unclosed operand bracket and empty clobbers`() {
			val unclosedBracket = assertExprTree(
				source = """asm ("nop" : [ret "={rax}" (-> usize))""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"nop\""
					  Colon ":"
					  AsmOutput
					    LeftBracket "["
					    Identifier "ret"
					    RightBracket [synthetic]
					    StringLiteral "\"={rax}\""
					    LeftParen "("
					    SkinnyArrow "->"
					    IdentifierExpression
					      Identifier "usize"
					    RightParen ")"
					  RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = unclosedBracket,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBracket),
				startOffset = """asm ("nop" : [ret""".length,
			)

			val emptyClobbers = assertExprTree(
				source = """asm ("nop" : : : )""",
				expectedTree = """
					AsmExpression
					  AsmKeyword "asm"
					  LeftParen "("
					  LiteralExpression
					    StringLiteral "\"nop\""
					  Colon ":"
					  Colon ":"
					  AsmClobbers
					    Colon ":"
					    PlaceholderExpression
					  RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyClobbers,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = """asm ("nop" : : :""".length,
			)
		}
	}
}