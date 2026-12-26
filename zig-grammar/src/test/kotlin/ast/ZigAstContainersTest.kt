package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.math.BigInteger

class ZigAstContainersTest {

	@Nested
	inner class Structs {

		@Test
		fun `projects auto struct with doc comments, fields, and declarations`() {
			val source = """
				struct {
					//! Record doc
					comptime tag: u8 = 1,
					value: u32 align(4),
					_: u16,
					u8,
					pub fn zero() void {}
				}
			""".trimIndent()

			val [expr, diags] = parseType(source)
			assertTrue(diags.isEmpty())

			val structType = assertInstanceOf<ZigType.Struct>(expr)
			assertEquals(ZigStructLayout.Auto, structType.layout)
			assertNull(structType.backingType)
			assertEquals([" Record doc"], structType.topLevelDocComments)
			assertEquals(4, structType.fields.size)
			assertEquals(1, structType.declarations.size)

			val [f0, f1, f2, f3] = structType.fields
			assertTrue(f0.isComptime)
			assertEquals("tag", assertInstanceOf<ZigName>(f0.name).text)
			assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(f0.defaultValue).value)

			assertEquals("value", assertInstanceOf<ZigName>(f1.name).text)
			assertNotNull(f1.alignment)

			assertInstanceOf<ZigBlank>(f2.name)
			assertNull(f3.name)
			assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(f3.type).name.text)
		}

		@Test
		fun `projects extern struct layout`() {
			val source = "extern struct { a: u32 }"
			val [expr, diags] = parseType(source)
			assertTrue(diags.isEmpty())

			val structType = assertInstanceOf<ZigType.Struct>(expr)
			val layout = assertInstanceOf<ZigStructLayout.Extern>(structType.layout)
			assertEquals("extern", layout.text(source))
			assertNull(structType.backingType)
		}

		@Test
		fun `projects packed and bitpack layouts with and without backing types`() {
			val packedPlainSource = "packed struct { a: u4 }"
			val packedPlain = assertInstanceOf<ZigType.Struct>(parseType(packedPlainSource).first)
			val packedPlainLayout = assertInstanceOf<ZigStructLayout.Bitpack>(packedPlain.layout)
			assertEquals("packed", packedPlainLayout.text(packedPlainSource))
			assertNull(packedPlain.backingType)

			val packedBackedSource = "packed struct(u8) { low: u4, high: u4 }"
			val [packedBackedExpr, packedDiags] = parseType(packedBackedSource)
			assertTrue(packedDiags.isEmpty())
			val packedBacked = assertInstanceOf<ZigType.Struct>(packedBackedExpr)
			val packedBackedLayout = assertInstanceOf<ZigStructLayout.Bitpack>(packedBacked.layout)
			assertEquals("packed", packedBackedLayout.text(packedBackedSource))
			assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(packedBacked.backingType).name.text)

			val bitpackPlainSource = "bitpack struct { a: u4 }"
			val bitpackPlain = assertInstanceOf<ZigType.Struct>(parseType(bitpackPlainSource).first)
			val bitpackPlainLayout = assertInstanceOf<ZigStructLayout.Bitpack>(bitpackPlain.layout)
			assertEquals("bitpack", bitpackPlainLayout.text(bitpackPlainSource))
			assertNull(bitpackPlain.backingType)

			val bitpackBackedSource = "bitpack struct(u16) { flags: u16 }"
			val [bitpackBackedExpr, bitpackDiags] = parseType(bitpackBackedSource)
			assertTrue(bitpackDiags.isEmpty())
			val bitpackBacked = assertInstanceOf<ZigType.Struct>(bitpackBackedExpr)
			val bitpackBackedLayout = assertInstanceOf<ZigStructLayout.Bitpack>(bitpackBacked.layout)
			assertEquals("bitpack", bitpackBackedLayout.text(bitpackBackedSource))
			assertEquals("u16", assertInstanceOf<ZigExpression.Reference>(bitpackBacked.backingType).name.text)
		}

		@Test
		fun `reports StructBackingType on auto and extern structs while preserving fields`() {
			val autoSource = "struct(u8) { a: u8 }"
			val [autoExpr, autoDiags] = parseType(autoSource)
			val autoStruct = assertInstanceOf<ZigType.Struct>(autoExpr)
			assertEquals(ZigStructLayout.Auto, autoStruct.layout)
			assertEquals(1, autoStruct.fields.size)
			assertEquals([DiagnosticCode.ZigAstError.StructBackingType], autoDiags.map { it.code })
			assertEquals("(u8)", autoSource.substring(autoDiags.single().startOffset, autoDiags.single().endOffset))

			val externSource = "extern struct(u32) { a: u32 }"
			val [externExpr, externDiags] = parseType(externSource)
			val externStruct = assertInstanceOf<ZigType.Struct>(externExpr)
			assertInstanceOf<ZigStructLayout.Extern>(externStruct.layout)
			assertEquals(1, externStruct.fields.size)
			assertEquals([DiagnosticCode.ZigAstError.StructBackingType], externDiags.map { it.code })
			assertEquals("(u32)", externSource.substring(externDiags.single().startOffset, externDiags.single().endOffset))
		}
	}

	@Nested
	inner class Opaques {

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
}