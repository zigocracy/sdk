package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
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

class ZigAstInitializerTest {

	private fun parseExpr(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val state = ParserState(StringTextStream(source))
		val mark = state.startRoot()
		state.parseExpression()
		val stream = state.finishRoot(mark, NodeKind.File)
		return ZigAstBuilder(stream, source).buildRootExpression()
	}

	@Test
	fun `projects explicit error union expressions`() {
		val [expr, diags] = parseExpr("MyError!usize")
		assertTrue(diags.isEmpty())
		val union = assertInstanceOf<ZigExpression.ErrorUnion>(expr)
		assertEquals("MyError", assertInstanceOf<ZigExpression.Reference>(union.errorSet).name.text)
		assertEquals("usize", assertInstanceOf<ZigExpression.Reference>(union.payload).name.text)
	}

	@Test
	fun `projects empty typed and anonymous initializers`() {
		val [anon, anonDiags] = parseExpr(".{}")
		assertTrue(anonDiags.isEmpty())
		val anonInit = assertInstanceOf<ZigExpression.Initializer>(anon)
		assertNull(anonInit.type)
		assertTrue(anonInit.entries.isEmpty())

		val [typed, typedDiags] = parseExpr("Empty{}")
		assertTrue(typedDiags.isEmpty())
		val typedInit = assertInstanceOf<ZigExpression.Initializer>(typed)
		assertEquals("Empty", assertInstanceOf<ZigExpression.Reference>(typedInit.type).name.text)
		assertTrue(typedInit.entries.isEmpty())
	}

	@Test
	fun `projects named field initializers`() {
		val [expr, diags] = parseExpr("Point{ .x = 1, .y = 2 }")
		assertTrue(diags.isEmpty())

		val init = assertInstanceOf<ZigExpression.Initializer>(expr)
		assertEquals("Point", assertInstanceOf<ZigExpression.Reference>(init.type).name.text)
		assertEquals(2, init.entries.size)

		val [first, second] = init.entries
		val f0 = assertInstanceOf<ZigInitializerEntry.Field>(first)
		assertEquals("x", assertInstanceOf<ZigName>(f0.name).text)
		assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(f0.value).value)

		val f1 = assertInstanceOf<ZigInitializerEntry.Field>(second)
		assertEquals("y", assertInstanceOf<ZigName>(f1.name).text)
		assertEquals(BigInteger.TWO, assertInstanceOf<ZigIntLiteral>(f1.value).value)
	}

	@Test
	fun `projects positional initializers`() {
		val [expr, diags] = parseExpr(".{ 1, 2, 3 }")
		assertTrue(diags.isEmpty())

		val init = assertInstanceOf<ZigExpression.Initializer>(expr)
		assertNull(init.type)
		assertEquals(
			[BigInteger.ONE, BigInteger.TWO, BigInteger.valueOf(3)],
			init.entries.map { assertInstanceOf<ZigIntLiteral>(assertInstanceOf<ZigInitializerEntry.Positional>(it).value).value },
		)
	}

	@Test
	fun `reports mixed initializer entries once while keeping all entries`() {
		val [expr, diags] = parseExpr("Point{ .x = 1, 2, 3 }")
		val init = assertInstanceOf<ZigExpression.Initializer>(expr)
		assertEquals(3, init.entries.size)
		assertInstanceOf<ZigInitializerEntry.Field>(init.entries[0])
		assertInstanceOf<ZigInitializerEntry.Positional>(init.entries[1])
		assertInstanceOf<ZigInitializerEntry.Positional>(init.entries[2])

		assertEquals([DiagnosticCode.ZigAstError.MixedInitializerEntries], diags.map { it.code })
		assertEquals("2", "Point{ .x = 1, 2, 3 }".substring(diags.single().startOffset, diags.single().endOffset))
	}
}