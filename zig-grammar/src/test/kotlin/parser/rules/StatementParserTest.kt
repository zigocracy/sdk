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
	inner class Assignments {

		@Test
		fun `parses simple, blank, and compound assignments`() {
			val source = """
				{
				    x = 1;
				    _ = foo();
				    count += 2;
				    mask <<= 3;
				    bits <<|= 4;
				    val -%= 5;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					    Semicolon ";"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        BlankIdentifier "_"
					      Assign "="
					      CallExpression
					        IdentifierExpression
					          Identifier "foo"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon ";"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "count"
					      PlusAssign "+="
					      LiteralExpression
					        IntegerLiteral "2"
					    Semicolon ";"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "mask"
					      ShlAssign "<<="
					      LiteralExpression
					        IntegerLiteral "3"
					    Semicolon ";"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "bits"
					      ShlSaturateAssign "<<|="
					      LiteralExpression
					        IntegerLiteral "4"
					    Semicolon ";"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "val"
					      MinusWrapAssign "-%="
					      LiteralExpression
					        IntegerLiteral "5"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses assignment to a postfix lvalue chain`() {
			val source = "{ arr[i].field.* = next; }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      DereferenceExpression
					        FieldAccessExpression
					          IndexExpression
					            IdentifierExpression
					              Identifier "arr"
					            LeftBracket "["
					            IdentifierExpression
					              Identifier "i"
					            RightBracket "]"
					          Dot "."
					          Identifier "field"
					        PtrDereference ".*"
					      Assign "="
					      IdentifierExpression
					        Identifier "next"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses assignment of an initializer with named fields`() {
			val source = "{ point = .{ .x = 1, .y = 2 }; }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "point"
					      Assign "="
					      InitializerExpression
					        Dot "."
					        LeftBrace "{"
					        FieldInitializer
					          Dot "."
					          Identifier "x"
					          Assign "="
					          LiteralExpression
					            IntegerLiteral "1"
					        Comma ","
					        FieldInitializer
					          Dot "."
					          Identifier "y"
					          Assign "="
					          LiteralExpression
					            IntegerLiteral "2"
					        RightBrace "}"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when assignment right-hand side is missing`() {
			val beforeSemicolon = assertExprTree(
				source = "{ x = ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = beforeSemicolon,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ x =".length,
			)

			val beforeNextStatement = """
				{
				    x =
				    const y = 1;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = beforeNextStatement,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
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
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = beforeNextStatement.indexOf('=') + 1,
			)
		}

		@Test
		fun `rejects chained assignment and resynchronizes on the next statement`() {
			val source = """
				{
				    x = y = 1;
				    return x;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      IdentifierExpression
					        Identifier "y"
					    Semicolon [synthetic]
					  UnexpectedTokens
					    Assign "="
					    IntegerLiteral "1"
					    Semicolon ";"
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					      IdentifierExpression
					        Identifier "x"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = source.indexOf("y") + 1,
			)
		}
	}

	@Nested
	inner class Destructuring {

		@Test
		fun `parses destructuring into existing lvalues`() {
			val source = "{ a, b = .{ b, a }; }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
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
					        IdentifierExpression
					          Identifier "a"
					        RightBrace "}"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses destructuring with typed and aligned var bindings`() {
			val source = "{ const a, var b: u32 align(4) = tuple; }"
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      VarBinding
					        ConstKeyword "const"
					        Identifier "a"
					      Comma ","
					      VarBinding
					        VarKeyword "var"
					        Identifier "b"
					        Colon ":"
					        IdentifierExpression
					          Identifier "u32"
					        Alignment
					          AlignKeyword "align"
					          LeftParen "("
					          LiteralExpression
					            IntegerLiteral "4"
					          RightParen ")"
					      Assign "="
					      IdentifierExpression
					        Identifier "tuple"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses mixed var bindings, expressions, and blank targets in both orders`() {
			val source = """
				{
				    const a, b, _ = first();
				    x, var y: i32 = second();
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      VarBinding
					        ConstKeyword "const"
					        Identifier "a"
					      Comma ","
					      IdentifierExpression
					        Identifier "b"
					      Comma ","
					      IdentifierExpression
					        BlankIdentifier "_"
					      Assign "="
					      CallExpression
					        IdentifierExpression
					          Identifier "first"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon ";"
					  ExpressionStatement
					    DestructuringAssignment
					      IdentifierExpression
					        Identifier "x"
					      Comma ","
					      VarBinding
					        VarKeyword "var"
					        Identifier "y"
					        Colon ":"
					        IdentifierExpression
					          Identifier "i32"
					      Assign "="
					      CallExpression
					        IdentifierExpression
					          Identifier "second"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when a destructuring target or right-hand side is missing`() {
			val missingTarget = assertExprTree(
				source = "{ a, = .{ 1, 2 }; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      IdentifierExpression
					        Identifier "a"
					      Comma ","
					      PlaceholderExpression
					      Assign "="
					      InitializerExpression
					        Dot "."
					        LeftBrace "{"
					        LiteralExpression
					          IntegerLiteral "1"
					        Comma ","
					        LiteralExpression
					          IntegerLiteral "2"
					        RightBrace "}"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingTarget,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ a,".length,
			)

			val missingBindingName = assertExprTree(
				source = "{ const , var b = tuple; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      VarBinding
					        ConstKeyword "const"
					        Identifier [synthetic]
					      Comma ","
					      VarBinding
					        VarKeyword "var"
					        Identifier "b"
					      Assign "="
					      IdentifierExpression
					        Identifier "tuple"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingBindingName,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "{ const".length,
			)

			val missingRhs = assertExprTree(
				source = "{ a, b = ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      IdentifierExpression
					        Identifier "a"
					      Comma ","
					      IdentifierExpression
					        Identifier "b"
					      Assign "="
					      PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingRhs,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ a, b =".length,
			)
		}

		@Test
		fun `reports compound destructuring diagnostic and keeps right-hand side`() {
			val source = """
				{
				    a, b += .{ 1, 2 };
				    return a;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    DestructuringAssignment
					      IdentifierExpression
					        Identifier "a"
					      Comma ","
					      IdentifierExpression
					        Identifier "b"
					      PlusAssign "+="
					      InitializerExpression
					        Dot "."
					        LeftBrace "{"
					        LiteralExpression
					          IntegerLiteral "1"
					        Comma ","
					        LiteralExpression
					          IntegerLiteral "2"
					        RightBrace "}"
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
				code = DiagnosticCode.ParserError.CompoundDestructuringAssignment(TokenKind.PlusAssign),
				startOffset = source.indexOf("+="),
				width = "+=".length,
			)
		}
	}

	@Nested
	inner class LabelsAndJumps {

		@Test
		fun `parses labeled block as statement and as value expression`() {
			val stmtSource = """
				{
				    outer: {
				        break :outer;
				    }
				    return;
				}
			""".trimIndent()
			val stmtStream = assertExprTree(
				source = stmtSource,
				expectedTree = """
					Block
					  LeftBrace "{"
					  Block
					    LabelDeclaration
					      Identifier "outer"
					      Colon ":"
					    LeftBrace "{"
					    ExpressionStatement
					      BreakExpression
					        BreakKeyword "break"
					        LabelReference
					          Colon ":"
					          Identifier "outer"
					      Semicolon ";"
					    RightBrace "}"
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stmtStream)

			val exprSource = "const x = blk: { break :blk 42; };"
			val exprStream = assertTree(
				source = exprSource,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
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
					          LiteralExpression
					            IntegerLiteral "42"
					        Semicolon ";"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(exprStream)
		}

		@Test
		fun `parses labeled block in postfix, initializer, and return type positions`() {
			val fieldAccess = assertTree(
				source = "const x = blk: { break :blk s; }.field;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    FieldAccessExpression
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
					            IdentifierExpression
					              Identifier "s"
					          Semicolon ";"
					        RightBrace "}"
					      Dot "."
					      Identifier "field"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(fieldAccess)

			val typedInit = assertTree(
				source = "const p = blk: { break :blk Point; }{ .x = 1 };",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "p"
					    Assign "="
					    InitializerExpression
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
					            IdentifierExpression
					              Identifier "Point"
					          Semicolon ";"
					        RightBrace "}"
					      LeftBrace "{"
					      FieldInitializer
					        Dot "."
					        Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(typedInit)

			val fnReturn = assertTree(
				source = "fn f() blk: { break :blk u32; } {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "f"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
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
					          IdentifierExpression
					            Identifier "u32"
					        Semicolon ";"
					      RightBrace "}"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(fnReturn)
		}

		@Test
		fun `parses bare, valued, and labeled break and continue expressions`() {
			val source = """
				{
				    break;
				    break 1;
				    break :blk a + b;
				    continue;
				    continue :loop;
				    continue :sw next_state;
				    const x = maybe orelse break :blk 0;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    BreakExpression
					      BreakKeyword "break"
					    Semicolon ";"
					  ExpressionStatement
					    BreakExpression
					      BreakKeyword "break"
					      LiteralExpression
					        IntegerLiteral "1"
					    Semicolon ";"
					  ExpressionStatement
					    BreakExpression
					      BreakKeyword "break"
					      LabelReference
					        Colon ":"
					        Identifier "blk"
					      BinaryExpression
					        IdentifierExpression
					          Identifier "a"
					        Plus "+"
					        IdentifierExpression
					          Identifier "b"
					    Semicolon ";"
					  ExpressionStatement
					    ContinueExpression
					      ContinueKeyword "continue"
					    Semicolon ";"
					  ExpressionStatement
					    ContinueExpression
					      ContinueKeyword "continue"
					      LabelReference
					        Colon ":"
					        Identifier "loop"
					    Semicolon ";"
					  ExpressionStatement
					    ContinueExpression
					      ContinueKeyword "continue"
					      LabelReference
					        Colon ":"
					        Identifier "sw"
					      IdentifierExpression
					        Identifier "next_state"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "maybe"
					      OrelseKeyword "orelse"
					      BreakExpression
					        BreakKeyword "break"
					        LabelReference
					          Colon ":"
					          Identifier "blk"
					        LiteralExpression
					          IntegerLiteral "0"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers mid-edit when label name is missing after colon`() {
			val beforeSemicolon = assertExprTree(
				source = "{ break : ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    BreakExpression
					      BreakKeyword "break"
					      LabelReference
					        Colon ":"
					        Identifier [synthetic]
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = beforeSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "{ break :".length,
			)

			val deletedNameKeepsValue = assertExprTree(
				source = "{ break : 42; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    BreakExpression
					      BreakKeyword "break"
					      LabelReference
					        Colon ":"
					        Identifier [synthetic]
					      LiteralExpression
					        IntegerLiteral "42"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = deletedNameKeepsValue,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "{ break :".length,
			)

			val midEditBeforeNextStmt = """
				blk: {
				    break :
				    const x = 1;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = midEditBeforeNextStmt,
				expectedTree = """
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
					        Identifier [synthetic]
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
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = midEditBeforeNextStmt.lastIndexOf(':') + 1,
			)
		}

		@Test
		fun `recovers when semicolon is omitted before closing brace or labeled block is unclosed`() {
			val missingSemicolon = assertExprTree(
				source = "blk: { break :blk 1 }",
				expectedTree = """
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
					      LiteralExpression
					        IntegerLiteral "1"
					    Semicolon [synthetic]
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "blk: { break :blk 1".length,
			)

			val unclosedSource = "const x = blk: { break :blk 1;"
			val unclosed = assertTree(
				source = unclosedSource,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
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
					          LiteralExpression
					            IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace [synthetic]
					    Semicolon [synthetic]
				""",
			)
			assertSingleDiagnostic(
				stream = unclosed,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				startOffset = unclosedSource.length,
			)
		}
	}

	@Nested
	inner class DeferStatements {

		@Test
		fun `parses defer with expression, assignment, destructuring, and blocks`() {
			val source = """
				{
				    defer close();
				    defer x = 0;
				    defer a, b = .{ 1, 2 };
				    defer {
				        cleanup();
				    }
				    defer blk: {
				        break :blk;
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  DeferStatement
					    DeferKeyword "defer"
					    CallExpression
					      IdentifierExpression
					        Identifier "close"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    Semicolon ";"
					  DeferStatement
					    DeferKeyword "defer"
					    Assignment
					      IdentifierExpression
					        Identifier "x"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "0"
					    Semicolon ";"
					  DeferStatement
					    DeferKeyword "defer"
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
					        LiteralExpression
					          IntegerLiteral "1"
					        Comma ","
					        LiteralExpression
					          IntegerLiteral "2"
					        RightBrace "}"
					    Semicolon ";"
					  DeferStatement
					    DeferKeyword "defer"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "cleanup"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  DeferStatement
					    DeferKeyword "defer"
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
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses errdefer with and without capture payload`() {
			val source = """
				{
				    errdefer rollback();
				    errdefer {
				        cleanup();
				    }
				    errdefer |err| log(err);
				    errdefer |_| {
				        abort();
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    CallExpression
					      IdentifierExpression
					        Identifier "rollback"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    Semicolon ";"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "cleanup"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    Payload
					      BitwiseOr "|"
					      Identifier "err"
					      BitwiseOr "|"
					    CallExpression
					      IdentifierExpression
					        Identifier "log"
					      ArgumentList
					        LeftParen "("
					        IdentifierExpression
					          Identifier "err"
					        RightParen ")"
					    Semicolon ";"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    Payload
					      BitwiseOr "|"
					      BlankIdentifier "_"
					      BitwiseOr "|"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "abort"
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
		fun `recovers from missing defer body, missing semicolon, and unfinished errdefer payload`() {
			val emptyDefer = assertExprTree(
				source = "{ defer ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  DeferStatement
					    DeferKeyword "defer"
					    PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyDefer,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ defer".length,
			)

			val missingSemicolon = assertExprTree(
				source = "{ defer close() return; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  DeferStatement
					    DeferKeyword "defer"
					    CallExpression
					      IdentifierExpression
					        Identifier "close"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    Semicolon [synthetic]
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ defer close()".length,
			)

			val unclosedPayload = assertExprTree(
				source = "{ errdefer |err cleanup(); }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    Payload
					      BitwiseOr "|"
					      Identifier "err"
					      BitwiseOr [synthetic]
					    CallExpression
					      IdentifierExpression
					        Identifier "cleanup"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = unclosedPayload,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.BitwiseOr),
				startOffset = "{ errdefer |err".length,
			)

			val midEditPayload = """
				{
				    errdefer |
				    const x = 1;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = midEditPayload,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ErrdeferStatement
					    ErrdeferKeyword "errdefer"
					    Payload
					      BitwiseOr "|"
					      Identifier [synthetic]
					      BitwiseOr [synthetic]
					    PlaceholderExpression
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
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = midEditPayload.indexOf('|') + 1,
			)
		}
	}

	@Nested
	inner class ComptimeConstructs {

		@Test
		fun `parses comptime blocks, local vars, assignments, and destructuring`() {
			val source = """
				{
				    comptime {
				        check();
				    }
				    comptime blk: {
				        break :blk;
				    }
				    comptime var i: usize = 0;
				    comptime i += 1;
				    comptime var a, var b = .{ 1, 2 };
				    comptime x, y = .{ 3, 4 };
				    const c, const d = comptime .{ 5, 6 };
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ComptimeExpression
					    ComptimeKeyword "comptime"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "check"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  ComptimeExpression
					    ComptimeKeyword "comptime"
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
					  VarDeclaration
					    ComptimeKeyword "comptime"
					    VarKeyword "var"
					    Identifier "i"
					    Colon ":"
					    IdentifierExpression
					      Identifier "usize"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "0"
					    Semicolon ";"
					  ExpressionStatement
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      Assignment
					        IdentifierExpression
					          Identifier "i"
					        PlusAssign "+="
					        LiteralExpression
					          IntegerLiteral "1"
					    Semicolon ";"
					  ExpressionStatement
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      DestructuringAssignment
					        VarBinding
					          VarKeyword "var"
					          Identifier "a"
					        Comma ","
					        VarBinding
					          VarKeyword "var"
					          Identifier "b"
					        Assign "="
					        InitializerExpression
					          Dot "."
					          LeftBrace "{"
					          LiteralExpression
					            IntegerLiteral "1"
					          Comma ","
					          LiteralExpression
					            IntegerLiteral "2"
					          RightBrace "}"
					    Semicolon ";"
					  ExpressionStatement
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      DestructuringAssignment
					        IdentifierExpression
					          Identifier "x"
					        Comma ","
					        IdentifierExpression
					          Identifier "y"
					        Assign "="
					        InitializerExpression
					          Dot "."
					          LeftBrace "{"
					          LiteralExpression
					            IntegerLiteral "3"
					          Comma ","
					          LiteralExpression
					            IntegerLiteral "4"
					          RightBrace "}"
					    Semicolon ";"
					  ExpressionStatement
					    DestructuringAssignment
					      VarBinding
					        ConstKeyword "const"
					        Identifier "c"
					      Comma ","
					      VarBinding
					        ConstKeyword "const"
					        Identifier "d"
					      Assign "="
					      ComptimeExpression
					        ComptimeKeyword "comptime"
					        InitializerExpression
					          Dot "."
					          LeftBrace "{"
					          LiteralExpression
					            IntegerLiteral "5"
					          Comma ","
					          LiteralExpression
					            IntegerLiteral "6"
					          RightBrace "}"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses comptime in value and type expression positions`() {
			val valueExpr = assertTree(
				source = "const n = comptime compute(1) + 2;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "n"
					    Assign "="
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      BinaryExpression
					        CallExpression
					          IdentifierExpression
					            Identifier "compute"
					          ArgumentList
					            LeftParen "("
					            LiteralExpression
					              IntegerLiteral "1"
					            RightParen ")"
					        Plus "+"
					        LiteralExpression
					          IntegerLiteral "2"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(valueExpr)

			val returnType = assertTree(
				source = "fn make() comptime Result(u32) {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "make"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      CallExpression
					        IdentifierExpression
					          Identifier "Result"
					        ArgumentList
					          LeftParen "("
					          IdentifierExpression
					            Identifier "u32"
					          RightParen ")"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(returnType)
		}

		@Test
		fun `recovers from missing comptime body and missing semicolon`() {
			val emptyComptime = assertExprTree(
				source = "{ comptime ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyComptime,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ comptime".length,
			)

			val missingSemicolon = assertExprTree(
				source = "{ comptime check() return; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    ComptimeExpression
					      ComptimeKeyword "comptime"
					      CallExpression
					        IdentifierExpression
					          Identifier "check"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon [synthetic]
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ comptime check()".length,
			)
		}
	}

	@Nested
	inner class AsyncConstructs {

		@Test
		fun `parses suspend statements with expression, assignment, and block bodies`() {
			val source = """
				{
				    suspend work();
				    suspend state = 1;
				    suspend {
				        yield();
				    }
				    suspend blk: {
				        break :blk;
				    }
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  SuspendStatement
					    SuspendKeyword "suspend"
					    CallExpression
					      IdentifierExpression
					        Identifier "work"
					      ArgumentList
					        LeftParen "("
					        RightParen ")"
					    Semicolon ";"
					  SuspendStatement
					    SuspendKeyword "suspend"
					    Assignment
					      IdentifierExpression
					        Identifier "state"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					    Semicolon ";"
					  SuspendStatement
					    SuspendKeyword "suspend"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "yield"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  SuspendStatement
					    SuspendKeyword "suspend"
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
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses nosuspend blocks, statements, and value expressions`() {
			val blockSource = """
				{
				    nosuspend {
				        poll();
				    }
				    nosuspend blk: {
				        break :blk;
				    }
				    nosuspend send();
				    nosuspend ready = 1;
				}
			""".trimIndent()
			val blockStream = assertExprTree(
				source = blockSource,
				expectedTree = """
					Block
					  LeftBrace "{"
					  NosuspendExpression
					    NosuspendKeyword "nosuspend"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        CallExpression
					          IdentifierExpression
					            Identifier "poll"
					          ArgumentList
					            LeftParen "("
					            RightParen ")"
					        Semicolon ";"
					      RightBrace "}"
					  NosuspendExpression
					    NosuspendKeyword "nosuspend"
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
					  ExpressionStatement
					    NosuspendExpression
					      NosuspendKeyword "nosuspend"
					      CallExpression
					        IdentifierExpression
					          Identifier "send"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon ";"
					  ExpressionStatement
					    NosuspendExpression
					      NosuspendKeyword "nosuspend"
					      Assignment
					        IdentifierExpression
					          Identifier "ready"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(blockStream)

			val valueExpr = assertTree(
				source = "const v = nosuspend call(1) + 2;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "v"
					    Assign "="
					    NosuspendExpression
					      NosuspendKeyword "nosuspend"
					      BinaryExpression
					        CallExpression
					          IdentifierExpression
					            Identifier "call"
					          ArgumentList
					            LeftParen "("
					            LiteralExpression
					              IntegerLiteral "1"
					            RightParen ")"
					        Plus "+"
					        LiteralExpression
					          IntegerLiteral "2"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(valueExpr)
		}

		@Test
		fun `parses resume statements and expressions`() {
			val source = """
				{
				    resume frame;
				    const r = maybe orelse resume frame;
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    ResumeExpression
					      ResumeKeyword "resume"
					      IdentifierExpression
					        Identifier "frame"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "r"
					    Assign "="
					    BinaryExpression
					      IdentifierExpression
					        Identifier "maybe"
					      OrelseKeyword "orelse"
					      ResumeExpression
					        ResumeKeyword "resume"
					        IdentifierExpression
					          Identifier "frame"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers from missing operands and missing semicolons in async constructs`() {
			val emptyResume = assertExprTree(
				source = "{ resume ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    ResumeExpression
					      ResumeKeyword "resume"
					      PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyResume,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ resume".length,
			)

			val emptyNosuspend = assertExprTree(
				source = "{ nosuspend ; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    NosuspendExpression
					      NosuspendKeyword "nosuspend"
					      PlaceholderExpression
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = emptyNosuspend,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "{ nosuspend".length,
			)

			val midEditSuspend = """
				{
				    suspend
				    const x = 1;
				}
			""".trimIndent()
			val suspendStream = assertExprTree(
				source = midEditSuspend,
				expectedTree = """
					Block
					  LeftBrace "{"
					  SuspendStatement
					    SuspendKeyword "suspend"
					    PlaceholderExpression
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
				stream = suspendStream,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = midEditSuspend.indexOf("suspend") + "suspend".length,
			)

			val missingSemicolon = assertExprTree(
				source = "{ nosuspend call() return; }",
				expectedTree = """
					Block
					  LeftBrace "{"
					  ExpressionStatement
					    NosuspendExpression
					      NosuspendKeyword "nosuspend"
					      CallExpression
					        IdentifierExpression
					          Identifier "call"
					        ArgumentList
					          LeftParen "("
					          RightParen ")"
					    Semicolon [synthetic]
					  ExpressionStatement
					    ReturnExpression
					      ReturnKeyword "return"
					    Semicolon ";"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingSemicolon,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon),
				startOffset = "{ nosuspend call()".length,
			)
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

		@Test
		fun `preserves following statement and next function after unclosed parens in unexpected tokens`() {
			val source = """
				fn broken() void {
				    == ((1, 2;
				    const x = 10;
				}
				pub fn ok() void {}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "broken"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    IdentifierExpression
					      Identifier "void"
					    Block
					      LeftBrace "{"
					      UnexpectedTokens
					        Equals "=="
					        LeftParen "("
					        LeftParen "("
					        IntegerLiteral "1"
					        Comma ","
					        IntegerLiteral "2"
					        Semicolon ";"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "10"
					        Semicolon ";"
					      RightBrace "}"
					  FnDeclaration
					    PubKeyword "pub"
					    FnKeyword "fn"
					    Identifier "ok"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    IdentifierExpression
					      Identifier "void"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Equals),
				startOffset = source.indexOf("=="),
				width = "== ((1, 2;".length,
			)
		}
	}
}