package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.rules.parseExpression
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import java.math.BigInteger

class ZigAstPostfixTest {

	private fun parseExpr(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val state = ParserState(StringTextStream(source))
		val mark = state.startRoot()
		state.parseExpression()
		val stream = state.finishRoot(mark, NodeKind.File)
		return ZigAstBuilder(stream, source).buildRootExpression()
	}

	@Test
	fun `projects dereference and optional unwrap postfix operators`() {
		val [derefExpr, derefDiags] = parseExpr("ptr.*")
		assertTrue(derefDiags.isEmpty())
		val deref = assertInstanceOf<ZigExpression.Postfix>(derefExpr)
		assertEquals(ZigPostfixOperator.Dereference, deref.operator)
		assertEquals("ptr", assertInstanceOf<ZigExpression.Reference>(deref.target).name.text)

		val [unwrapExpr, unwrapDiags] = parseExpr("opt.?")
		assertTrue(unwrapDiags.isEmpty())
		val unwrap = assertInstanceOf<ZigExpression.Postfix>(unwrapExpr)
		assertEquals(ZigPostfixOperator.OptionalUnwrap, unwrap.operator)
		assertEquals("opt", assertInstanceOf<ZigExpression.Reference>(unwrap.target).name.text)
	}

	@Test
	fun `projects field access with plain, quoted, and missing field names`() {
		val [plain, plainDiags] = parseExpr("point.x")
		assertTrue(plainDiags.isEmpty())
		val plainAccess = assertInstanceOf<ZigExpression.FieldAccess>(plain)
		assertEquals("point", assertInstanceOf<ZigExpression.Reference>(plainAccess.target).name.text)
		val plainField = assertInstanceOf<ZigName>(plainAccess.field)
		assertEquals("x", plainField.text)
		assertEquals(false, plainField.isQuoted)

		val [quoted, quotedDiags] = parseExpr("""tuple.@"0"""")
		assertTrue(quotedDiags.isEmpty())
		val quotedAccess = assertInstanceOf<ZigExpression.FieldAccess>(quoted)
		val quotedField = assertInstanceOf<ZigName>(quotedAccess.field)
		assertEquals("0", quotedField.text)
		assertEquals(true, quotedField.isQuoted)

		val [missing, missingDiags] = parseExpr("point.")
		assertTrue(missingDiags.isNotEmpty())
		val missingAccess = assertInstanceOf<ZigExpression.FieldAccess>(missing)
		assertNull(missingAccess.field)
	}

	@Test
	fun `projects indexing and all slice forms`() {
		val [indexExpr, indexDiags] = parseExpr("items[0]")
		assertTrue(indexDiags.isEmpty())
		val index = assertInstanceOf<ZigExpression.Index>(indexExpr)
		assertEquals("items", assertInstanceOf<ZigExpression.Reference>(index.target).name.text)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(index.index).value)

		val [bounded, boundedDiags] = parseExpr("buf[1..4]")
		assertTrue(boundedDiags.isEmpty())
		val boundedSlice = assertInstanceOf<ZigExpression.Slice>(bounded)
		assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(boundedSlice.start).value)
		assertEquals(BigInteger.valueOf(4), assertInstanceOf<ZigIntLiteral>(boundedSlice.end).value)
		assertNull(boundedSlice.sentinel)

		val [openEnded, openDiags] = parseExpr("buf[1..]")
		assertTrue(openDiags.isEmpty())
		val openSlice = assertInstanceOf<ZigExpression.Slice>(openEnded)
		assertNull(openSlice.end)
		assertNull(openSlice.sentinel)

		val [sentinelBounded, sbDiags] = parseExpr("buf[0..n :0]")
		assertTrue(sbDiags.isEmpty())
		val sbSlice = assertInstanceOf<ZigExpression.Slice>(sentinelBounded)
		assertEquals("n", assertInstanceOf<ZigExpression.Reference>(sbSlice.end).name.text)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(sbSlice.sentinel).value)

		val [sentinelOpen, soDiags] = parseExpr("buf[0.. :0]")
		assertTrue(soDiags.isEmpty())
		val soSlice = assertInstanceOf<ZigExpression.Slice>(sentinelOpen)
		assertNull(soSlice.end)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(soSlice.sentinel).value)
	}

	@Test
	fun `projects regular and builtin calls`() {
		val [callExpr, callDiags] = parseExpr("add(a, 2)")
		assertTrue(callDiags.isEmpty())
		val call = assertInstanceOf<ZigExpression.Call>(callExpr)
		assertEquals("add", assertInstanceOf<ZigExpression.Reference>(call.callee).name.text)
		assertEquals(2, call.arguments.size)
		assertEquals("a", assertInstanceOf<ZigExpression.Reference>(call.arguments[0]).name.text)
		assertEquals(BigInteger.TWO, assertInstanceOf<ZigIntLiteral>(call.arguments[1]).value)

		val [builtinExpr, builtinDiags] = parseExpr("""@import("std")""")
		assertTrue(builtinDiags.isEmpty())
		val builtin = assertInstanceOf<ZigExpression.BuiltinCall>(builtinExpr)
		assertEquals("import", builtin.name)
		assertEquals(1, builtin.arguments.size)
		assertEquals("std", assertInstanceOf<ZigStringLiteral>(builtin.arguments[0]).value.decodeUtf8OrNull())
	}

	@Test
	fun `projects chained postfix operations left-to-right`() {
		val [expr, diags] = parseExpr("a.b[0].*(x).?")
		assertTrue(diags.isEmpty())

		val unwrap = assertInstanceOf<ZigExpression.Postfix>(expr)
		assertEquals(ZigPostfixOperator.OptionalUnwrap, unwrap.operator)
		val call = assertInstanceOf<ZigExpression.Call>(unwrap.target)
		val deref = assertInstanceOf<ZigExpression.Postfix>(call.callee)
		assertEquals(ZigPostfixOperator.Dereference, deref.operator)
		val index = assertInstanceOf<ZigExpression.Index>(deref.target)
		val field = assertInstanceOf<ZigExpression.FieldAccess>(index.target)
		assertEquals("b", assertInstanceOf<ZigName>(field.field).text)
		assertEquals("a", assertInstanceOf<ZigExpression.Reference>(field.target).name.text)
	}
}