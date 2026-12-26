package com.zigocracy.sdk.zig.ast

import org.junit.jupiter.api.Assertions.assertEquals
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
}