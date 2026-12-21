package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.assertNoDiagnostics
import com.zigocracy.sdk.zig.parser.assertSingleDiagnostic
import com.zigocracy.sdk.zig.parser.assertTree
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ContainerParserTest {

	@Nested
	inner class ErrorSetTypes {

		@Test
		fun `parses empty error set type`() {
			val stream = assertTree(
				source = "const Empty = error{};",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Empty"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses error set with doc comments and trailing comma`() {
			val source = """
				const IoError = error{
				    /// The system ran out of memory.
				    OutOfMemory,
				    /// The target file does not exist.
				    FileNotFound,
				};
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "IoError"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      ErrorSetMember
					        DocComment "/// The system ran out of memory."
					        Identifier "OutOfMemory"
					      Comma ","
					      ErrorSetMember
					        DocComment "/// The target file does not exist."
					        Identifier "FileNotFound"
					      Comma ","
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses error set in return type error union and error set merge`() {
			val source = """
				const Combined = error{AccessDenied} || error{FileNotFound};
				fn open() error{AccessDenied}!void {}
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Combined"
					    Assign "="
					    BinaryExpression
					      ErrorSetType
					        ErrorKeyword "error"
					        LeftBrace "{"
					        ErrorSetMember
					          Identifier "AccessDenied"
					        RightBrace "}"
					      ErrorSetMerge "||"
					      ErrorSetType
					        ErrorKeyword "error"
					        LeftBrace "{"
					        ErrorSetMember
					          Identifier "FileNotFound"
					        RightBrace "}"
					    Semicolon ";"
					  FnDeclaration
					    FnKeyword "fn"
					    Identifier "open"
					    ParameterList
					      LeftParen "("
					      RightParen ")"
					    ErrorUnionExpression
					      ErrorSetType
					        ErrorKeyword "error"
					        LeftBrace "{"
					        ErrorSetMember
					          Identifier "AccessDenied"
					        RightBrace "}"
					      ExclamationMark "!"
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
		fun `recovers when comma is missing between error set members`() {
			val source = "const E = error{ First Second };"
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "E"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      ErrorSetMember
					        Identifier "First"
					      Comma [synthetic]
					      ErrorSetMember
					        Identifier "Second"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stream,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Comma),
				startOffset = "const E = error{ First".length,
			)
		}

		@Test
		fun `recovers mid-edit from trailing doc comment and stray token inside error set`() {
			val docOnlySource = """
				const E = error{
				    /// Pending error name
				};
			""".trimIndent()
			val docOnly = assertTree(
				source = docOnlySource,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "E"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      ErrorSetMember
					        DocComment "/// Pending error name"
					        Identifier [synthetic]
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = docOnly,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.Identifier),
				startOffset = docOnlySource.indexOf("name") + "name".length,
			)

			val straySource = "const E = error{ A, 123, B };"
			val stray = assertTree(
				source = straySource,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "E"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      ErrorSetMember
					        Identifier "A"
					      Comma ","
					      UnexpectedTokens
					        IntegerLiteral "123"
					        Comma ","
					      ErrorSetMember
					        Identifier "B"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stray,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.IntegerLiteral),
				startOffset = straySource.indexOf("123"),
				width = "123,".length,
			)
		}

		@Test
		fun `closes an unclosed error set before a following declaration`() {
			val source = """
				const E = error{ A, B
				const x = 1;
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "E"
					    Assign "="
					    ErrorSetType
					      ErrorKeyword "error"
					      LeftBrace "{"
					      ErrorSetMember
					        Identifier "A"
					      Comma ","
					      ErrorSetMember
					        Identifier "B"
					      RightBrace [synthetic]
					    Semicolon [synthetic]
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
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.RightBrace),
				startOffset = "const E = error{ A, B".length,
			)
		}
	}

	@Nested
	inner class OpaqueTypes {

		@Test
		fun `parses empty opaque type and pointer to opaque`() {
			val source = """
				const Handle = opaque {};
				const Ptr = *opaque {};
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Handle"
					    Assign "="
					    OpaqueType
					      OpaqueKeyword "opaque"
					      LeftBrace "{"
					      RightBrace "}"
					    Semicolon ";"
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Ptr"
					    Assign "="
					    PointerType
					      Asterisk "*"
					      OpaqueType
					        OpaqueKeyword "opaque"
					        LeftBrace "{"
					        RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `parses opaque type with container doc comments and member declarations`() {
			val source = """
				const File = opaque {
				    //! Opaque OS file handle.
				    pub const invalid = 0;
				    pub fn close(self: *File) void {}
				};
			""".trimIndent()
			val stream = assertTree(
				source = source,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "File"
					    Assign "="
					    OpaqueType
					      OpaqueKeyword "opaque"
					      LeftBrace "{"
					      TopLevelDocComment "//! Opaque OS file handle."
					      VarDeclaration
					        PubKeyword "pub"
					        ConstKeyword "const"
					        Identifier "invalid"
					        Assign "="
					        LiteralExpression
					          IntegerLiteral "0"
					        Semicolon ";"
					      FnDeclaration
					        PubKeyword "pub"
					        FnKeyword "fn"
					        Identifier "close"
					        ParameterList
					          LeftParen "("
					          Parameter
					            Identifier "self"
					            Colon ":"
					            PointerType
					              Asterisk "*"
					              IdentifierExpression
					                Identifier "File"
					          RightParen ")"
					        IdentifierExpression
					          Identifier "void"
					        Block
					          LeftBrace "{"
					          RightBrace "}"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertNoDiagnostics(stream)
		}

		@Test
		fun `recovers when opaque omits braces or contains stray tokens`() {
			val missingBraces = assertTree(
				source = "const Handle = opaque;",
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Handle"
					    Assign "="
					    OpaqueType
					      OpaqueKeyword "opaque"
					      LeftBrace [synthetic]
					      RightBrace [synthetic]
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = missingBraces,
				code = DiagnosticCode.ParserError.ExpectedToken(TokenKind.LeftBrace),
				startOffset = "const Handle = opaque".length,
			)

			val straySource = """
				const Handle = opaque {
				    123;
				    pub fn close() void {}
				};
			""".trimIndent()
			val stray = assertTree(
				source = straySource,
				expectedTree = """
					File
					  VarDeclaration
					    ConstKeyword "const"
					    Identifier "Handle"
					    Assign "="
					    OpaqueType
					      OpaqueKeyword "opaque"
					      LeftBrace "{"
					      UnexpectedTokens
					        IntegerLiteral "123"
					        Semicolon ";"
					      FnDeclaration
					        PubKeyword "pub"
					        FnKeyword "fn"
					        Identifier "close"
					        ParameterList
					          LeftParen "("
					          RightParen ")"
					        IdentifierExpression
					          Identifier "void"
					        Block
					          LeftBrace "{"
					          RightBrace "}"
					      RightBrace "}"
					    Semicolon ";"
				""",
			)
			assertSingleDiagnostic(
				stream = stray,
				code = DiagnosticCode.ParserError.UnexpectedToken(TokenKind.IntegerLiteral),
				startOffset = straySource.indexOf("123"),
				width = "123;".length,
			)
		}
	}
}