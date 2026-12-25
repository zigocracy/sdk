package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class ZigAstContainersTest {

	@Test
	fun `projects opaque types with doc comments and declarations`() {
		val source = """
			opaque {
				//! Opaque handle
				pub const magic = 1;
				pub fn close(self: *anyopaque) void {}
			}
		""".trimIndent()

		val [expr, diags] = parseType(source)
		assertTrue(diags.isEmpty())

		val opaque = assertInstanceOf<ZigType.Opaque>(expr)
		assertEquals([" Opaque handle"], opaque.topLevelDocComments)
		assertEquals(2, opaque.declarations.size)
		assertInstanceOf<ZigVarDeclaration>(opaque.declarations[0])
		assertInstanceOf<ZigFnDeclaration>(opaque.declarations[1])
	}

	@Test
	fun `reports ZigAstError for layout modifiers and fields on opaque types`() {
		val source = "extern opaque { x: u32, pub const ok = 1; }"
		val [expr, diags] = parseType(source)

		val opaque = assertInstanceOf<ZigType.Opaque>(expr)
		assertEquals(1, opaque.declarations.size)
		assertEquals(
			[DiagnosticCode.ZigAstError.OpaqueLayout, DiagnosticCode.ZigAstError.OpaqueField],
			diags.map { it.code },
		)
		assertEquals("extern", source.substring(diags[0].startOffset, diags[0].endOffset))
		assertEquals("x: u32", source.substring(diags[1].startOffset, diags[1].endOffset))
	}
}