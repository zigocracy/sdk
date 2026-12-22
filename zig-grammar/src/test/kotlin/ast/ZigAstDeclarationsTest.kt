package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.math.BigInteger

class ZigAstDeclarationsTest {

	private fun parseAst(source: String): ZigDocument =
		Parser.parseSyntax(StringTextStream(source)).toZigAst(source)

	@Test
	fun `projects file doc comments and var declarations with modifiers and clauses`() {
		val source = """
			//! Module doc
			/// Value doc
			pub extern "c" threadlocal var counter: u32 align(4) addrspace(.generic) linksection(".data") = 42;
		""".trimIndent()

		val stream = Parser.parseSyntax(StringTextStream(source))
		val doc = stream.toZigAst(source)
		assertSame(stream.diagnostics, doc.diagnostics)
		assertTrue(doc.diagnostics.isEmpty())
		assertEquals([" Module doc"], doc.root.topLevelDocComments)
		assertTrue(doc.root.fields.isEmpty())

		val decl = assertInstanceOf<ZigVarDeclaration>(doc.root.declarations.single())
		assertEquals([" Value doc"], decl.docComments)
		assertTrue(decl.isPub)
		assertTrue(decl.isThreadlocal)
		assertFalse(decl.isConst)
		assertEquals("c", decl.externLibrary?.decodeUtf8OrNull())
		assertEquals(3, decl.modifiers.size)

		val name = decl.name
		assertNotNull(name)
		assertEquals("counter", name.text)
		assertFalse(name.isQuoted)

		assertEquals("u32", assertInstanceOf<ZigExpression.Reference>(decl.type).name.text)

		val alignment = decl.header.alignment
		assertNotNull(alignment)
		assertEquals(BigInteger.valueOf(4), assertInstanceOf<ZigIntLiteral>(alignment.expression).value)
		assertNull(alignment.bitOffset)
		assertNull(alignment.hostSize)

		assertEquals("generic", assertInstanceOf<ZigExpression.DotIdentifier>(decl.header.addrSpace).name?.text)
		assertEquals(".data", assertInstanceOf<ZigStringLiteral>(decl.header.linkSection).value.decodeUtf8OrNull())
		assertEquals(BigInteger.valueOf(42), assertInstanceOf<ZigIntLiteral>(decl.initializer).value)
	}

	@Test
	fun `preserves duplicate modifiers with distinct spans`() {
		val doc = parseAst("pub pub const x = 1;")
		val decl = assertInstanceOf<ZigVarDeclaration>(doc.root.declarations.single())

		assertEquals(2, decl.modifiers.size)
		assertEquals(0, decl.modifiers[0].startOffset)
		assertEquals(3, decl.modifiers[0].width)
		assertEquals(4, decl.modifiers[1].startOffset)
		assertEquals(3, decl.modifiers[1].width)
	}

