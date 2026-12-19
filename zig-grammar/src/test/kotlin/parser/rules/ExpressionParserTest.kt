package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertExprTree
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.parser.assertTree
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.assertEquals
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
	inner class UnaryExpressions {

		@Test
		fun `parses chained prefix unary operators right-recursively`() {
			val stream = assertExprTree(
				source = "!-~-%&try x",
				expectedTree = """
					UnaryExpression
					  ExclamationMark "!"
					  UnaryExpression
					    Minus "-"
					    UnaryExpression
					      Tilde "~"
					      UnaryExpression
					        MinusWrap "-%"
					        UnaryExpression
					          BitwiseAnd "&"
					          UnaryExpression
					            TryKeyword "try"
					            IdentifierExpression
					              Identifier "x"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `binds prefix operators tighter than binary operators including orelse`() {
			val stream = assertExprTree(
				source = "try a orelse -b",
				expectedTree = """
					BinaryExpression
					  UnaryExpression
					    TryKeyword "try"
					    IdentifierExpression
					      Identifier "a"
					  OrelseKeyword "orelse"
					  UnaryExpression
					    Minus "-"
					    IdentifierExpression
					      Identifier "b"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses adjacent prefix ampersands as nested address-of rather than logical AND`() {
			val stream = assertExprTree(
				source = "&&x",
				expectedTree = """
					UnaryExpression
					  BitwiseAnd "&"
					  UnaryExpression
					    BitwiseAnd "&"
					    IdentifierExpression
					      Identifier "x"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `emits placeholder when unary operand is missing`() {
			val stream = assertExprTree(
				source = "try",
				expectedTree = """
					UnaryExpression
					  TryKeyword "try"
					  PlaceholderExpression
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "try".length,
			)
		}
	}

	@Nested
	inner class BinaryExpressions {

		@Test
		fun `parses arithmetic with standard multiplication over addition precedence`() {
			val stream = assertExprTree(
				source = "1 + 2 * 3 - 4 / 2",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    LiteralExpression
					      IntegerLiteral "1"
					    Plus "+"
					    BinaryExpression
					      LiteralExpression
					        IntegerLiteral "2"
					      Asterisk "*"
					      LiteralExpression
					        IntegerLiteral "3"
					  Minus "-"
					  BinaryExpression
					    LiteralExpression
					      IntegerLiteral "4"
					    Slash "/"
					    LiteralExpression
					      IntegerLiteral "2"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `binds modulo and repeat tighter than addition`() {
			val modStream = assertExprTree(
				source = "1 + 2 % 3",
				expectedTree = """
					BinaryExpression
					  LiteralExpression
					    IntegerLiteral "1"
					  Plus "+"
					  BinaryExpression
					    LiteralExpression
					      IntegerLiteral "2"
					    Percent "%"
					    LiteralExpression
					      IntegerLiteral "3"
				""",
			)
			assertNoDiagnostics(modStream)

			val repeatStream = assertExprTree(
				source = "a ** b + c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Repeat "**"
					    IdentifierExpression
					      Identifier "b"
					  Plus "+"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertNoDiagnostics(repeatStream)
		}

		@Test
		fun `binds bitwise and arithmetic tighter than comparisons and comparisons tighter than logical`() {
			val stream = assertExprTree(
				source = "a | b <= c + d or e < f",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    BinaryExpression
					      IdentifierExpression
					        Identifier "a"
					      BitwiseOr "|"
					      IdentifierExpression
					        Identifier "b"
					    LessEqual "<="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "c"
					      Plus "+"
					      IdentifierExpression
					        Identifier "d"
					  OrKeyword "or"
					  BinaryExpression
					    IdentifierExpression
					      Identifier "e"
					    LessThan "<"
					    IdentifierExpression
					      Identifier "f"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `chains homogeneous bitwise, logical, and orelse left-associatively`() {
			val bitwiseStream = assertExprTree(
				source = "1 ^ 2 ^ 3",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    LiteralExpression
					      IntegerLiteral "1"
					    BitwiseXor "^"
					    LiteralExpression
					      IntegerLiteral "2"
					  BitwiseXor "^"
					  LiteralExpression
					    IntegerLiteral "3"
				""",
			)
			assertNoDiagnostics(bitwiseStream)

			val orelseStream = assertExprTree(
				source = "a orelse b orelse c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    OrelseKeyword "orelse"
					    IdentifierExpression
					      Identifier "b"
					  OrelseKeyword "orelse"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertNoDiagnostics(orelseStream)
		}

		@Test
		fun `parses catch with optional named or blank payload`() {
			val namedStream = assertExprTree(
				source = "a catch |err| b catch |_| 0",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    CatchKeyword "catch"
					    Payload
					      BitwiseOr "|"
					      Identifier "err"
					      BitwiseOr "|"
					    IdentifierExpression
					      Identifier "b"
					  CatchKeyword "catch"
					  Payload
					    BitwiseOr "|"
					    BlankIdentifier "_"
					    BitwiseOr "|"
					  LiteralExpression
					    IntegerLiteral "0"
				""",
			)
			assertNoDiagnostics(namedStream)
		}

		@Test
		fun `allows symmetric tight spacing and comment trivia around binary operators`() {
			val tightStream = assertExprTree(
				source = "a+b*c",
				expectedTree = """
					BinaryExpression
					  IdentifierExpression
					    Identifier "a"
					  Plus "+"
					  BinaryExpression
					    IdentifierExpression
					      Identifier "b"
					    Asterisk "*"
					    IdentifierExpression
					      Identifier "c"
				""",
			)
			assertNoDiagnostics(tightStream)

			val commentStream = assertExprTree(
				source = "a + // comment\nb",
				expectedTree = """
					BinaryExpression
					  IdentifierExpression
					    Identifier "a"
					  Plus "+"
					  IdentifierExpression
					    Identifier "b"
				""",
			)
			assertNoDiagnostics(commentStream)
		}

		@Test
		fun `distinguishes bitwise AND of address-of from double ampersand`() {
			val stream = assertExprTree(
				source = "a & &b",
				expectedTree = """
					BinaryExpression
					  IdentifierExpression
					    Identifier "a"
					  BitwiseAnd "&"
					  UnaryExpression
					    BitwiseAnd "&"
					    IdentifierExpression
					      Identifier "b"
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

		@Test
		fun `reports ambiguous precedence and falls back to left grouping`() {
			val logicalStream = assertExprTree(
				source = "a or b and c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    OrKeyword "or"
					    IdentifierExpression
					      Identifier "b"
					  AndKeyword "and"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertSingleDiagnostic(
				stream = logicalStream,
				code = DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.OrKeyword, TokenKind.AndKeyword),
				startOffset = "a or b ".length,
				width = "and".length,
			)

			val orelseStream = assertExprTree(
				source = "x orelse y == z",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "x"
					    OrelseKeyword "orelse"
					    IdentifierExpression
					      Identifier "y"
					  Equals "=="
					  IdentifierExpression
					    Identifier "z"
				""",
			)
			assertSingleDiagnostic(
				stream = orelseStream,
				code = DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.OrelseKeyword, TokenKind.Equals),
				startOffset = "x orelse y ".length,
				width = "==".length,
			)

			val modStream = assertExprTree(
				source = "a * b % c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Asterisk "*"
					    IdentifierExpression
					      Identifier "b"
					  Percent "%"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertSingleDiagnostic(
				stream = modStream,
				code = DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.Asterisk, TokenKind.Percent),
				startOffset = "a * b ".length,
				width = "%".length,
			)
		}

		@Test
		fun `suppresses duplicate ambiguity errors when unwinding nested binary expressions`() {
			val stream = assertExprTree(
				source = "a + b * c & d",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Plus "+"
					    BinaryExpression
					      IdentifierExpression
					        Identifier "b"
					      Asterisk "*"
					      IdentifierExpression
					        Identifier "c"
					  BitwiseAnd "&"
					  IdentifierExpression
					    Identifier "d"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.Asterisk, TokenKind.BitwiseAnd),
				startOffset = "a + b * c ".length,
				width = "&".length,
			)
		}

		@Test
		fun `reports unchainable comparison, shift, and modulo operators`() {
			val compareStream = assertExprTree(
				source = "a == b == c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Equals "=="
					    IdentifierExpression
					      Identifier "b"
					  Equals "=="
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertSingleDiagnostic(
				stream = compareStream,
				code = DiagnosticCode.ParserError.UnchainableOperator(TokenKind.Equals),
				startOffset = "a == b ".length,
				width = "==".length,
			)

			val shiftStream = assertExprTree(
				source = "a << b >> c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Shl "<<"
					    IdentifierExpression
					      Identifier "b"
					  Shr ">>"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertSingleDiagnostic(
				stream = shiftStream,
				code = DiagnosticCode.ParserError.UnchainableOperator(TokenKind.Shr),
				startOffset = "a << b ".length,
				width = ">>".length,
			)

			val modStream = assertExprTree(
				source = "a % b % c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Percent "%"
					    IdentifierExpression
					      Identifier "b"
					  Percent "%"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			assertSingleDiagnostic(
				stream = modStream,
				code = DiagnosticCode.ParserError.UnchainableOperator(TokenKind.Percent),
				startOffset = "a % b ".length,
				width = "%".length,
			)
		}

		@Test
		fun `reports mismatched binary operator whitespace without triggering on missing rhs`() {
			val leftSpaced = assertExprTree(
				source = "a +b",
				expectedTree = """
					BinaryExpression
					  IdentifierExpression
					    Identifier "a"
					  Plus "+"
					  IdentifierExpression
					    Identifier "b"
				""",
			)
			assertSingleDiagnostic(
				stream = leftSpaced,
				code = DiagnosticCode.ParserError.MismatchedBinaryOperatorWhitespace(TokenKind.Plus),
				startOffset = "a ".length,
				width = 1,
			)

			val rightSpaced = assertExprTree(
				source = "a+ b",
				expectedTree = """
					BinaryExpression
					  IdentifierExpression
					    Identifier "a"
					  Plus "+"
					  IdentifierExpression
					    Identifier "b"
				""",
			)
			assertSingleDiagnostic(
				stream = rightSpaced,
				code = DiagnosticCode.ParserError.MismatchedBinaryOperatorWhitespace(TokenKind.Plus),
				startOffset = "a".length,
				width = 1,
			)

			// Missing RHS before ';' should report ExpectedExpression, not inconsistent spacing.
			val missingRhs = assertTree(
				source = "const x = a +;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "a"
					      Plus "+"
					      PlaceholderExpression
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingRhs,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "const x = a +".length,
			)
		}

		@Test
		fun `reports double ampersand as logical AND and parses comparisons cleanly around it`() {
			val stream = assertExprTree(
				source = "a == 1 && b == 2",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    Equals "=="
					    LiteralExpression
					      IntegerLiteral "1"
					  BitwiseAnd "&"
					  BitwiseAnd "&"
					  BinaryExpression
					    IdentifierExpression
					      Identifier "b"
					    Equals "=="
					    LiteralExpression
					      IntegerLiteral "2"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.InvalidLogicalAnd,
				startOffset = "a == 1 ".length,
				width = 2,
			)
		}

		@Test
		fun `reports both ambiguous precedence and invalid logical AND on mixed or and double ampersand`() {
			val stream = assertExprTree(
				source = "a or b && c",
				expectedTree = """
					BinaryExpression
					  BinaryExpression
					    IdentifierExpression
					      Identifier "a"
					    OrKeyword "or"
					    IdentifierExpression
					      Identifier "b"
					  BitwiseAnd "&"
					  BitwiseAnd "&"
					  IdentifierExpression
					    Identifier "c"
				""",
			)
			val codes = stream.diagnostics.map { it.code }
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.AmbiguousPrecedence(TokenKind.OrKeyword, TokenKind.AndKeyword),
					DiagnosticCode.ParserError.InvalidLogicalAnd,
				),
				codes,
			)
		}
	}
}