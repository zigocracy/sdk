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

		@Test
		fun `parses dot identifier, error access, unreachable, and builtin call`() {
			val dotStream = assertExprTree(
				source = ".ok",
				expectedTree = """
					DotIdentifierExpression
					  Dot "."
					  Identifier "ok"
				""",
			)
			assertNoDiagnostics(dotStream)

			val errorStream = assertExprTree(
				source = "error.OutOfMemory",
				expectedTree = """
					ErrorAccessExpression
					  ErrorKeyword "error"
					  Dot "."
					  Identifier "OutOfMemory"
				""",
			)
			assertNoDiagnostics(errorStream)

			val unreachableStream = assertExprTree(
				source = "unreachable",
				expectedTree = """
					UnreachableExpression
					  UnreachableKeyword "unreachable"
				""",
			)
			assertNoDiagnostics(unreachableStream)

			val builtinStream = assertExprTree(
				source = """@import("std")""",
				expectedTree = """
					BuiltinCallExpression
					  BuiltinIdentifier "@import"
					  ArgumentList
					    LeftParen "("
					    LiteralExpression
					      StringLiteral "\"std\""
					    RightParen ")"
				""",
			)
			assertNoDiagnostics(builtinStream)
		}
	}

	@Nested
	inner class PostfixExpressions {

		@Test
		fun `parses chained field access, dereference, and optional unwrap`() {
			val stream = assertExprTree(
				source = "a.b.*.?[0]",
				expectedTree = """
					IndexExpression
					  OptionalUnwrapExpression
					    DereferenceExpression
					      FieldAccessExpression
					        IdentifierExpression
					          Identifier "a"
					        Dot "."
					        Identifier "b"
					      PtrDereference ".*"
					    OptionalUnwrap ".?"
					  LeftBracket "["
					  LiteralExpression
					    IntegerLiteral "0"
					  RightBracket "]"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses all slice forms with optional end and sentinel`() {
			val openEnded = assertExprTree(
				source = "a[0..]",
				expectedTree = """
					SliceExpression
					  IdentifierExpression
					    Identifier "a"
					  LeftBracket "["
					  LiteralExpression
					    IntegerLiteral "0"
					  Range ".."
					  RightBracket "]"
				""",
			)
			assertNoDiagnostics(openEnded)

			val sentinelOnly = assertExprTree(
				source = "a[0.. :0]",
				expectedTree = """
					SliceExpression
					  IdentifierExpression
					    Identifier "a"
					  LeftBracket "["
					  LiteralExpression
					    IntegerLiteral "0"
					  Range ".."
					  Colon ":"
					  LiteralExpression
					    IntegerLiteral "0"
					  RightBracket "]"
				""",
			)
			assertNoDiagnostics(sentinelOnly)

			val fullSlice = assertExprTree(
				source = "a[0..n:0]",
				expectedTree = """
					SliceExpression
					  IdentifierExpression
					    Identifier "a"
					  LeftBracket "["
					  LiteralExpression
					    IntegerLiteral "0"
					  Range ".."
					  IdentifierExpression
					    Identifier "n"
					  Colon ":"
					  LiteralExpression
					    IntegerLiteral "0"
					  RightBracket "]"
				""",
			)
			assertNoDiagnostics(fullSlice)
		}

		@Test
		fun `parses nested calls, trailing commas, and decl literal calls`() {
			val nestedCall = assertExprTree(
				source = "foo(bar(1, 2), 3,)",
				expectedTree = """
					CallExpression
					  IdentifierExpression
					    Identifier "foo"
					  ArgumentList
					    LeftParen "("
					    CallExpression
					      IdentifierExpression
					        Identifier "bar"
					      ArgumentList
					        LeftParen "("
					        LiteralExpression
					          IntegerLiteral "1"
					        Comma ","
					        LiteralExpression
					          IntegerLiteral "2"
					        RightParen ")"
					    Comma ","
					    LiteralExpression
					      IntegerLiteral "3"
					    Comma ","
					    RightParen ")"
				""",
			)
			assertNoDiagnostics(nestedCall)

			val declLiteralCall = assertExprTree(
				source = ".init(1, 2)",
				expectedTree = """
					CallExpression
					  DotIdentifierExpression
					    Dot "."
					    Identifier "init"
					  ArgumentList
					    LeftParen "("
					    LiteralExpression
					      IntegerLiteral "1"
					    Comma ","
					    LiteralExpression
					      IntegerLiteral "2"
					    RightParen ")"
				""",
			)
			assertNoDiagnostics(declLiteralCall)
		}

		@Test
		fun `binds postfix chains tighter than prefix unary operators`() {
			val stream = assertExprTree(
				source = "-a.b(1).*",
				expectedTree = """
					UnaryExpression
					  Minus "-"
					  DereferenceExpression
					    CallExpression
					      FieldAccessExpression
					        IdentifierExpression
					          Identifier "a"
					        Dot "."
					        Identifier "b"
					      ArgumentList
					        LeftParen "("
					        LiteralExpression
					          IntegerLiteral "1"
					        RightParen ")"
					    PtrDereference ".*"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class TypeCombinators {

		@Test
		fun `parses nested optional types`() {
			val stream = assertExprTree(
				source = "??u32",
				expectedTree = """
					OptionalType
					  QuestionMark "?"
					  OptionalType
					    QuestionMark "?"
					    IdentifierExpression
					      Identifier "u32"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses error union expressions and composes them with optionals`() {
			val errorUnionOptional = assertExprTree(
				source = "E!?u32",
				expectedTree = """
					ErrorUnionExpression
					  IdentifierExpression
					    Identifier "E"
					  ExclamationMark "!"
					  OptionalType
					    QuestionMark "?"
					    IdentifierExpression
					      Identifier "u32"
				""",
			)
			assertNoDiagnostics(errorUnionOptional)

			val optionalErrorUnion = assertExprTree(
				source = "?E!u32",
				expectedTree = """
					OptionalType
					  QuestionMark "?"
					  ErrorUnionExpression
					    IdentifierExpression
					      Identifier "E"
					    ExclamationMark "!"
					    IdentifierExpression
					      Identifier "u32"
				""",
			)
			assertNoDiagnostics(optionalErrorUnion)

			val nestedErrorUnion = assertExprTree(
				source = "E1!E2!u32",
				expectedTree = """
					ErrorUnionExpression
					  IdentifierExpression
					    Identifier "E1"
					  ExclamationMark "!"
					  ErrorUnionExpression
					    IdentifierExpression
					      Identifier "E2"
					    ExclamationMark "!"
					    IdentifierExpression
					      Identifier "u32"
				""",
			)
			assertNoDiagnostics(nestedErrorUnion)
		}

		@Test
		fun `parses standalone and typed anyframe types`() {
			val bare = assertExprTree(
				source = "anyframe",
				expectedTree = """
					AnyframeType
					  AnyframeKeyword "anyframe"
				""",
			)
			assertNoDiagnostics(bare)

			val typed = assertExprTree(
				source = "?anyframe->?u32",
				expectedTree = """
					OptionalType
					  QuestionMark "?"
					  AnyframeType
					    AnyframeKeyword "anyframe"
					    SkinnyArrow "->"
					    OptionalType
					      QuestionMark "?"
					      IdentifierExpression
					        Identifier "u32"
				""",
			)
			assertNoDiagnostics(typed)
		}

		@Test
		fun `parses type combinators inside var declarations and builtin call arguments`() {
			val stream = assertTree(
				source = "const x: ?E!u32 = @as(?u32, 0);",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Colon ":"
					    OptionalType
					      QuestionMark "?"
					      ErrorUnionExpression
					        IdentifierExpression
					          Identifier "E"
					        ExclamationMark "!"
					        IdentifierExpression
					          Identifier "u32"
					    Assign "="
					    BuiltinCallExpression
					      BuiltinIdentifier "@as"
					      ArgumentList
					        LeftParen "("
					        OptionalType
					          QuestionMark "?"
					          IdentifierExpression
					            Identifier "u32"
					        Comma ","
					        LiteralExpression
					          IntegerLiteral "0"
					        RightParen ")"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `binds error union tighter than prefix unary NOT`() {
			val stream = assertExprTree(
				source = "!E!u32",
				expectedTree = """
					UnaryExpression
					  ExclamationMark "!"
					  ErrorUnionExpression
					    IdentifierExpression
					      Identifier "E"
					    ExclamationMark "!"
					    IdentifierExpression
					      Identifier "u32"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class PointerAndArrayTypes {

		@Test
		fun `parses single and double pointers with all pointer modifiers and bit alignment`() {
			val single = assertExprTree(
				source = "*align(4:0:1) allowzero volatile const addrspace(.generic) u8",
				expectedTree = """
					PointerType
					  Asterisk "*"
					  Alignment
					    AlignKeyword "align"
					    LeftParen "("
					    LiteralExpression
					      IntegerLiteral "4"
					    Colon ":"
					    LiteralExpression
					      IntegerLiteral "0"
					    Colon ":"
					    LiteralExpression
					      IntegerLiteral "1"
					    RightParen ")"
					  AllowzeroKeyword "allowzero"
					  VolatileKeyword "volatile"
					  ConstKeyword "const"
					  AddrSpace
					    AddrspaceKeyword "addrspace"
					    LeftParen "("
					    DotIdentifierExpression
					      Dot "."
					      Identifier "generic"
					    RightParen ")"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(single)

			val doublePtr = assertExprTree(
				source = "**const u8",
				expectedTree = """
					PointerType
					  Repeat "**"
					  ConstKeyword "const"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(doublePtr)

			val triplePtr = assertExprTree(
				source = "***u8",
				expectedTree = """
					PointerType
					  Repeat "**"
					  PointerType
					    Asterisk "*"
					    IdentifierExpression
					      Identifier "u8"
				""",
			)
			assertNoDiagnostics(triplePtr)
		}

		@Test
		fun `parses many-item pointers and sentinel pointers`() {
			val many = assertExprTree(
				source = "[*]u8",
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Asterisk "*"
					  RightBracket "]"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(many)

			val manySentinel = assertExprTree(
				source = "[*:0]const u8",
				expectedTree = """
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
				""",
			)
			assertNoDiagnostics(manySentinel)
		}

		@Test
		fun `parses C pointers including trivia and comments between tokens`() {
			val compact = assertExprTree(
				source = "[*c]const u8",
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Asterisk "*"
					  Identifier "c"
					  RightBracket "]"
					  ConstKeyword "const"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(compact)

			val spaced = assertExprTree(
				source = """
					[ // before star
					  * // before c
					  c ] const u8
				""".trimIndent(),
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Asterisk "*"
					  Identifier "c"
					  RightBracket "]"
					  ConstKeyword "const"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(spaced)
		}

		@Test
		fun `parses slices with optional sentinel and modifiers`() {
			val slice = assertExprTree(
				source = "[:0]align(8) const u8",
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Colon ":"
					  LiteralExpression
					    IntegerLiteral "0"
					  RightBracket "]"
					  Alignment
					    AlignKeyword "align"
					    LeftParen "("
					    LiteralExpression
					      IntegerLiteral "8"
					    RightParen ")"
					  ConstKeyword "const"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(slice)
		}

		@Test
		fun `parses fixed, sentinel, and inferred-length array types`() {
			val fixedSentinel = assertExprTree(
				source = "[4:0]u8",
				expectedTree = """
					ArrayType
					  LeftBracket "["
					  LiteralExpression
					    IntegerLiteral "4"
					  Colon ":"
					  LiteralExpression
					    IntegerLiteral "0"
					  RightBracket "]"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(fixedSentinel)

			val inferred = assertExprTree(
				source = "[_]u8",
				expectedTree = """
					ArrayType
					  LeftBracket "["
					  IdentifierExpression
					    BlankIdentifier "_"
					  RightBracket "]"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertNoDiagnostics(inferred)
		}

		@Test
		fun `composes pointers, slices, optionals, and builtin calls in var declarations`() {
			val stream = assertTree(
				source = "const s: ?[]const u8 = @as([*:0]const u8, ptr);",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "s"
					    Colon ":"
					    OptionalType
					      QuestionMark "?"
					      PointerType
					        LeftBracket "["
					        RightBracket "]"
					        ConstKeyword "const"
					        IdentifierExpression
					          Identifier "u8"
					    Assign "="
					    BuiltinCallExpression
					      BuiltinIdentifier "@as"
					      ArgumentList
					        LeftParen "("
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
					        Comma ","
					        IdentifierExpression
					          Identifier "ptr"
					        RightParen ")"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}
	}

	@Nested
	inner class InitializerExpressions {

		@Test
		fun `parses empty, positional, and named anonymous initializers`() {
			val empty = assertExprTree(
				source = ".{}",
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(empty)

			val positional = assertExprTree(
				source = ".{ .ok, .{ 1, 2 }, }",
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  DotIdentifierExpression
					    Dot "."
					    Identifier "ok"
					  Comma ","
					  InitializerExpression
					    Dot "."
					    LeftBrace "{"
					    LiteralExpression
					      IntegerLiteral "1"
					    Comma ","
					    LiteralExpression
					      IntegerLiteral "2"
					    RightBrace "}"
					  Comma ","
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(positional)

			val named = assertExprTree(
				source = ".{ .x = 1, .y = 2 }",
				expectedTree = """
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
				""",
			)
			assertNoDiagnostics(named)
		}

		@Test
		fun `parses typed struct, array, and postfix-accessed initializers`() {
			val structInit = assertExprTree(
				source = "Point{ .x = 1, .y = 2 }",
				expectedTree = """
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
					  Comma ","
					  FieldInitializer
					    Dot "."
					    Identifier "y"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "2"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(structInit)

			val arrayInit = assertExprTree(
				source = "[_]u8{ 1, 2, 3 }",
				expectedTree = """
					InitializerExpression
					  ArrayType
					    LeftBracket "["
					    IdentifierExpression
					      BlankIdentifier "_"
					    RightBracket "]"
					    IdentifierExpression
					      Identifier "u8"
					  LeftBrace "{"
					  LiteralExpression
					    IntegerLiteral "1"
					  Comma ","
					  LiteralExpression
					    IntegerLiteral "2"
					  Comma ","
					  LiteralExpression
					    IntegerLiteral "3"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(arrayInit)

			val fieldOfAnon = assertExprTree(
				source = ".{ .a = 1 }.a",
				expectedTree = """
					FieldAccessExpression
					  InitializerExpression
					    Dot "."
					    LeftBrace "{"
					    FieldInitializer
					      Dot "."
					      Identifier "a"
					      Assign "="
					      LiteralExpression
					        IntegerLiteral "1"
					    RightBrace "}"
					  Dot "."
					  Identifier "a"
				""",
			)
			assertNoDiagnostics(fieldOfAnon)
		}

		@Test
		fun `parses realistic ZON manifest expression`() {
			val source = """
				.{
				    .name = .my_app,
				    .version = "0.1.0",
				    .paths = .{ "build.zig", "src" },
				}
			""".trimIndent()
			val stream = assertExprTree(
				source = source,
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  FieldInitializer
					    Dot "."
					    Identifier "name"
					    Assign "="
					    DotIdentifierExpression
					      Dot "."
					      Identifier "my_app"
					  Comma ","
					  FieldInitializer
					    Dot "."
					    Identifier "version"
					    Assign "="
					    LiteralExpression
					      StringLiteral "\"0.1.0\""
					  Comma ","
					  FieldInitializer
					    Dot "."
					    Identifier "paths"
					    Assign "="
					    InitializerExpression
					      Dot "."
					      LeftBrace "{"
					      LiteralExpression
					        StringLiteral "\"build.zig\""
					      Comma ","
					      LiteralExpression
					        StringLiteral "\"src\""
					      RightBrace "}"
					  Comma ","
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses tagged union initializers and field accesses inside initializers`() {
			val fieldAccessItems = assertExprTree(
				source = ".{ a.b, c.d }",
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  FieldAccessExpression
					    IdentifierExpression
					      Identifier "a"
					    Dot "."
					    Identifier "b"
					  Comma ","
					  FieldAccessExpression
					    IdentifierExpression
					      Identifier "c"
					    Dot "."
					    Identifier "d"
					  RightBrace "}"
				""",
			)
			assertNoDiagnostics(fieldAccessItems)

			val taggedUnion = assertTree(
				source = "const u: MyUnion = .{ .tag = .{ .x = a.b, .y = 2 } };",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "u"
					    Colon ":"
					    IdentifierExpression
					      Identifier "MyUnion"
					    Assign "="
					    InitializerExpression
					      Dot "."
					      LeftBrace "{"
					      FieldInitializer
					        Dot "."
					        Identifier "tag"
					        Assign "="
					        InitializerExpression
					          Dot "."
					          LeftBrace "{"
					          FieldInitializer
					            Dot "."
					            Identifier "x"
					            Assign "="
					            FieldAccessExpression
					              IdentifierExpression
					                Identifier "a"
					              Dot "."
					              Identifier "b"
					          Comma ","
					          FieldInitializer
					            Dot "."
					            Identifier "y"
					            Assign "="
					            LiteralExpression
					              IntegerLiteral "2"
					          RightBrace "}"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(taggedUnion)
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

		@Test
		fun `recovers cleanly on missing builtin parens, unclosed call, missing comma, and incomplete postfix`() {
			val missingBuiltinParens = assertTree(
				source = "const x = @import;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    BuiltinCallExpression
					      BuiltinIdentifier "@import"
					      ArgumentList
					        LeftParen [synthetic]
					        RightParen [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingBuiltinParens,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
				startOffset = "const x = @import".length,
			)

			val unclosedCall = assertTree(
				source = "const x = foo(a;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    CallExpression
					      IdentifierExpression
					        Identifier "foo"
					      ArgumentList
					        LeftParen "("
					        IdentifierExpression
					          Identifier "a"
					        RightParen [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = unclosedCall,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightParen),
				startOffset = "const x = foo(a".length,
			)

			val missingComma = assertExprTree(
				source = "foo(a b)",
				expectedTree = """
					CallExpression
					  IdentifierExpression
					    Identifier "foo"
					  ArgumentList
					    LeftParen "("
					    IdentifierExpression
					      Identifier "a"
					    Comma [synthetic]
					    IdentifierExpression
					      Identifier "b"
					    RightParen ")"
				""",
			)
			assertSingleDiagnostic(
				stream = missingComma,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Comma),
				startOffset = "foo(a".length,
			)

			val incompleteField = assertTree(
				source = "const x = a.;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    FieldAccessExpression
					      IdentifierExpression
					        Identifier "a"
					      Dot "."
					      Identifier [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = incompleteField,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "const x = a.".length,
			)

			val unclosedSlice = assertTree(
				source = "const x = a[0..;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Assign "="
					    SliceExpression
					      IdentifierExpression
					        Identifier "a"
					      LeftBracket "["
					      LiteralExpression
					        IntegerLiteral "0"
					      Range ".."
					      RightBracket [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = unclosedSlice,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBracket),
				startOffset = "const x = a[0..".length,
			)
		}

		@Test
		fun `emits placeholder when optional, error union, or anyframe payload type is missing`() {
			val missingOptional = assertTree(
				source = "const x: ? = 1;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Colon ":"
					    OptionalType
					      QuestionMark "?"
					      PlaceholderExpression
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingOptional,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "const x: ?".length,
			)

			val missingPayload = assertTree(
				source = "const x: E! = 1;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Colon ":"
					    ErrorUnionExpression
					      IdentifierExpression
					        Identifier "E"
					      ExclamationMark "!"
					      PlaceholderExpression
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingPayload,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "const x: E!".length,
			)

			val missingAnyframe = assertTree(
				source = "const x: anyframe-> = 1;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "x"
					    Colon ":"
					    AnyframeType
					      AnyframeKeyword "anyframe"
					      SkinnyArrow "->"
					      PlaceholderExpression
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "1"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingAnyframe,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = "const x: anyframe->".length,
			)
		}

		@Test
		fun `recovers cleanly on missing align parens`() {
			val missingAlignParens = assertTree(
				source = "const p: *align u8 = x;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "p"
					    Colon ":"
					    PointerType
					      Asterisk "*"
					      Alignment
					        AlignKeyword "align"
					        LeftParen [synthetic]
					        RightParen [synthetic]
					      IdentifierExpression
					        Identifier "u8"
					    Assign "="
					    IdentifierExpression
					      Identifier "x"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingAlignParens,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftParen),
				startOffset = "const p: *align".length,
			)
		}

		@Test
		fun `recovers when bit alignment omits its third field`() {
			val stream = assertExprTree(
				source = "*align(4:0) u8",
				expectedTree = """
					PointerType
					  Asterisk "*"
					  Alignment
					    AlignKeyword "align"
					    LeftParen "("
					    LiteralExpression
					      IntegerLiteral "4"
					    Colon ":"
					    LiteralExpression
					      IntegerLiteral "0"
					    Colon [synthetic]
					    PlaceholderExpression
					    RightParen ")"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Colon),
				startOffset = "*align(4:0".length,
			)
		}

		@Test
		fun `wraps non-c pointer qualifier in UnexpectedTokens`() {
			val wrongChar = assertExprTree(
				source = "[*x]u8",
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Asterisk "*"
					  UnexpectedTokens
					    Identifier "x"
					  RightBracket "]"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertSingleDiagnostic(
				stream = wrongChar,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Identifier),
				startOffset = "[*".length,
				width = 1,
			)

			val multiChar = assertExprTree(
				source = "[*cd]u8",
				expectedTree = """
					PointerType
					  LeftBracket "["
					  Asterisk "*"
					  UnexpectedTokens
					    Identifier "cd"
					  RightBracket "]"
					  IdentifierExpression
					    Identifier "u8"
				""",
			)
			assertSingleDiagnostic(
				stream = multiChar,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Identifier),
				startOffset = "[*".length,
				width = 2,
			)
		}

		@Test
		fun `recovers on unclosed initializer, missing comma, and missing field value`() {
			val unclosed = assertTree(
				source = "const p = Point{ .x = 1;",
				expectedTree = """
					File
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
					          IntegerLiteral "1"
					      RightBrace [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = unclosed,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				startOffset = "const p = Point{ .x = 1".length,
			)

			val missingComma = assertExprTree(
				source = ".{ 1 2 }",
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  LiteralExpression
					    IntegerLiteral "1"
					  Comma [synthetic]
					  LiteralExpression
					    IntegerLiteral "2"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingComma,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Comma),
				startOffset = ".{ 1".length,
			)

			val missingValue = assertExprTree(
				source = ".{ .x = , .y = 2 }",
				expectedTree = """
					InitializerExpression
					  Dot "."
					  LeftBrace "{"
					  FieldInitializer
					    Dot "."
					    Identifier "x"
					    Assign "="
					    PlaceholderExpression
					  Comma ","
					  FieldInitializer
					    Dot "."
					    Identifier "y"
					    Assign "="
					    LiteralExpression
					      IntegerLiteral "2"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingValue,
				code = DiagnosticCode.ParserError.ExpectedExpression,
				startOffset = ".{ .x =".length,
			)
		}

		@Test
		fun `recovers cleanly on mid-edit initializer fields and missing leading dot`() {
			// Mid-edit: user typed '.' to start a new field name for LSP completion.
			val midEditDot = assertTree(
				source = "const p = Point{ .x = 1, .};",
				expectedTree = """
					File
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
					          IntegerLiteral "1"
					      Comma ","
					      DotIdentifierExpression
					        Dot "."
					        Identifier [synthetic]
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = midEditDot,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = "const p = Point{ .x = 1, .".length,
			)

			// Habit from Rust/C: user forgot the leading '.' before a field name.
			val missingLeadingDot = assertExprTree(
				source = "Point{ x = 1 }",
				expectedTree = """
					InitializerExpression
					  IdentifierExpression
					    Identifier "Point"
					  LeftBrace "{"
					  IdentifierExpression
					    Identifier "x"
					  UnexpectedTokens
					    Assign "="
					    IntegerLiteral "1"
					  RightBrace "}"
				""",
			)
			assertSingleDiagnostic(
				stream = missingLeadingDot,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.Assign),
				startOffset = "Point{ x ".length,
				width = "= 1".length,
			)
		}
	}
}