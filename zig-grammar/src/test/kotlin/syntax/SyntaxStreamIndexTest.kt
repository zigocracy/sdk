package com.zigocracy.sdk.zig.syntax

import com.zigocracy.sdk.zig.cst.CstElement
import com.zigocracy.sdk.zig.cst.CstNode
import com.zigocracy.sdk.zig.cst.CstToken
import com.zigocracy.sdk.zig.cst.toCst
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNotNull

class SyntaxStreamIndexTest {

	private fun index(source: String): SyntaxStreamIndex =
		Parser.parseSyntax(StringTextStream(source)).index()

	@Test
	fun `walks significant children with SyntaxChildCursor and links parents back to root`() {
		val source = "  const x: i32 = 1 + 2; // trailing\n  "
		val index = index(source)

		assertNull(index.parentOf(index.root))
		val rootCursor = index.significantChildrenOf(index.root)
		val varRef = rootCursor.takeNode(NodeKind.VarDeclaration)
		assertNotNull(varRef)
		assertFalse(rootCursor.hasNext)
		assertEquals(index.root, index.parentOf(varRef))
		assertEquals("const x: i32 = 1 + 2;", index.text(varRef, source))

		val cursor = index.significantChildrenOf(varRef)
		assertNull(cursor.takeNode())
		assertTrue(cursor.eat(TokenKind.ConstKeyword))

		val nameRef = cursor.takeToken(TokenKind.Identifier)
		assertNotNull(nameRef)
		assertEquals("x", index.text(nameRef, source))
		assertEquals(varRef, index.parentOf(nameRef))

		assertTrue(cursor.eat(TokenKind.Colon))
		val typeRef = cursor.takeNode()
		assertNotNull(typeRef)
		assertEquals("i32", index.text(typeRef, source))

		assertTrue(cursor.eat(TokenKind.Assign))
		val initRef = cursor.takeNode(NodeKind.BinaryExpression)
		assertNotNull(initRef)
		assertEquals("1 + 2", index.text(initRef, source))
		assertEquals(varRef, index.parentOf(initRef))

		assertTrue(cursor.eat(TokenKind.Semicolon))
		assertNull(cursor.next())
	}

	@Test
	fun `supports both lossless childrenOf and filtered significantChildrenOf on the same index`() {
		val source = "  @@@ const x = 1; // comment"
		val index = index(source)

		val allKinds = mutableListOf<SyntaxKind>()
		val allCursor = index.childrenOf(index.root)
		while (allCursor.hasNext) {
			allKinds.add(index.kind(allCursor.next()!!))
		}
		assertTrue(TokenKind.Whitespace in allKinds)
		assertTrue(NodeKind.UnexpectedTokens in allKinds)
		assertTrue(TokenKind.Comment in allKinds)

		val sigKinds = mutableListOf<SyntaxKind>()
		val sigCursor = index.significantChildrenOf(index.root)
		while (sigCursor.hasNext) {
			sigKinds.add(index.kind(sigCursor.next()!!))
		}
		assertEquals([NodeKind.VarDeclaration], sigKinds)
	}

	@Test
	fun `keeps synthetic tokens visible in significantChildrenOf`() {
		val source = "const = 1"
		val index = index(source)
		val varRef = index.significantChildrenOf(index.root).takeNode(NodeKind.VarDeclaration)
		assertNotNull(varRef)

		val cursor = index.significantChildrenOf(varRef)
		assertTrue(cursor.eat(TokenKind.ConstKeyword))

		val idRef = cursor.takeToken(TokenKind.Identifier)
		assertNotNull(idRef)
		assertTrue(index.isSynthetic(idRef))
		assertEquals(0, index.width(idRef))

		val initRef = cursor.skipToNode()
		assertNotNull(initRef)
		assertEquals("1", index.text(initRef, source))

		val semiRef = cursor.takeToken(TokenKind.Semicolon)
		assertNotNull(semiRef)
		assertTrue(index.isSynthetic(semiRef))
		assertEquals(source.length, index.startOffset(semiRef))
	}

	@Test
	fun `matches CstNode spans and all children across blocks, errors, and synthetic tokens`() {
		val source = """
			//! File doc
			pub fn demo(a: i32) void {
				const = +;
				@@@
				if (a > 0) {
					return
				}
			}
		""".trimIndent()
		val stream = Parser.parseSyntax(StringTextStream(source))
		val cst = stream.toCst()
		val index = stream.index()

		fun assertMatchesCst(cstElement: CstElement, ref: SyntaxRef, expectedParent: SyntaxRef?) {
			assertEquals(expectedParent, index.parentOf(ref))
			assertEquals(cstElement.kind, index.kind(ref))
			assertEquals(cstElement.startOffset, index.startOffset(ref))
			assertEquals(cstElement.endOffset, index.endOffset(ref))
			assertEquals(cstElement.width, index.width(ref))
			assertEquals(cstElement.text(source), index.text(ref, source))

			when (cstElement) {
				is CstToken -> assertEquals(cstElement.isSynthetic, index.isSynthetic(ref))

				is CstNode -> {
					val cursor = index.childrenOf(ref)
					for (expectedChild in cstElement.children) {
						val actualChild = cursor.next()
						assertNotNull(actualChild)
						assertMatchesCst(expectedChild, actualChild, expectedParent = ref)
					}
					assertFalse(cursor.hasNext)
				}
			}
		}

		assertMatchesCst(cst, index.root, expectedParent = null)
	}

	@Test
	fun `handles wide initializer lists in a single pass`() {
		val count = 5_000
		val elements = (1..count).joinToString(", ")
		val source = "const a = .{$elements};"
		val index = index(source)

		val varRef = index.significantChildrenOf(index.root).takeNode(NodeKind.VarDeclaration)
		assertNotNull(varRef)
		val initRef = index.significantChildrenOf(varRef).skipToNode()
		assertNotNull(initRef)
		assertEquals(NodeKind.InitializerExpression, index.nodeKind(initRef))

		val cursor = index.significantChildrenOf(initRef)
		var literalCount = 0
		while (cursor.hasNext) {
			if (cursor.takeNode(NodeKind.LiteralExpression) != null) {
				literalCount++
			} else {
				cursor.next()
			}
		}
		assertEquals(count, literalCount)
	}
}