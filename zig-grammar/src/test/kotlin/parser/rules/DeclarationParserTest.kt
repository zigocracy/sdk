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

	@Nested
	inner class FunctionDeclarations {

		@Test
		fun `parses function with clauses and inferred error return type`() {
			val source = """
				/// Adds two numbers.
				pub export fn add(a: i32, b: i32) align(4) linksection(".text") callconv(.c) !i32 {
				    return a + b;
				}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    DocComment "/// Adds two numbers."
					    PubKeyword "pub"
					    ExportKeyword "export"
					    FnKeyword "fn"
					    Identifier "add"
					    ParameterList
					      LeftParen "("
					      Parameter
					        Identifier "a"
					        Colon ":"
					        IdentifierExpression
					          Identifier "i32"
					      Comma ","
					      Parameter
					        Identifier "b"
					        Colon ":"
					        IdentifierExpression
					          Identifier "i32"
					      RightParen ")"
					    Alignment
					      AlignKeyword "align"
					      LeftParen "("
					      LiteralExpression
					        IntegerLiteral "4"
					      RightParen ")"
					    LinkSection
					      LinksectionKeyword "linksection"
					      LeftParen "("
					      LiteralExpression
					        StringLiteral "\".text\""
					      RightParen ")"
					    CallConv
					      CallconvKeyword "callconv"
					      LeftParen "("
					      DotIdentifierExpression
					        Dot "."
					        Identifier "c"
					      RightParen ")"
					    ExclamationMark "!"
					    IdentifierExpression
					      Identifier "i32"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        ReturnExpression
					          ReturnKeyword "return"
					          BinaryExpression
					            IdentifierExpression
					              Identifier "a"
					            Plus "+"
					            IdentifierExpression
					              Identifier "b"
					        Semicolon ";"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses comptime, noalias, anytype, blank-named, and variadic parameters`() {
			val source = "fn invoke(comptime T: type, noalias ptr: *T, _: anytype, ...) void {}"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "invoke"
					    ParameterList
					      LeftParen "("
					      Parameter
					        ComptimeKeyword "comptime"
					        Identifier "T"
					        Colon ":"
					        IdentifierExpression
					          Identifier "type"
					      Comma ","
					      Parameter
					        NoaliasKeyword "noalias"
					        Identifier "ptr"
					        Colon ":"
					        PointerType
					          Asterisk "*"
					          IdentifierExpression
					            Identifier "T"
					      Comma ","
					      Parameter
					        BlankIdentifier "_"
					        Colon ":"
					        AnytypeKeyword "anytype"
					      Comma ","
					      Parameter
					        Ellipsis "..."
					      RightParen ")"
					    IdentifierExpression
					      Identifier "void"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses extern prototype and function type`() {
			val source = """
				extern "c" fn puts(s: [*:0]const u8) c_int;
				const Callback = fn (u32, []const u8) callconv(.c) void;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    ExternKeyword "extern"
					    StringLiteral "\"c\""
					    FnKeyword "fn"
					    Identifier "puts"
					    ParameterList
					      LeftParen "("
					      Parameter
					        Identifier "s"
					        Colon ":"
					        PointerType
					          LeftBracket "["
					          Asterisk "*"
					          Colon ":"
					          LiteralExpression
					            IntegerLiteral "0"
					          RightBracket "]"
					          ConstKeyword "const"
					          IdentifierExpression
					            Identifier "u8"
					      RightParen ")"
					    IdentifierExpression
					      Identifier "c_int"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Callback"
					    Assign "="
					    FnType
					      FnKeyword "fn"
					      ParameterList
					        LeftParen "("
					        Parameter
					          IdentifierExpression
					            Identifier "u32"
					        Comma ","
					        Parameter
					          PointerType
					            LeftBracket "["
					            RightBracket "]"
					            ConstKeyword "const"
					            IdentifierExpression
					              Identifier "u8"
					        RightParen ")"
					      CallConv
					        CallconvKeyword "callconv"
					        LeftParen "("
					        DotIdentifierExpression
					          Dot "."
					          Identifier "c"
					        RightParen ")"
					      IdentifierExpression
					        Identifier "void"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses var declaration with alignment, addrspace, and linksection`() {
			val source = """const buf: u32 align(8) addrspace(.generic) linksection(".data") = 0;"""
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "buf"
					    Colon ":"
					    IdentifierExpression
					      Identifier "u32"
					    Alignment
					      AlignKeyword "align"
					      LeftParen "("
					      LiteralExpression
					        IntegerLiteral "8"
					      RightParen ")"
					    AddrSpace
					      AddrspaceKeyword "addrspace"
					      LeftParen "("
					      DotIdentifierExpression
					        Dot "."
					        Identifier "generic"
					      RightParen ")"
					    LinkSection
					      LinksectionKeyword "linksection"
					      LeftParen "("
					      LiteralExpression
					        StringLiteral "\".data\""
					      RightParen ")"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "0"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class FunctionRecovery {

		@Test
		fun `recovers body when function header is incomplete`() {
			val source = """
				fn {
				    return 0;
				}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier [synthetic]
					    ParameterList
					      LeftParen [synthetic]
					      RightParen [synthetic]
					    PlaceholderExpression
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        ReturnExpression
					          ReturnKeyword "return"
					          LiteralExpression
					            IntegerLiteral "0"
					        Semicolon ";"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "fn".length,
			)
		}

		@Test
		fun `recovers from missing parameter type and leading comma`() {
			val missingType = assertTree(
				source = "fn foo(a: , b: u32) void {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "foo"
					    ParameterList
					      LeftParen "("
					      Parameter
					        Identifier "a"
					        Colon ":"
					        PlaceholderExpression
					      Comma ","
					      Parameter
					        Identifier "b"
					        Colon ":"
					        IdentifierExpression
					          Identifier "u32"
					      RightParen ")"
					    IdentifierExpression
					      Identifier "void"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingType,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "fn foo(a:".length,
			)

			val leadingComma = assertTree(
				source = "fn foo(, b: u32) void {}",
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "foo"
					    ParameterList
					      LeftParen "("
					      UnexpectedTokens
					        Comma ","
					      Parameter
					        Identifier "b"
					        Colon ":"
					        IdentifierExpression
					          Identifier "u32"
					      RightParen ")"
					    IdentifierExpression
					      Identifier "void"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = leadingComma,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Comma),
				startOffset = "fn foo(".length,
				width = 1,
			)
		}

		@Test
		fun `recovers when a non-type keyword appears inside a parameter list`() {
			val source = "fn foo(a: u32, break, b: u32) void {}"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "foo"
					    ParameterList
					      LeftParen "("
					      Parameter
					        Identifier "a"
					        Colon ":"
					        IdentifierExpression
					          Identifier "u32"
					      Comma ","
					      UnexpectedTokens
					        BreakKeyword "break"
					        Comma ","
					      Parameter
					        Identifier "b"
					        Colon ":"
					        IdentifierExpression
					          Identifier "u32"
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
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.BreakKeyword),
				startOffset = source.indexOf("break"),
				width = "break,".length,
			)
		}
	}

	@Nested
	inner class TestDeclarations {

		@Test
		fun `parses anonymous, string-named, and identifier-named test declarations`() {
			val source = """
				test {
				    const x = 1;
				}
				test "addition" {
				    _ = 1 + 1;
				}
				test Foo {
				    _ = Foo;
				}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  TestDeclaration
					    TestKeyword "test"
					    Block
					      LeftBrace "{"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace "}"
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"addition\""
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        Assignment
					          IdentifierExpression
					            BlankIdentifier "_"
					          Assign "="
					          BinaryExpression
					            LiteralExpression
					              IntegerLiteral "1"
					            Plus "+"
					            LiteralExpression
					              IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace "}"
					  TestDeclaration
					    TestKeyword "test"
					    Identifier "Foo"
					    Block
					      LeftBrace "{"
					      ExpressionStatement
					        Assignment
					          IdentifierExpression
					            BlankIdentifier "_"
					          Assign "="
					          IdentifierExpression
					            Identifier "Foo"
					        Semicolon ";"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when test block is missing before the next declaration`() {
			val namedSource = """
				test "pending"
				const x = 1;
			""".trimIndent()
			val namedStream = assertTree(
				source = namedSource,
				expectedTree = """
					File
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"pending\""
					    Block
					      LeftBrace [synthetic]
					      RightBrace [synthetic]
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = namedStream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftBrace),
				startOffset = """test "pending"""".length,
			)

			val bareSource = """
				test
				fn helper() void {}
			""".trimIndent()
			val bareStream = assertTree(
				source = bareSource,
				expectedTree = """
					File
					  TestDeclaration
					    TestKeyword "test"
					    Block
					      LeftBrace [synthetic]
					      RightBrace [synthetic]
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "helper"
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
				stream = bareStream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftBrace),
				startOffset = "test".length,
			)
		}

		@Test
		fun `recovers when a stray token appears before the test block`() {
			val source = "test 123 { const x = 1; }"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  TestDeclaration
					    TestKeyword "test"
					    Block
					      UnexpectedTokens
					        IntegerLiteral "123"
					      LeftBrace "{"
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
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.IntegerLiteral),
				startOffset = source.indexOf("123"),
				width = "123".length,
			)
		}

		@Test
		fun `preserves test declaration when preceded by a doc comment or pub modifier`() {
			val docSource = """
				/// stray doc
				test "foo" {}
			""".trimIndent()
			val docStream = assertTree(
				source = docSource,
				expectedTree = """
					File
					  PlaceholderDeclaration
					    DocComment "/// stray doc"
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"foo\""
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = docStream,
				code = DiagnosticCode.ParserError.ExpectedDeclaration,
				startOffset = "/// stray doc".length,
			)

			val pubSource = """pub test "foo" {}"""
			val pubStream = assertTree(
				source = pubSource,
				expectedTree = """
					File
					  PlaceholderDeclaration
					    PubKeyword "pub"
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"foo\""
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = pubStream,
				code = DiagnosticCode.ParserError.ExpectedDeclaration,
				startOffset = "pub".length,
			)
		}

		@Test
		fun `closes an unclosed test block before a following test declaration`() {
			val source = """
				test "first" {
				    const x = 1;
				test "second" {}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"first\""
					    Block
					      LeftBrace "{"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "x"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "1"
					        Semicolon ";"
					      RightBrace [synthetic]
					  TestDeclaration
					    TestKeyword "test"
					    StringLiteral "\"second\""
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				startOffset = source.indexOf(';') + 1,
			)
		}
	}

	@Nested
	inner class ComptimeDeclarations {

		@Test
		fun `parses container-level comptime block declaration`() {
			val source = """
				comptime {
				    const ok = true;
				    _ = ok;
				}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  ComptimeDeclaration
					    ComptimeKeyword "comptime"
					    Block
					      LeftBrace "{"
					      VarDeclaration
					        ConstKeyword "const"
					        Identifier "ok"
					        Assign "="
					        IdentifierExpression
					          Identifier "true"
					        Semicolon ";"
					      ExpressionStatement
					        Assignment
					          IdentifierExpression
					            BlankIdentifier "_"
					          Assign "="
					          IdentifierExpression
					            Identifier "ok"
					        Semicolon ";"
					      RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when comptime block is missing before the next declaration`() {
			val source = """
				comptime
				const x = 1;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  ComptimeDeclaration
					    ComptimeKeyword "comptime"
					    Block
					      LeftBrace [synthetic]
					      RightBrace [synthetic]
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftBrace),
				startOffset = "comptime".length,
			)
		}

		@Test
		fun `recovers when a stray token appears before the comptime block`() {
			val source = "comptime 123 { const x = 1; }"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  ComptimeDeclaration
					    ComptimeKeyword "comptime"
					    Block
					      UnexpectedTokens
					        IntegerLiteral "123"
					      LeftBrace "{"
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
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.IntegerLiteral),
				startOffset = source.indexOf("123"),
				width = "123".length,
			)
		}

		@Test
		fun `preserves comptime declaration when preceded by a doc comment or pub modifier`() {
			val docSource = """
				/// stray doc
				comptime {}
			""".trimIndent()
			val docStream = assertTree(
				source = docSource,
				expectedTree = """
					File
					  PlaceholderDeclaration
					    DocComment "/// stray doc"
					  ComptimeDeclaration
					    ComptimeKeyword "comptime"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = docStream,
				code = DiagnosticCode.ParserError.ExpectedDeclaration,
				startOffset = "/// stray doc".length,
			)

			val pubSource = "pub comptime {}"
			val pubStream = assertTree(
				source = pubSource,
				expectedTree = """
					File
					  PlaceholderDeclaration
					    PubKeyword "pub"
					  ComptimeDeclaration
					    ComptimeKeyword "comptime"
					    Block
					      LeftBrace "{"
					      RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = pubStream,
				code = DiagnosticCode.ParserError.ExpectedDeclaration,
				startOffset = "pub".length,
			)
		}
	}
}