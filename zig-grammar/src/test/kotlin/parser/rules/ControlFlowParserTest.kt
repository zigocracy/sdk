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

class ControlFlowParserTest {

	@Nested
	inner class IfStatements {

		@Test
		fun `parses if with block, pointer payload, and else error payload`() {
			val source = """
				{
				    if (opt) |*val| {
				        val.* += 1;
				    } else |err| {
				        handle(err);
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "opt"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Asterisk "*"
					      Identifier "val"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        Assignment
					          DereferenceExpression
					            IdentifierExpression
					              Identifier "val"
					            PtrDereference ".*"
					          PlusAssign "+="
					          LiteralExpression
					            IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace "}"
					    ElseKeyword "else"
					    Payload
					      BitwiseOr "|"
					      Identifier "err"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "handle"
					          ArgumentList
					            LeftParen "("
					            IdentifierExpression
					              Identifier "err"
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses single-statement if, if-else, and else-if chains`() {
			val source = """
				{
				    if (a) x = 1;
				    if (a) x = 1 else if (b) y = 2 else z = 3;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "a"
					    RightParen ")"
					    ExpressionStatement
					      Assignment
					        IdentifierExpression
					          Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					      Semicolon ";"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "a"
					    RightParen ")"
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					    ElseKeyword "else"
					    IfExpression
					      IfKeyword "if"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "b"
					      RightParen ")"
					      Assignment
					        IdentifierExpression
					          Identifier "y"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "2"
					      ElseKeyword "else"
					      ExpressionStatement
					        Assignment
					          IdentifierExpression
					            Identifier "z"
					          Assign "="
					          LiteralExpression
					            IntegerLiteral "3"
					        Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses typed initializer inside a block and inside an if condition`() {
			val source = """
				{
				    if ((Point{ .x = 1 }).x == 1) {
				        const p = Point{ .x = 2 };
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    BinaryExpression
					      FieldAccessExpression
					        GroupedExpression
					          LeftParen "("
					          InitializerExpression
					            IdentifierExpression
					              Identifier "Point"
					            LeftBrace "{"
					            FieldInitializer
					              Dot "."
					              Identifier "x"
					              Assign "="
					              LiteralExpression
					                IntegerLiteral "1"
					            RightBrace "}"
					          RightParen ")"
					        Dot "."
					        Identifier "x"
					      Equals "=="
					      LiteralExpression
					        IntegerLiteral "1"
					    RightParen ")"
					    Block
					      LeftBrace "{"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "p"
					        Assign "="
					        InitializerExpression
					          IdentifierExpression
					            Identifier "Point"
					          LeftBrace "{"
					          FieldInitializer
					            Dot "."
					            Identifier "x"
					            Assign "="
					            LiteralExpression
					              IntegerLiteral "2"
					          RightBrace "}"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `separates statement-level if block from trailing catch while allowing parenthesized if`() {
			val parenthesized = assertExprTree(
				source = "{ (if (a) x else y) catch |e| handle(e); }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    BinaryExpression
					      GroupedExpression
					        LeftParen "("
					        IfExpression
					          IfKeyword "if"
					          LeftParen "("
					          IdentifierExpression
					            Identifier "a"
					          RightParen ")"
					          IdentifierExpression
					            Identifier "x"
					          ElseKeyword "else"
					          IdentifierExpression
					            Identifier "y"
					        RightParen ")"
					      CatchKeyword "catch"
					      Payload
					        BitwiseOr "|"
					        Identifier "e"
					        BitwiseOr "|"
					      CallExpression
					        IdentifierExpression
					          Identifier "handle"
					        ArgumentList
					          LeftParen "("
					          IdentifierExpression
					            Identifier "e"
					          RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(parenthesized)

			val unparenthesizedSource = "{ if (a) {} catch |e| handle(e); }"
			val unparenthesized = assertExprTree(
				source = unparenthesizedSource,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "a"
					    RightParen ")"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  UnexpectedTokens
					    CatchKeyword "catch"
					    BitwiseOr "|"
					    Identifier "e"
					    BitwiseOr "|"
					    Identifier "handle"
					    LeftParen "("
					    Identifier "e"
					    RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = unparenthesized,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.CatchKeyword),
				startOffset = unparenthesizedSource.indexOf("catch"),
				width = "catch |e| handle(e);".length,
			)
		}
	}

	@Nested
	inner class IfExpressions {

		@Test
		fun `parses if value expressions with payloads`() {
			val stream = assertTree(
				source = "const x = if (opt) |v| v + 1 else 0;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    IfExpression
					      IfKeyword "if"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "opt"
					      RightParen ")"
					      Payload
					        BitwiseOr "|"
					        Identifier "v"
					        BitwiseOr "|"
					      BinaryExpression
					        IdentifierExpression
					          Identifier "v"
					        Plus "+"
					        LiteralExpression
					          IntegerLiteral "1"
					      ElseKeyword "else"
					      LiteralExpression
					        IntegerLiteral "0"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses if in function return type position`() {
			val stream = assertTree(
				source = "fn pick() if (cond) u32 else i32 {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "pick"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    IfExpression
					      IfKeyword "if"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "cond"
					      RightParen ")"
					      IdentifierExpression
					        Identifier "u32"
					      ElseKeyword "else"
					      IdentifierExpression
					        Identifier "i32"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class IfRecovery {

		@Test
		fun `recovers when condition parentheses are omitted`() {
			val bothMissing = "{ if flag { work(); } }"
			val stream = assertExprTree(
				source = bothMissing,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen [synthetic]
					    IdentifierExpression
					      Identifier "flag"
					    RightParen [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				stream.diagnostics.map { it.code },
			)
			assertEquals("{ if".length, stream.diagnostics[0].startOffset)
			assertEquals("{ if flag".length, stream.diagnostics[1].startOffset)

			val binaryWithoutParens = "{ if a == b { work(); } }"
			val binaryStream = assertExprTree(
				source = binaryWithoutParens,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen [synthetic]
					    BinaryExpression
					      IdentifierExpression
					        Identifier "a"
					      Equals "=="
					      IdentifierExpression
					        Identifier "b"
					    RightParen [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				binaryStream.diagnostics.map { it.code },
			)
			assertEquals("{ if".length, binaryStream.diagnostics[0].startOffset)
			assertEquals("{ if a == b".length, binaryStream.diagnostics[1].startOffset)
		}

		@Test
		fun `recovers from empty condition, empty branches, and missing semicolon`() {
			val emptyCondition = assertExprTree(
				source = "{ if () {} }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    PlaceholderExpression
					    RightParen ")"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyCondition,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ if (".length,
			)

			val emptyThen = assertExprTree(
				source = "{ if (true) ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "true"
					    RightParen ")"
					    ExpressionStatement
					      PlaceholderExpression
					      Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyThen,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ if (true)".length,
			)

			val emptyElse = assertExprTree(
				source = "{ if (true) x = 1 else ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "true"
					    RightParen ")"
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					    ElseKeyword "else"
					    ExpressionStatement
					      PlaceholderExpression
					      Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyElse,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ if (true) x = 1 else".length,
			)

			val missingSemicolon = assertExprTree(
				source = "{ if (cond) x = 1 }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "cond"
					    RightParen ")"
					    ExpressionStatement
					      Assignment
					        IdentifierExpression
					          Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					      Semicolon [synthetic]
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ if (cond) x = 1".length,
			)
		}

		@Test
		fun `recovers from unfinished pointer payload`() {
			val source = "{ if (opt) |* { work(); } }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  IfExpression
					    IfKeyword "if"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "opt"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Asterisk "*"
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "{ if (opt) |*".length,
			)
		}
	}

	@Nested
	inner class WhileLoops {

		@Test
		fun `parses labeled inline while with pointer payload, continue clause, and else payload`() {
			val source = """
				{
				    outer: inline while (iter.next()) |*item| : (i += 1) {
				        item.* += i;
				    } else |err| {
				        handle(err);
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    LabelDeclaration
					      Identifier "outer"
					      Colon ":"
					    InlineKeyword "inline"
					    WhileKeyword "while"
					    LeftParen "("
					    CallExpression
					      FieldAccessExpression
					        IdentifierExpression
					          Identifier "iter"
					        Dot "."
					        Identifier "next"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Asterisk "*"
					      Identifier "item"
					      BitwiseOr "|"
					    ContinueClause
					      Colon ":"
					      LeftParen "("
					      Assignment
					        IdentifierExpression
					          Identifier "i"
					        PlusAssign "+="
					        LiteralExpression
					          IntegerLiteral "1"
					      RightParen ")"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        Assignment
					          DereferenceExpression
					            IdentifierExpression
					              Identifier "item"
					            PtrDereference ".*"
					          PlusAssign "+="
					          IdentifierExpression
					            Identifier "i"
					        Semicolon ";"
					      RightBrace "}"
					    ElseKeyword "else"
					    Payload
					      BitwiseOr "|"
					      Identifier "err"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "handle"
					          ArgumentList
					            LeftParen "("
					            IdentifierExpression
					              Identifier "err"
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses destructuring assignment inside while continue clause`() {
			val source = """
				{
				    while (cond) : (a, b = .{ b, a + b }) {
				        step(a);
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "cond"
					    RightParen ")"
					    ContinueClause
					      Colon ":"
					      LeftParen "("
					      DestructuringAssignment
					        IdentifierExpression
					          Identifier "a"
					        Comma ","
					        IdentifierExpression
					          Identifier "b"
					        Assign "="
					        InitializerExpression
					          Dot "."
					          LeftBrace "{"
					          IdentifierExpression
					            Identifier "b"
					          Comma ","
					          BinaryExpression
					            IdentifierExpression
					              Identifier "a"
					            Plus "+"
					            IdentifierExpression
					              Identifier "b"
					          RightBrace "}"
					      RightParen ")"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "step"
					          ArgumentList
					            LeftParen "("
					            IdentifierExpression
					              Identifier "a"
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses single-statement, value expression, and return type while loops`() {
			val stmtStream = assertExprTree(
				source = "{ while (c) work(); }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "c"
					    RightParen ")"
					    ExpressionStatement
					      CallExpression
					        IdentifierExpression
					          Identifier "work"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					      Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stmtStream)

			val exprStream = assertTree(
				source = "const found = while (next()) |v| break v else 0;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "found"
					    Assign "="
					    WhileExpression
					      WhileKeyword "while"
					      LeftParen "("
					      CallExpression
					        IdentifierExpression
					          Identifier "next"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					      RightParen ")"
					      Payload
					        BitwiseOr "|"
					        Identifier "v"
					        BitwiseOr "|"
					      BreakExpression
					        BreakKeyword "break"
					        IdentifierExpression
					          Identifier "v"
					      ElseKeyword "else"
					      LiteralExpression
					        IntegerLiteral "0"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(exprStream)

			val typeStream = assertTree(
				source = "fn pick() while (c) u32 else i32 {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "pick"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    WhileExpression
					      WhileKeyword "while"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "c"
					      RightParen ")"
					      IdentifierExpression
					        Identifier "u32"
					      ElseKeyword "else"
					      IdentifierExpression
					        Identifier "i32"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(typeStream)
		}

		@Test
		fun `recovers from omitted condition parens and empty or unparenthesized continue clause`() {
			val missingParens = "{ while flag { work(); } }"
			val missingParensStream = assertExprTree(
				source = missingParens,
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen [synthetic]
					    IdentifierExpression
					      Identifier "flag"
					    RightParen [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				missingParensStream.diagnostics.map { it.code },
			)

			val emptyContinue = assertExprTree(
				source = "{ while (c) : () {} }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "c"
					    RightParen ")"
					    ContinueClause
					      Colon ":"
					      LeftParen "("
					      PlaceholderExpression
					      RightParen ")"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyContinue,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ while (c) : (".length,
			)

			val unparenthesizedContinue = assertExprTree(
				source = "{ while (c) : {} }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "c"
					    RightParen ")"
					    ContinueClause
					      Colon ":"
					      LeftParen [synthetic]
					      RightParen [synthetic]
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = unparenthesizedContinue,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
				startOffset = "{ while (c) :".length,
			)
		}
	}

	@Nested
	inner class ForLoops {

		@Test
		fun `parses for loop with ranges, multi-capture payload, and trailing commas`() {
			val source = """
				{
				    for (items, 0..n, 0..,) |*item, i, _,| {
				        item.* += i;
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    Comma ","
					    ForRange
					      LiteralExpression
					        IntegerLiteral "0"
					      Range ".."
					      IdentifierExpression
					        Identifier "n"
					    Comma ","
					    ForRange
					      LiteralExpression
					        IntegerLiteral "0"
					      Range ".."
					    Comma ","
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Asterisk "*"
					      Identifier "item"
					      Comma ","
					      Identifier "i"
					      Comma ","
					      BlankIdentifier "_"
					      Comma ","
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        Assignment
					          DereferenceExpression
					            IdentifierExpression
					              Identifier "item"
					            PtrDereference ".*"
					          PlusAssign "+="
					          IdentifierExpression
					            Identifier "i"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses labeled inline for loop with else branch`() {
			val source = """
				{
				    outer: inline for (items) |item| {
				        check(item);
				    } else {
				        fallback();
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    LabelDeclaration
					      Identifier "outer"
					      Colon ":"
					    InlineKeyword "inline"
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Identifier "item"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "check"
					          ArgumentList
					            LeftParen "("
					            IdentifierExpression
					              Identifier "item"
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					    ElseKeyword "else"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "fallback"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses single-statement for loop`() {
			val stream = assertExprTree(
				source = "{ for (items) |x| work(x); }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Identifier "x"
					      BitwiseOr "|"
					    ExpressionStatement
					      CallExpression
					        IdentifierExpression
					          Identifier "work"
					        ArgumentList
					          LeftParen "("
					          IdentifierExpression
					            Identifier "x"
					          RightParen ")"
					      Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses for loop in value expression and return type positions`() {
			val exprStream = assertTree(
				source = "const found = for (items) |x| break x else 0;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "found"
					    Assign "="
					    ForExpression
					      ForKeyword "for"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "items"
					      RightParen ")"
					      Payload
					        BitwiseOr "|"
					        Identifier "x"
					        BitwiseOr "|"
					      BreakExpression
					        BreakKeyword "break"
					        IdentifierExpression
					          Identifier "x"
					      ElseKeyword "else"
					      LiteralExpression
					        IntegerLiteral "0"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(exprStream)

			val typeStream = assertTree(
				source = "fn pick() for (types) |T| blk: { break :blk; } else void {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "pick"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    ForExpression
					      ForKeyword "for"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "types"
					      RightParen ")"
					      Payload
					        BitwiseOr "|"
					        Identifier "T"
					        BitwiseOr "|"
					      Block
					        LabelDeclaration
					          Identifier "blk"
					          Colon ":"
					        LeftBrace "{"
					        ExpressionStatement
					          BreakExpression
					            BreakKeyword "break"
					            LabelReference
					              Colon ":"
					              Identifier "blk"
					          Semicolon ";"
					        RightBrace "}"
					      ElseKeyword "else"
					      IdentifierExpression
					        Identifier "void"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(typeStream)
		}

		@Test
		fun `recovers when for omits payload`() {
			val stream = assertExprTree(
				source = "{ for (items) { work(); } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr [synthetic]
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.BitwiseOr),
				startOffset = "{ for (items)".length,
			)
		}

		@Test
		fun `recovers when for omits parentheses or both parentheses and payload`() {
			val missingParens = assertExprTree(
				source = "{ for items |x| { work(x); } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen [synthetic]
					    IdentifierExpression
					      Identifier "items"
					    RightParen [synthetic]
					    Payload
					      BitwiseOr "|"
					      Identifier "x"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            IdentifierExpression
					              Identifier "x"
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				missingParens.diagnostics.map { it.code },
			)

			val missingBoth = assertExprTree(
				source = "{ for items { work(); } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen [synthetic]
					    IdentifierExpression
					      Identifier "items"
					    RightParen [synthetic]
					    Payload
					      BitwiseOr [synthetic]
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				missingBoth.diagnostics.map { it.code },
			)
		}

		@Test
		fun `recovers mid-edit from empty inputs, empty payload, and unfinished capture`() {
			val emptyInputs = assertExprTree(
				source = "{ for () |x| {} }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    PlaceholderExpression
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Identifier "x"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyInputs,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ for (".length,
			)

			val emptyPayload = assertExprTree(
				source = "{ for (items) | | {} }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Identifier [synthetic]
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyPayload,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "{ for (items) |".length,
			)

			val midEditCapture = """
				{
				    for (items) |*
				    const y = 1;
				}
			""".trimIndent()
			val midEditStream = assertExprTree(
				source = midEditCapture,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Asterisk "*"
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    ExpressionStatement
					      PlaceholderExpression
					      Semicolon [synthetic]
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "y"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = midEditStream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = midEditCapture.indexOf('*') + 1,
			)
		}

		@Test
		fun `preserves loop body when payload is unclosed before block`() {
			val source = "{ for (items) | { work(); } }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "items"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "work"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = source.indexOf('|') + 1,
			)
		}
	}

	@Nested
	inner class SwitchExpressions {

		@Test
		fun `parses switch with ranges, trailing case comma, inline prong, payload, and assignment`() {
			val source = """
				{
				    switch (tag) {
				        0...9, 42, => |*v, idx| x += v.* + idx,
				        inline else => |v| handle(v),
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "tag"
					    RightParen ")"
					    LeftBrace "{"
					    SwitchProng
					      SwitchRange
					        LiteralExpression
					          IntegerLiteral "0"
					        Ellipsis "..."
					        LiteralExpression
					          IntegerLiteral "9"
					      Comma ","
					      LiteralExpression
					        IntegerLiteral "42"
					      Comma ","
					      FatArrow "=>"
					      Payload
					        BitwiseOr "|"
					        Asterisk "*"
					        Identifier "v"
					        Comma ","
					        Identifier "idx"
					        BitwiseOr "|"
					      Assignment
					        IdentifierExpression
					          Identifier "x"
					        PlusAssign "+="
					        BinaryExpression
					          DereferenceExpression
					            IdentifierExpression
					              Identifier "v"
					            PtrDereference ".*"
					          Plus "+"
					          IdentifierExpression
					            Identifier "idx"
					    Comma ","
					    SwitchProng
					      InlineKeyword "inline"
					      ElseKeyword "else"
					      FatArrow "=>"
					      Payload
					        BitwiseOr "|"
					        Identifier "v"
					        BitwiseOr "|"
					      CallExpression
					        IdentifierExpression
					          Identifier "handle"
					        ArgumentList
					          LeftParen "("
					          IdentifierExpression
					            Identifier "v"
					          RightParen ")"
					    Comma ","
					    RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses labeled switch with continue and postfix access`() {
			val source = """
				const result = sw: switch (state) {
				    .start => continue :sw .done,
				    .done => value,
				}.field;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "result"
					    Assign "="
					    FieldAccessExpression
					      SwitchExpression
					        LabelDeclaration
					          Identifier "sw"
					          Colon ":"
					        SwitchKeyword "switch"
					        LeftParen "("
					        IdentifierExpression
					          Identifier "state"
					        RightParen ")"
					        LeftBrace "{"
					        SwitchProng
					          DotIdentifierExpression
					            Dot "."
					            Identifier "start"
					          FatArrow "=>"
					          ContinueExpression
					            ContinueKeyword "continue"
					            LabelReference
					              Colon ":"
					              Identifier "sw"
					            DotIdentifierExpression
					              Dot "."
					              Identifier "done"
					        Comma ","
					        SwitchProng
					          DotIdentifierExpression
					            Dot "."
					            Identifier "done"
					          FatArrow "=>"
					          IdentifierExpression
					            Identifier "value"
					        Comma ","
					        RightBrace "}"
					      Dot "."
					      Identifier "field"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `separates statement-level switch from trailing catch while allowing parenthesized switch`() {
			val parenthesized = assertExprTree(
				source = "{ (switch (a) {}) catch |e| print(e); }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    BinaryExpression
					      GroupedExpression
					        LeftParen "("
					        SwitchExpression
					          SwitchKeyword "switch"
					          LeftParen "("
					          IdentifierExpression
					            Identifier "a"
					          RightParen ")"
					          LeftBrace "{"
					          RightBrace "}"
					        RightParen ")"
					      CatchKeyword "catch"
					      Payload
					        BitwiseOr "|"
					        Identifier "e"
					        BitwiseOr "|"
					      CallExpression
					        IdentifierExpression
					          Identifier "print"
					        ArgumentList
					          LeftParen "("
					          IdentifierExpression
					            Identifier "e"
					          RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(parenthesized)

			val unparenthesizedSource = "{ switch (a) {} catch |e| print(e); }"
			val unparenthesized = assertExprTree(
				source = unparenthesizedSource,
				expectedTree = """
					Block
					  LeftBrace "{"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "a"
					    RightParen ")"
					    LeftBrace "{"
					    RightBrace "}"
					  UnexpectedTokens
					    CatchKeyword "catch"
					    BitwiseOr "|"
					    Identifier "e"
					    BitwiseOr "|"
					    Identifier "print"
					    LeftParen "("
					    Identifier "e"
					    RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = unparenthesized,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.CatchKeyword),
				startOffset = unparenthesizedSource.indexOf("catch"),
				width = "catch |e| print(e);".length,
			)
		}

		@Test
		fun `recovers when switch omits condition parentheses`() {
			val omittedParens = assertExprTree(
				source = "{ switch x { else => 0 } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen [synthetic]
					    IdentifierExpression
					      Identifier "x"
					    RightParen [synthetic]
					    LeftBrace "{"
					    SwitchProng
					      ElseKeyword "else"
					      FatArrow "=>"
					      LiteralExpression
					        IntegerLiteral "0"
					    RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertEquals(
				listOf(
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
					DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				),
				omittedParens.diagnostics.map { it.code },
			)
		}

		@Test
		fun `recovers when switch prong omits arrow or trailing comma between prongs`() {
			val missingArrow = assertExprTree(
				source = "{ switch (x) { .a 1, else => 0 } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "x"
					    RightParen ")"
					    LeftBrace "{"
					    SwitchProng
					      DotIdentifierExpression
					        Dot "."
					        Identifier "a"
					      FatArrow [synthetic]
					      LiteralExpression
					        IntegerLiteral "1"
					    Comma ","
					    SwitchProng
					      ElseKeyword "else"
					      FatArrow "=>"
					      LiteralExpression
					        IntegerLiteral "0"
					    RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingArrow,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.FatArrow),
				startOffset = "{ switch (x) { .a".length,
			)

			val missingComma = assertExprTree(
				source = "{ switch (x) { 1 => a 2 => b } }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "x"
					    RightParen ")"
					    LeftBrace "{"
					    SwitchProng
					      LiteralExpression
					        IntegerLiteral "1"
					      FatArrow "=>"
					      IdentifierExpression
					        Identifier "a"
					    Comma [synthetic]
					    SwitchProng
					      LiteralExpression
					        IntegerLiteral "2"
					      FatArrow "=>"
					      IdentifierExpression
					        Identifier "b"
					    RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingComma,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Comma),
				startOffset = "{ switch (x) { 1 => a".length,
			)
		}

		@Test
		fun `parses single assignments inside nested control-flow expressions and defer`() {
			val source = """
				{
				    while (ok) if (flag) x += 1;
				    for (0..10) |_| if (x > 0) x -= 1;
				    defer if (flag) y = false;
				    switch (y) {
				        true => if (flag) y = false,
				        false => y = true,
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  WhileExpression
					    WhileKeyword "while"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "ok"
					    RightParen ")"
					    ExpressionStatement
					      IfExpression
					        IfKeyword "if"
					        LeftParen "("
					        IdentifierExpression
					          Identifier "flag"
					        RightParen ")"
					        Assignment
					          IdentifierExpression
					            Identifier "x"
					          PlusAssign "+="
					          LiteralExpression
					            IntegerLiteral "1"
					      Semicolon ";"
					  ForExpression
					    ForKeyword "for"
					    LeftParen "("
					    ForRange
					      LiteralExpression
					        IntegerLiteral "0"
					      Range ".."
					      LiteralExpression
					        IntegerLiteral "10"
					    RightParen ")"
					    Payload
					      BitwiseOr "|"
					      BlankIdentifier "_"
					      BitwiseOr "|"
					    ExpressionStatement
					      IfExpression
					        IfKeyword "if"
					        LeftParen "("
					        BinaryExpression
					          IdentifierExpression
					            Identifier "x"
					          GreaterThan ">"
					          LiteralExpression
					            IntegerLiteral "0"
					        RightParen ")"
					        Assignment
					          IdentifierExpression
					            Identifier "x"
					          MinusAssign "-="
					          LiteralExpression
					            IntegerLiteral "1"
					      Semicolon ";"
					  DeferStatement
					    DeferKeyword "defer"
					    IfExpression
					      IfKeyword "if"
					      LeftParen "("
					      IdentifierExpression
					        Identifier "flag"
					      RightParen ")"
					      Assignment
					        IdentifierExpression
					          Identifier "y"
					        Assign "="
					        IdentifierExpression
					          Identifier "false"
					    Semicolon ";"
					  SwitchExpression
					    SwitchKeyword "switch"
					    LeftParen "("
					    IdentifierExpression
					      Identifier "y"
					    RightParen ")"
					    LeftBrace "{"
					    SwitchProng
					      IdentifierExpression
					        Identifier "true"
					      FatArrow "=>"
					      IfExpression
					        IfKeyword "if"
					        LeftParen "("
					        IdentifierExpression
					          Identifier "flag"
					        RightParen ")"
					        Assignment
					          IdentifierExpression
					            Identifier "y"
					          Assign "="
					          IdentifierExpression
					            Identifier "false"
					    Comma ","
					    SwitchProng
					      IdentifierExpression
					        Identifier "false"
					      FatArrow "=>"
					      Assignment
					        IdentifierExpression
					          Identifier "y"
					        Assign "="
					        IdentifierExpression
					          Identifier "true"
					    Comma ","
					    RightBrace "}"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}
}