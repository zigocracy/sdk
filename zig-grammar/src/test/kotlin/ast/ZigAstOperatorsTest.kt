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
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertInstanceOf
import java.math.BigInteger

class ZigAstOperatorsTest {

	private fun parseExpr(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val state = ParserState(StringTextStream(source))
		val mark = state.startRoot()
		state.parseExpression()
		val stream = state.finishRoot(mark, NodeKind.File)
		return ZigAstBuilder(stream, source).buildRootExpression()
	}

	@TestFactory
	fun `projects every unary operator including try, comptime, and nosuspend`(): List<DynamicTest> = listOf(
		"-x" to ZigUnaryOperator.Negate,
		"-%x" to ZigUnaryOperator.NegateWrap,
		"~x" to ZigUnaryOperator.BitwiseNot,
		"!x" to ZigUnaryOperator.LogicalNot,
		"&x" to ZigUnaryOperator.AddressOf,
		"try x" to ZigUnaryOperator.Try,
		"comptime x" to ZigUnaryOperator.Comptime,
		"nosuspend x" to ZigUnaryOperator.Nosuspend,
	).map { [source, expectedOp] ->
		dynamicTest(source) {
			val [expr, diags] = parseExpr(source)
			assertTrue(diags.isEmpty())
			val unary = assertInstanceOf<ZigExpression.Unary>(expr)
			assertEquals(expectedOp, unary.operator)
			assertEquals("x", assertInstanceOf<ZigExpression.Reference>(unary.operand).name.text)
		}
	}

	@TestFactory
	fun `projects every binary operator`(): List<DynamicTest> = listOf(
		"a + b" to ZigBinaryOperator.Plus,
		"a - b" to ZigBinaryOperator.Minus,
		"a * b" to ZigBinaryOperator.Asterisk,
		"a / b" to ZigBinaryOperator.Slash,
		"a % b" to ZigBinaryOperator.Percent,
		"a +% b" to ZigBinaryOperator.PlusWrap,
		"a -% b" to ZigBinaryOperator.MinusWrap,
		"a *% b" to ZigBinaryOperator.AsteriskWrap,
		"a +| b" to ZigBinaryOperator.PlusSaturate,
		"a -| b" to ZigBinaryOperator.MinusSaturate,
		"a *| b" to ZigBinaryOperator.AsteriskSaturate,
		"a & b" to ZigBinaryOperator.BitwiseAnd,
		"a | b" to ZigBinaryOperator.BitwiseOr,
		"a ^ b" to ZigBinaryOperator.BitwiseXor,
		"a << b" to ZigBinaryOperator.Shl,
		"a >> b" to ZigBinaryOperator.Shr,
		"a <<| b" to ZigBinaryOperator.ShlSaturate,
		"a == b" to ZigBinaryOperator.Equals,
		"a != b" to ZigBinaryOperator.NotEquals,
		"a < b" to ZigBinaryOperator.LessThan,
		"a <= b" to ZigBinaryOperator.LessEqual,
		"a > b" to ZigBinaryOperator.GreaterThan,
		"a >= b" to ZigBinaryOperator.GreaterEqual,
		"a and b" to ZigBinaryOperator.And,
		"a or b" to ZigBinaryOperator.Or,
		"a orelse b" to ZigBinaryOperator.Orelse,
		"a ++ b" to ZigBinaryOperator.Concat,
		"a ** b" to ZigBinaryOperator.Repeat,
		"a || b" to ZigBinaryOperator.ErrorSetMerge,
	).map { [source, expectedOp] ->
		dynamicTest(source) {
			val [expr, diags] = parseExpr(source)
			assertTrue(diags.isEmpty())
			val binary = assertInstanceOf<ZigExpression.Binary>(expr)
			assertEquals(expectedOp, binary.operator)
			assertEquals("a", assertInstanceOf<ZigExpression.Reference>(binary.left).name.text)
			assertEquals("b", assertInstanceOf<ZigExpression.Reference>(binary.right).name.text)
		}
	}

	@Test
	fun `preserves operator precedence and unwraps grouping parentheses`() {
		val [expr, diags] = parseExpr("(a + b) * -c")
		assertTrue(diags.isEmpty())

		val mul = assertInstanceOf<ZigExpression.Binary>(expr)
		assertEquals(ZigBinaryOperator.Asterisk, mul.operator)

		val add = assertInstanceOf<ZigExpression.Binary>(mul.left)
		assertEquals(ZigBinaryOperator.Plus, add.operator)
		assertEquals("a", assertInstanceOf<ZigExpression.Reference>(add.left).name.text)
		assertEquals("b", assertInstanceOf<ZigExpression.Reference>(add.right).name.text)

		val neg = assertInstanceOf<ZigExpression.Unary>(mul.right)
		assertEquals(ZigUnaryOperator.Negate, neg.operator)
		assertEquals("c", assertInstanceOf<ZigExpression.Reference>(neg.operand).name.text)
	}

	@Test
	fun `recovers invalid && as logical And while preserving parser diagnostic`() {
		val [expr, diags] = parseExpr("a && b")
		val binary = assertInstanceOf<ZigExpression.Binary>(expr)
		assertEquals(ZigBinaryOperator.And, binary.operator)
		assertEquals([DiagnosticCode.ParserError.InvalidLogicalAnd], diags.map { it.code })
	}

	@Test
	fun `projects catch expressions with omitted, named, and blank payloads`() {
		val [plain, plainDiags] = parseExpr("a catch 0")
		assertTrue(plainDiags.isEmpty())
		val plainCatch = assertInstanceOf<ZigExpression.Catch>(plain)
		assertNull(plainCatch.payload)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(plainCatch.fallback).value)

		val [named, namedDiags] = parseExpr("a catch |err| err")
		assertTrue(namedDiags.isEmpty())
		val namedCatch = assertInstanceOf<ZigExpression.Catch>(named)
		assertEquals("err", assertInstanceOf<ZigName>(namedCatch.payload).text)

		val [blank, blankDiags] = parseExpr("a catch |_| 1")
		assertTrue(blankDiags.isEmpty())
		val blankCatch = assertInstanceOf<ZigExpression.Catch>(blank)
		assertInstanceOf<ZigBlank>(blankCatch.payload)
	}
}