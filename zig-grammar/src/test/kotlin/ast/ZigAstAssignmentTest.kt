package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.math.BigInteger

class ZigAstAssignmentTest {

	private fun parseBodyStatement(statement: String): Pair<ZigExpression, List<DiagnosticCode>> {
		val source = "fn f() void { $statement }"
		val doc = Parser.parseSyntax(StringTextStream(source)).toZigAst(source)
		val fn = assertInstanceOf<ZigFnDeclaration>(doc.root.declarations.single())
		val body = fn.body
		assertNotNull(body)
		val stmt = assertInstanceOf<ZigStatement.Expression>(body.statements.single())
		return stmt.expression to doc.diagnostics.map { it.code }
	}

	@Test
	fun `projects plain assignment and blank discard`() {
		val [assignExpr, assignDiags] = parseBodyStatement("x = 42;")
		assertTrue(assignDiags.isEmpty())
		val assign = assertInstanceOf<ZigExpression.Assignment>(assignExpr)
		assertEquals("x", assertInstanceOf<ZigExpression.Reference>(assign.target).name.text)
		assertEquals(BigInteger.valueOf(42), assertInstanceOf<ZigIntLiteral>(assign.value).value)

		val [discardExpr, discardDiags] = parseBodyStatement("_ = x;")
		assertTrue(discardDiags.isEmpty())
		val discard = assertInstanceOf<ZigExpression.Assignment>(discardExpr)
		assertInstanceOf<ZigBlank>(discard.target)
		assertEquals("x", assertInstanceOf<ZigExpression.Reference>(discard.value).name.text)
	}

	@TestFactory
	fun `projects every compound assignment operator`(): List<DynamicTest> = listOf(
		"+=" to ZigCompoundAssignmentOperator.Plus,
		"-=" to ZigCompoundAssignmentOperator.Minus,
		"*=" to ZigCompoundAssignmentOperator.Asterisk,
		"/=" to ZigCompoundAssignmentOperator.Slash,
		"%=" to ZigCompoundAssignmentOperator.Percent,
		"+%=" to ZigCompoundAssignmentOperator.PlusWrap,
		"-%=" to ZigCompoundAssignmentOperator.MinusWrap,
		"*%=" to ZigCompoundAssignmentOperator.AsteriskWrap,
		"+|=" to ZigCompoundAssignmentOperator.PlusSaturate,
		"-|=" to ZigCompoundAssignmentOperator.MinusSaturate,
		"*|=" to ZigCompoundAssignmentOperator.AsteriskSaturate,
		"&=" to ZigCompoundAssignmentOperator.BitwiseAnd,
		"|=" to ZigCompoundAssignmentOperator.BitwiseOr,
		"^=" to ZigCompoundAssignmentOperator.BitwiseXor,
		"<<=" to ZigCompoundAssignmentOperator.Shl,
		">>=" to ZigCompoundAssignmentOperator.Shr,
		"<<|=" to ZigCompoundAssignmentOperator.ShlSaturate,
	).map { [opText, expectedOp] ->
		dynamicTest("a $opText b;") {
			val [expr, diags] = parseBodyStatement("a $opText b;")
			assertTrue(diags.isEmpty())
			val compound = assertInstanceOf<ZigExpression.CompoundAssignment>(expr)
			assertEquals(expectedOp, compound.operator)
			assertEquals("a", assertInstanceOf<ZigExpression.Reference>(compound.target).name.text)
			assertEquals("b", assertInstanceOf<ZigExpression.Reference>(compound.value).name.text)
		}
	}

	@Test
	fun `projects expression-only and mixed var-binding destructuring assignments`() {
		val [exprOnly, exprDiags] = parseBodyStatement("a, arr[0], _ = pair;")
		assertTrue(exprDiags.isEmpty())
		val destructure = assertInstanceOf<ZigExpression.DestructuringAssignment>(exprOnly)
		assertEquals(3, destructure.targets.size)
		val [t0, t1, t2] = destructure.targets
		assertEquals("a", assertInstanceOf<ZigExpression.Reference>(assertInstanceOf<ZigDestructuringTarget.Expression>(t0).expression).name.text)
		assertInstanceOf<ZigExpression.Index>(assertInstanceOf<ZigDestructuringTarget.Expression>(t1).expression)
		assertInstanceOf<ZigBlank>(assertInstanceOf<ZigDestructuringTarget.Expression>(t2).expression)
		assertEquals("pair", assertInstanceOf<ZigExpression.Reference>(destructure.value).name.text)

		val [mixed, mixedDiags] = parseBodyStatement("const a: u32, var b align(4), _ = tuple;")
		assertTrue(mixedDiags.isEmpty())
		val mixedDestr = assertInstanceOf<ZigExpression.DestructuringAssignment>(mixed)
		assertEquals(3, mixedDestr.targets.size)
		val [m0, m1, m2] = mixedDestr.targets

		val b0 = assertInstanceOf<ZigDestructuringTarget.VarBinding>(m0)
		assertTrue(b0.header.isConst)
		assertEquals("a", b0.header.name?.text)
		assertEquals("u32", assertInstanceOf<ZigExpression.Reference>(b0.header.type).name.text)

		val b1 = assertInstanceOf<ZigDestructuringTarget.VarBinding>(m1)
		assertFalse(b1.header.isConst)
		assertEquals("b", b1.header.name?.text)
		assertNotNull(b1.header.alignment)

		assertInstanceOf<ZigBlank>(assertInstanceOf<ZigDestructuringTarget.Expression>(m2).expression)
	}

	@Test
	fun `projects comptime destructuring and recovers compound destructuring`() {
		val [comptimeExpr, comptimeDiags] = parseBodyStatement("comptime var a, var b = tuple;")
		assertTrue(comptimeDiags.isEmpty())
		val unary = assertInstanceOf<ZigExpression.Unary>(comptimeExpr)
		assertEquals(ZigUnaryOperator.Comptime, unary.operator)
		val destr = assertInstanceOf<ZigExpression.DestructuringAssignment>(unary.operand)
		assertEquals(2, destr.targets.size)

		val [badExpr, badDiags] = parseBodyStatement("a, b += pair;")
		assertEquals(
			[DiagnosticCode.ParserError.CompoundDestructuringAssignment(TokenKind.PlusAssign)],
			badDiags,
		)
		val recovered = assertInstanceOf<ZigExpression.DestructuringAssignment>(badExpr)
		assertEquals(2, recovered.targets.size)
		assertEquals("pair", assertInstanceOf<ZigExpression.Reference>(recovered.value).name.text)
	}
}