package com.zigocracy.sdk.zig.ast

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.math.BigInteger

class ZigAstTypesTest {

	@Test
	fun `projects optional types`() {
		val [expr, diags] = parseType("??u32")
		assertTrue(diags.isEmpty())
		val outer = assertInstanceOf<ZigType.Optional>(expr)
		val inner = assertInstanceOf<ZigType.Optional>(outer.child)
		assertEquals("u32", assertInstanceOf<ZigExpression.Reference>(inner.child).name.text)
	}

	@Test
	fun `projects single, many, slice, and C pointers with sentinels`() {
		val [oneExpr, oneDiags] = parseType("*u8")
		assertTrue(oneDiags.isEmpty())
		val one = assertInstanceOf<ZigType.Pointer>(oneExpr)
		assertEquals(ZigPointerKind.One, one.kind)
		assertNull(one.sentinel)
		assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(one.child).name.text)

		val [manyExpr, manyDiags] = parseType("[*:0]u8")
		assertTrue(manyDiags.isEmpty())
		val many = assertInstanceOf<ZigType.Pointer>(manyExpr)
		val manyKind = assertInstanceOf<ZigPointerKind.Many>(many.kind)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(manyKind.sentinel).value)
		assertEquals(manyKind.sentinel, many.sentinel)

		val [sliceExpr, sliceDiags] = parseType("[:0]const u8")
		assertTrue(sliceDiags.isEmpty())
		val slice = assertInstanceOf<ZigType.Pointer>(sliceExpr)
		val sliceKind = assertInstanceOf<ZigPointerKind.Slice>(slice.kind)
		assertTrue(slice.isConst)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(sliceKind.sentinel).value)
		assertEquals(sliceKind.sentinel, slice.sentinel)

		val [cExpr, cDiags] = parseType("[*c]u8")
		assertTrue(cDiags.isEmpty())
		val cPtr = assertInstanceOf<ZigType.Pointer>(cExpr)
		assertEquals(ZigPointerKind.C, cPtr.kind)
		assertNull(cPtr.sentinel)
	}

	@Test
	fun `projects pointer modifiers and desugars double pointer`() {
		val [modExpr, modDiags] = parseType("*allowzero align(4:0:8) addrspace(.generic) const volatile u32")
		assertTrue(modDiags.isEmpty())
		val modPtr = assertInstanceOf<ZigType.Pointer>(modExpr)
		assertTrue(modPtr.isAllowzero)
		assertTrue(modPtr.isConst)
		assertTrue(modPtr.isVolatile)
		assertNotNull(modPtr.alignment)
		assertEquals("generic", assertInstanceOf<ZigExpression.DotIdentifier>(modPtr.addrSpace).name?.text)

		val source = "**const u8"
		val [doubleExpr, doubleDiags] = parseType(source)
		assertTrue(doubleDiags.isEmpty())
		val outer = assertInstanceOf<ZigType.Pointer>(doubleExpr)
		assertEquals(ZigPointerKind.One, outer.kind)
		assertFalse(outer.isConst)
		assertEquals("**const u8", outer.text(source))

		val inner = assertInstanceOf<ZigType.Pointer>(outer.child)
		assertEquals(ZigPointerKind.One, inner.kind)
		assertTrue(inner.isConst)
		assertEquals("*const u8", inner.text(source))
		assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(inner.child).name.text)
	}

	@Test
	fun `projects fixed and inferred-length array types with optional sentinels`() {
		val [fixedExpr, fixedDiags] = parseType("[16:0]u8")
		assertTrue(fixedDiags.isEmpty())
		val fixed = assertInstanceOf<ZigType.Array>(fixedExpr)
		assertFalse(fixed.isInferredLength)
		assertEquals(BigInteger.valueOf(16), assertInstanceOf<ZigIntLiteral>(fixed.length).value)
		assertEquals(BigInteger.ZERO, assertInstanceOf<ZigIntLiteral>(fixed.sentinel).value)
		assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(fixed.child).name.text)

		val inferredSource = "[_]u8"
		val [inferredExpr, inferredDiags] = parseType(inferredSource)
		assertTrue(inferredDiags.isEmpty())
		val inferred = assertInstanceOf<ZigType.Array>(inferredExpr)
		assertTrue(inferred.isInferredLength)
		val blank = assertInstanceOf<ZigBlank>(inferred.length)
		assertEquals("_", blank.text(inferredSource))
		assertNull(inferred.sentinel)
	}
}