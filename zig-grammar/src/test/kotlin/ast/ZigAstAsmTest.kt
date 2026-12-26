package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class ZigAstAsmTest {

	@Test
	fun `projects simple asm expression`() {
		val [expr, diags] = parseExpr("""asm ("nop")""")
		assertTrue(diags.isEmpty())

		val asm = assertInstanceOf<ZigExpression.Asm>(expr)
		assertFalse(asm.isVolatile)
		assertEquals("nop", assertInstanceOf<ZigStringLiteral>(asm.template).value.decodeUtf8OrNull())
		assertTrue(asm.outputs.isEmpty())
		assertTrue(asm.inputs.isEmpty())
		assertNull(asm.clobbers)
	}

	@Test
	fun `projects volatile asm with type and variable outputs, inputs, and clobbers`() {
		val source = """
			asm volatile ("syscall"
				: [ret] "={rax}" (-> usize), [out] "=r" (result),
				: [num] "{rax}" (number),
				: .{ .rcx = true, .r11 = true, .memory = true }
			)
		""".trimIndent()

		val [expr, diags] = parseExpr(source)
		assertTrue(diags.isEmpty())

		val asm = assertInstanceOf<ZigExpression.Asm>(expr)
		assertTrue(asm.isVolatile)
		assertEquals("syscall", assertInstanceOf<ZigStringLiteral>(asm.template).value.decodeUtf8OrNull())
		assertEquals(2, asm.outputs.size)
		assertEquals(1, asm.inputs.size)
		assertInstanceOf<ZigExpression.Initializer>(asm.clobbers)

		val [o0, o1] = asm.outputs
		assertEquals("ret", assertInstanceOf<ZigName>(o0.name).text)
		assertEquals("={rax}", o0.constraint?.decodeUtf8OrNull())
		val typeTarget = assertInstanceOf<ZigAsmOutputTarget.Type>(o0.target)
		assertEquals("-> usize", typeTarget.text(source))
		assertEquals("usize", assertInstanceOf<ZigExpression.Reference>(typeTarget.type).name.text)

		assertEquals("out", assertInstanceOf<ZigName>(o1.name).text)
		assertEquals("=r", o1.constraint?.decodeUtf8OrNull())
		val varTarget = assertInstanceOf<ZigAsmOutputTarget.Variable>(o1.target)
		assertEquals("result", varTarget.name?.text)
		assertEquals("result", varTarget.text(source))

		val input = asm.inputs.single()
		assertEquals("num", assertInstanceOf<ZigName>(input.name).text)
		assertEquals("{rax}", input.constraint?.decodeUtf8OrNull())
		assertEquals("number", assertInstanceOf<ZigExpression.Reference>(input.value).name.text)
	}

	@Test
	fun `reports MultipleAsmClobbers on legacy comma-separated clobbers`() {
		val source = """asm volatile ("nop" ::: "cc", "memory")"""
		val [expr, diags] = parseExpr(source)

		val asm = assertInstanceOf<ZigExpression.Asm>(expr)
		assertEquals("cc", assertInstanceOf<ZigStringLiteral>(asm.clobbers).value.decodeUtf8OrNull())
		assertEquals([DiagnosticCode.ZigAstError.MultipleAsmClobbers], diags.map { it.code })
		assertEquals(""""memory"""", source.substring(diags.single().startOffset, diags.single().endOffset))
	}
}