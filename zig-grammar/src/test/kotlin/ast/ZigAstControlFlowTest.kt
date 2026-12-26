package com.zigocracy.sdk.zig.ast

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class ZigAstControlFlowTest {

	@Nested
	inner class Statements {

		@Test
		fun `projects defer with expression, assignment, and block bodies`() {
			val [exprStmt, exprDiags] = parseStatement("defer cleanup();")
			assertTrue(exprDiags.isEmpty())
			val exprDefer = assertInstanceOf<ZigStatement.Defer>(exprStmt)
			assertInstanceOf<ZigExpression.Call>(exprDefer.body)

			val [assignStmt, assignDiags] = parseStatement("defer count = 0;")
			assertTrue(assignDiags.isEmpty())
			val assignDefer = assertInstanceOf<ZigStatement.Defer>(assignStmt)
			assertInstanceOf<ZigExpression.Assignment>(assignDefer.body)

			val [blockStmt, blockDiags] = parseStatement("defer { a(); b(); }")
			assertTrue(blockDiags.isEmpty())
			val blockDefer = assertInstanceOf<ZigStatement.Defer>(blockStmt)
			assertEquals(2, assertInstanceOf<ZigBlock>(blockDefer.body).statements.size)
		}

		@Test
		fun `projects errdefer with and without payload capture`() {
			val [plainStmt, plainDiags] = parseStatement("errdefer free();")
			assertTrue(plainDiags.isEmpty())
			val plainErrdefer = assertInstanceOf<ZigStatement.Errdefer>(plainStmt)
			assertNull(plainErrdefer.payload)
			assertInstanceOf<ZigExpression.Call>(plainErrdefer.body)

			val [namedStmt, namedDiags] = parseStatement("errdefer |err| log(err);")
			assertTrue(namedDiags.isEmpty())
			val namedErrdefer = assertInstanceOf<ZigStatement.Errdefer>(namedStmt)
			assertEquals("err", assertInstanceOf<ZigName>(namedErrdefer.payload).text)
			assertInstanceOf<ZigExpression.Call>(namedErrdefer.body)

			val [blankStmt, blankDiags] = parseStatement("errdefer |_| { cleanup(); }")
			assertTrue(blankDiags.isEmpty())
			val blankErrdefer = assertInstanceOf<ZigStatement.Errdefer>(blankStmt)
			assertInstanceOf<ZigBlank>(blankErrdefer.payload)
			assertInstanceOf<ZigBlock>(blankErrdefer.body)
		}

		@Test
		fun `projects suspend with expression and block bodies`() {
			val [exprStmt, exprDiags] = parseStatement("suspend yield();")
			assertTrue(exprDiags.isEmpty())
			val exprSuspend = assertInstanceOf<ZigStatement.Suspend>(exprStmt)
			assertInstanceOf<ZigExpression.Call>(exprSuspend.body)

			val [blockStmt, blockDiags] = parseStatement("suspend { frame = @frame(); }")
			assertTrue(blockDiags.isEmpty())
			val blockSuspend = assertInstanceOf<ZigStatement.Suspend>(blockStmt)
			assertEquals(1, assertInstanceOf<ZigBlock>(blockSuspend.body).statements.size)
		}
	}

	@Nested
	inner class Ifs {

		@Test
		fun `projects ternary if expression and statement forms`() {
			val [expr, exprDiags] = parseExpr("if (cond) a else b")
			assertTrue(exprDiags.isEmpty())
			val ifExpr = assertInstanceOf<ZigControlFlow.If>(expr)
			assertEquals("cond", assertInstanceOf<ZigExpression.Reference>(ifExpr.condition).name.text)
			assertNull(ifExpr.payload)
			assertEquals("a", assertInstanceOf<ZigExpression.Reference>(ifExpr.thenBranch).name.text)
			assertNull(ifExpr.elsePayload)
			assertEquals("b", assertInstanceOf<ZigExpression.Reference>(ifExpr.elseBranch).name.text)

			val [stmtExpr, stmtDiags] = parseBodyStatement("if (cond) foo();")
			assertTrue(stmtDiags.isEmpty())
			val ifStmt = assertInstanceOf<ZigControlFlow.If>(stmtExpr)
			assertInstanceOf<ZigExpression.Call>(ifStmt.thenBranch)
			assertNull(ifStmt.elseBranch)

			val [suspendExpr, suspendDiags] = parseBodyStatement("if (cond) foo() else suspend { yield(); }")
			assertTrue(suspendDiags.isEmpty())
			val ifSuspend = assertInstanceOf<ZigControlFlow.If>(suspendExpr)
			assertInstanceOf<ZigStatement.Suspend>(ifSuspend.elseBranch)
		}

		@Test
		fun `projects pointer payload, error else payload, and incomplete else recovery`() {
			val source = "if (res) |*v| v.* += 1 else |err| log(err);"
			val [stmtExpr, diags] = parseBodyStatement(source)
			assertTrue(diags.isEmpty())

			val ifStmt = assertInstanceOf<ZigControlFlow.If>(stmtExpr)
			val payload = assertInstanceOf<ZigCapture>(ifStmt.payload)
			assertTrue(payload.isPointer)
			assertEquals("v", assertInstanceOf<ZigName>(payload.identifier).text)
			assertEquals("*v", payload.text("fn f() void { $source }"))
			assertInstanceOf<ZigExpression.CompoundAssignment>(ifStmt.thenBranch)
			assertEquals("err", assertInstanceOf<ZigName>(ifStmt.elsePayload).text)
			assertInstanceOf<ZigExpression.Call>(ifStmt.elseBranch)

			val [brokenExpr, brokenDiags] = parseExpr("if (res) |v| a else |err|")
			assertFalse(brokenDiags.isEmpty())
			val brokenIf = assertInstanceOf<ZigControlFlow.If>(brokenExpr)
			assertFalse(assertInstanceOf<ZigCapture>(brokenIf.payload).isPointer)
			assertEquals("err", assertInstanceOf<ZigName>(brokenIf.elsePayload).text)
			assertInstanceOf<ZigExpression.Error>(brokenIf.elseBranch)
		}
	}

	@Nested
	inner class Whiles {

		@Test
		fun `projects simple while loop and labeled inline while with continue and else clauses`() {
			val [simpleExpr, simpleDiags] = parseBodyStatement("while (running) tick();")
			assertTrue(simpleDiags.isEmpty())
			val simple = assertInstanceOf<ZigControlFlow.While>(simpleExpr)
			assertNull(simple.label)
			assertFalse(simple.isInline)
			assertEquals("running", assertInstanceOf<ZigExpression.Reference>(simple.condition).name.text)
			assertNull(simple.payload)
			assertNull(simple.continueExpression)
			assertInstanceOf<ZigExpression.Call>(simple.body)
			assertNull(simple.elsePayload)
			assertNull(simple.elseBranch)

			val fullSource = "outer: inline while (iter.next()) |*item| : (i += 1) { use(item); } else |err| log(err);"
			val [fullExpr, fullDiags] = parseBodyStatement(fullSource)
			assertTrue(fullDiags.isEmpty())
			val full = assertInstanceOf<ZigControlFlow.While>(fullExpr)
			assertEquals("outer", full.label?.text)
			assertTrue(full.isInline)
			assertInstanceOf<ZigExpression.Call>(full.condition)

			val payload = assertInstanceOf<ZigCapture>(full.payload)
			assertTrue(payload.isPointer)
			assertEquals("item", assertInstanceOf<ZigName>(payload.identifier).text)

			assertInstanceOf<ZigExpression.CompoundAssignment>(full.continueExpression)
			assertEquals(1, assertInstanceOf<ZigBlock>(full.body).statements.size)
			assertEquals("err", assertInstanceOf<ZigName>(full.elsePayload).text)
			assertInstanceOf<ZigExpression.Call>(full.elseBranch)
		}
	}

	@Nested
	inner class Fors {

		@Test
		fun `projects multi-input for loop with ranges, pointer captures, label, inline, and else`() {
			val source = "outer: inline for (items, 0..10, 0..) |*item, i, _| { use(item, i); } else fallback();"
			val [stmtExpr, diags] = parseBodyStatement(source)
			assertTrue(diags.isEmpty())

			val forLoop = assertInstanceOf<ZigControlFlow.For>(stmtExpr)
			assertEquals("outer", forLoop.label?.text)
			assertTrue(forLoop.isInline)
			assertEquals(3, forLoop.inputs.size)
			assertEquals(3, forLoop.captures.size)

			val [in0, in1, in2] = forLoop.inputs
			assertEquals(
				"items",
				assertInstanceOf<ZigExpression.Reference>(assertInstanceOf<ZigForInput.Expression>(in0).expression).name.text,
			)
			val boundedRange = assertInstanceOf<ZigForInput.Range>(in1)
			assertInstanceOf<ZigIntLiteral>(boundedRange.start)
			assertInstanceOf<ZigIntLiteral>(boundedRange.end)

			val unboundedRange = assertInstanceOf<ZigForInput.Range>(in2)
			assertInstanceOf<ZigIntLiteral>(unboundedRange.start)
			assertNull(unboundedRange.end)

			val [c0, c1, c2] = forLoop.captures
			assertTrue(c0.isPointer)
			assertEquals("item", assertInstanceOf<ZigName>(c0.identifier).text)
			assertFalse(c1.isPointer)
			assertEquals("i", assertInstanceOf<ZigName>(c1.identifier).text)
			assertFalse(c2.isPointer)
			assertInstanceOf<ZigBlank>(c2.identifier)

			assertEquals(1, assertInstanceOf<ZigBlock>(forLoop.body).statements.size)
			assertInstanceOf<ZigExpression.Call>(forLoop.elseBranch)
		}
	}

	@Nested
	inner class Switches {

		@Test
		fun `projects labeled switch with multi-item, range, non-exhaustive, and inline prongs`() {
			val source = """
				sw: switch (value) {
					.a, 1...5 => |*payload, tag| handle(payload, tag),
					_ => fallback(),
					inline else => |v| comptimeHandle(v),
				}
			""".trimIndent()

			val [expr, diags] = parseExpr(source)
			assertTrue(diags.isEmpty())

			val sw = assertInstanceOf<ZigControlFlow.Switch>(expr)
			assertEquals("sw", sw.label?.text)
			assertEquals("value", assertInstanceOf<ZigExpression.Reference>(sw.target).name.text)
			assertEquals(3, sw.prongs.size)

			val [p0, p1, p2] = sw.prongs
			assertFalse(p0.isInline)
			val p0Items = assertInstanceOf<ZigSwitchCases.Items>(p0.cases).items
			assertEquals(2, p0Items.size)
			assertEquals(
				"a",
				assertInstanceOf<ZigExpression.DotIdentifier>(assertInstanceOf<ZigSwitchItem.Value>(p0Items[0]).expression).name?.text,
			)
			val range = assertInstanceOf<ZigSwitchItem.Range>(p0Items[1])
			assertInstanceOf<ZigIntLiteral>(range.start)
			assertInstanceOf<ZigIntLiteral>(range.end)
			assertEquals(2, p0.captures.size)
			assertTrue(p0.captures[0].isPointer)
			assertEquals("payload", assertInstanceOf<ZigName>(p0.captures[0].identifier).text)
			assertFalse(p0.captures[1].isPointer)
			assertEquals("tag", assertInstanceOf<ZigName>(p0.captures[1].identifier).text)
			assertInstanceOf<ZigExpression.Call>(p0.body)

			assertFalse(p1.isInline)
			val p1Item = assertInstanceOf<ZigSwitchCases.Items>(p1.cases).items.single()
			assertEquals("_", assertInstanceOf<ZigSwitchItem.NonExhaustive>(p1Item).text(source))
			assertTrue(p1.captures.isEmpty())

			assertTrue(p2.isInline)
			val elseCase = assertInstanceOf<ZigSwitchCases.Else>(p2.cases)
			assertEquals("else", elseCase.text(source))
			assertEquals("v", assertInstanceOf<ZigName>(p2.captures.single().identifier).text)
		}

		@Test
		fun `projects empty switch expression`() {
			val [expr, diags] = parseExpr("switch (never) {}")
			assertTrue(diags.isEmpty())
			val sw = assertInstanceOf<ZigControlFlow.Switch>(expr)
			assertNull(sw.label)
			assertTrue(sw.prongs.isEmpty())
		}
	}

	@Nested
	inner class Jumps {

		@Test
		fun `projects return, break, continue, and resume expressions`() {
			val [retVoid, retVoidDiags] = parseExpr("return")
			assertTrue(retVoidDiags.isEmpty())
			assertNull(assertInstanceOf<ZigControlFlow.Return>(retVoid).value)

			val [retVal, retValDiags] = parseExpr("return 42")
			assertTrue(retValDiags.isEmpty())
			assertInstanceOf<ZigIntLiteral>(assertInstanceOf<ZigControlFlow.Return>(retVal).value)

			val [brkPlain, brkPlainDiags] = parseExpr("break")
			assertTrue(brkPlainDiags.isEmpty())
			val brk0 = assertInstanceOf<ZigControlFlow.Break>(brkPlain)
			assertNull(brk0.label)
			assertNull(brk0.value)

			val [brkLabeled, brkLabeledDiags] = parseExpr("break :blk result")
			assertTrue(brkLabeledDiags.isEmpty())
			val brk1 = assertInstanceOf<ZigControlFlow.Break>(brkLabeled)
			assertEquals("blk", brk1.label?.text)
			assertEquals("result", assertInstanceOf<ZigExpression.Reference>(brk1.value).name.text)

			val [contPlain, contPlainDiags] = parseExpr("continue")
			assertTrue(contPlainDiags.isEmpty())
			val cont0 = assertInstanceOf<ZigControlFlow.Continue>(contPlain)
			assertNull(cont0.label)
			assertNull(cont0.value)

			val [contLabeled, contLabeledDiags] = parseExpr("continue :sw next_state")
			assertTrue(contLabeledDiags.isEmpty())
			val cont1 = assertInstanceOf<ZigControlFlow.Continue>(contLabeled)
			assertEquals("sw", cont1.label?.text)
			assertEquals("next_state", assertInstanceOf<ZigExpression.Reference>(cont1.value).name.text)

			val [resExpr, resDiags] = parseExpr("resume frame")
			assertTrue(resDiags.isEmpty())
			val res = assertInstanceOf<ZigControlFlow.Resume>(resExpr)
			assertEquals("frame", assertInstanceOf<ZigExpression.Reference>(res.expression).name.text)
		}
	}
}