	@Test
	fun `projects fn declaration with parameters, clauses, error union return, and local var`() {
		val source = """
			/// Adds values
			pub inline fn add(noalias a: i32, comptime _: u8, b: anytype, ...) align(8:0:16) callconv(.c) !i32 {
				const local = a;
			}
		""".trimIndent()

		val doc = parseAst(source)
		assertTrue(doc.diagnostics.isEmpty())

		val fn = assertInstanceOf<ZigFnDeclaration>(doc.root.declarations.single())
		assertEquals([" Adds values"], fn.docComments)
		assertTrue(fn.isPub)
		assertTrue(fn.isInline)
		assertEquals("add", fn.name?.text)

		val ret = assertInstanceOf<ZigExpression.ErrorUnion>(fn.returnType)
		assertNull(ret.errorSet)
		assertEquals("i32", assertInstanceOf<ZigExpression.Reference>(ret.payload).name.text)
		assertEquals("!i32", ret.text(source))

		assertEquals(4, fn.parameters.size)

		val p0 = assertInstanceOf<ZigParameter.Regular>(fn.parameters[0])
		assertTrue(p0.isNoalias)
		assertEquals("a", assertInstanceOf<ZigName>(p0.name).text)
		val p0Type = assertInstanceOf<ZigParameterType.Explicit>(p0.type)
		assertEquals("i32", assertInstanceOf<ZigExpression.Reference>(p0Type.expression).name.text)

		val p1 = assertInstanceOf<ZigParameter.Regular>(fn.parameters[1])
		assertTrue(p1.isComptime)
		assertInstanceOf<ZigBlank>(p1.name)

		val p2 = assertInstanceOf<ZigParameter.Regular>(fn.parameters[2])
		assertInstanceOf<ZigParameterType.Anytype>(p2.type)

		assertInstanceOf<ZigParameter.Variadic>(fn.parameters[3])

		val align = fn.alignment
		assertNotNull(align)
		assertEquals(BigInteger.valueOf(8), assertInstanceOf<ZigIntLiteral>(align.expression).value)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(align.bitOffset).value)
		assertEquals(BigInteger.valueOf(16), assertInstanceOf<ZigIntLiteral>(align.hostSize).value)
		assertEquals("c", assertInstanceOf<ZigExpression.DotIdentifier>(fn.callConv).name?.text)

		val body = fn.body
		assertNotNull(body)
		val localVar = assertInstanceOf<ZigVarDeclaration>(body.statements.single())
		assertEquals("local", localVar.name?.text)
	}

	@Test
	fun `projects file struct fields including blank, positional, comptime, and default value`() {
		val source = """
			/// Named field
			comptime x: u32 align(4) = 1,
			_: u16,
			u8 = 0,
		""".trimIndent()

		val doc = parseAst(source)
		assertTrue(doc.diagnostics.isEmpty())
		assertEquals(3, doc.root.fields.size)

		val f0 = doc.root.fields[0]
		assertEquals([" Named field"], f0.docComments)
		assertTrue(f0.isComptime)
		assertEquals("x", assertInstanceOf<ZigName>(f0.name).text)
		assertNotNull(f0.alignment)
		assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(f0.defaultValue).value)

		assertInstanceOf<ZigBlank>(doc.root.fields[1].name)

		val f2 = doc.root.fields[2]
		assertNull(f2.name)
		assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(f2.type).name.text)
	}

	@Test
	fun `projects test and comptime declarations`() {
		val source = """
			test "basic" {}
			test my_decl {}
			test {}
			comptime {}
		""".trimIndent()

		val doc = parseAst(source)
		assertTrue(doc.diagnostics.isEmpty())
		assertEquals(4, doc.root.declarations.size)

		val t0 = assertInstanceOf<ZigTestDeclaration>(doc.root.declarations[0])
		assertEquals("basic", assertInstanceOf<ZigTestName.StringLiteral>(t0.name).value.decodeUtf8OrNull())

		val t1 = assertInstanceOf<ZigTestDeclaration>(doc.root.declarations[1])
		assertEquals("my_decl", assertInstanceOf<ZigTestName.Identifier>(t1.name).name.text)

		assertNull(assertInstanceOf<ZigTestDeclaration>(doc.root.declarations[2]).name)
		assertInstanceOf<ZigComptimeDeclaration>(doc.root.declarations[3])
	}

	@Test
	fun `turns missing identifier into null name and reports invalid quoted declaration names`() {
		val missingDoc = parseAst("const = 1;")
		assertFalse(missingDoc.diagnostics.isEmpty())
		val missingDecl = assertInstanceOf<ZigVarDeclaration>(missingDoc.root.declarations.single())
		assertNull(missingDecl.name)
		assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(missingDecl.initializer).value)

		val nullDoc = parseAst("""const @"a\x00b" = 1;""")
		assertNull(assertInstanceOf<ZigVarDeclaration>(nullDoc.root.declarations.single()).name)
		assertEquals([DiagnosticCode.ZigAstError.NullByteInIdentifier], nullDoc.diagnostics.map { it.code })
	}
}