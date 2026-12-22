package com.zigocracy.sdk.zig.cst

import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.syntax.TokenKind
import com.zigocracy.sdk.zig.text.SourceFile
import com.zigocracy.sdk.zig.text.impl.SourceFileTextStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class CstTest {

	private fun parseCst(source: String): CstNode {
		val stream = Parser.parseSyntax(SourceFileTextStream(SourceFile.forTesting(source)))
		val root = stream.toCst()
		assertCstInvariants(root, stream, source)
		return root
	}

	private fun assertCstInvariants(root: CstNode, stream: SyntaxStream, source: String) {
		assertEquals(0, root.startOffset)
		assertEquals(source.length, root.width)
		assertEquals(source.length, root.endOffset)
		assertEquals(source, root.text(source))

		val reconstructed = StringBuilder()
		var elementCount = 0

		fun walk(element: CstElement) {
			elementCount++
			assertEquals(element.startOffset + element.width, element.endOffset)

			when (element) {
				is CstToken -> {
					assertEquals(element.width == 0, element.isSynthetic)
					reconstructed.append(element.text(source))
				}

				is CstNode -> {
					var cursor = element.startOffset
					for (child in element.children) {
						assertEquals(cursor, child.startOffset)
						walk(child)
						cursor = child.endOffset
					}
					assertEquals(element.endOffset, cursor)
				}
			}
		}

		walk(root)
		assertEquals(stream.events.size, elementCount)
		assertEquals(source, reconstructed.toString())
	}

	private fun CstNode.findNode(kind: NodeKind): CstNode =
		allNodes().first { it.kind == kind }

	private fun CstNode.allNodes(): List<CstNode> = buildList {
		fun collect(node: CstNode) {
			add(node)
			for (child in node.children) {
				if (child is CstNode) collect(child)
			}
		}
		collect(this@allNodes)
	}

	@Nested
	inner class Structure {

		@Test
		fun `empty file produces an empty File node`() {
			val root = parseCst("")

			assertEquals(NodeKind.File, root.kind)
			assertTrue(root.children.isEmpty())
		}

		@Test
		fun `preserves trivia, punctuation, and exact token offsets in a declaration`() {
			val source = """
				/// Doc comment
				pub const x: i32 = 42; // trailing
			""".trimIndent()
			val root = parseCst(source)

			val varDecl = root.findNode(NodeKind.VarDeclaration)
			assertEquals(source.substringBefore(" // trailing"), varDecl.text(source))

			val name = varDecl.children.filterIsInstance<CstToken>().first { it.kind == TokenKind.Identifier }
			assertEquals("x", name.text(source))
			assertEquals(source.indexOf("x"), name.startOffset)
			assertFalse(name.isSynthetic)
		}

		@Test
		fun `preserves nested spans across functions, blocks, and expressions`() {
			val source = """
				pub fn add(a: i32, b: i32) i32 {
					return a + b;
				}
			""".trimIndent()
			val root = parseCst(source)

			assertEquals(source, root.findNode(NodeKind.FnDeclaration).text(source))
			assertEquals("{\n\treturn a + b;\n}", root.findNode(NodeKind.Block).text(source))
			assertEquals("a + b", root.findNode(NodeKind.BinaryExpression).text(source))
		}

		@Test
		fun `projects ZON-shaped initializer structures losslessly`() {
			val source = """
				const pkg = .{
					.name = .zigocracy,
					.version = "0.1.0",
					.paths = .{ "build.zig", "src" },
				};
			""".trimIndent()
			val root = parseCst(source)

			val init = root.findNode(NodeKind.InitializerExpression)
			assertTrue(init.text(source).startsWith(".{"))
			assertTrue(init.text(source).endsWith("}"))
		}
	}

	@Nested
	inner class ErrorRecovery {

		@Test
		fun `places synthetic tokens at the exact insertion offset with zero width`() {
			val source = "const x = 1"
			val root = parseCst(source)

			val semicolon = root.findNode(NodeKind.VarDeclaration)
				.children
				.filterIsInstance<CstToken>()
				.single { it.kind == TokenKind.Semicolon }

			assertTrue(semicolon.isSynthetic)
			assertEquals(source.length, semicolon.startOffset)
			assertEquals(0, semicolon.width)
			assertEquals("", semicolon.text(source))
		}

		@Test
		fun `preserves empty placeholder nodes and unexpected token wrappers`() {
			val source = "const x = ; const const y = 2;"
			val root = parseCst(source)

			val placeholder = root.findNode(NodeKind.PlaceholderExpression)
			assertTrue(placeholder.children.isEmpty())
			assertEquals(0, placeholder.width)
			assertEquals(source.indexOf(";"), placeholder.startOffset)
		}
	}
}