package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
	inner class Enums {

		@Test
		fun `projects exhaustive enum with backing type, doc comments, fields, and declarations`() {
			val source = """
				enum(u8) {
					//! Color tag
					/// Primary red
					red,
					green = 2,
					pub fn isRed() bool {}
				}
			""".trimIndent()

			val [expr, diags] = parseType(source)
			assertTrue(diags.isEmpty())

			val enumType = assertInstanceOf<ZigType.Enum>(expr)
			assertEquals([" Color tag"], enumType.topLevelDocComments)
			assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(enumType.backingType).name.text)
			assertTrue(enumType.isExhaustive)
			assertNull(enumType.nonExhaustive)
			assertEquals(2, enumType.fields.size)
			assertEquals(1, enumType.declarations.size)

			val [red, green] = enumType.fields
			assertEquals([" Primary red"], red.docComments)
			assertEquals("red", red.name.text)
			assertNull(red.value)

			assertEquals("green", green.name.text)
			assertEquals(BigInteger.TWO, assertInstanceOf<ZigIntLiteral>(green.value).value)
			assertInstanceOf<ZigFnDeclaration>(enumType.declarations.single())
		}

		@Test
		fun `projects non-exhaustive enum with trailing blank marker`() {
			val source = "enum(u8) { ok = 0, _ }"
			val [expr, diags] = parseType(source)
			assertTrue(diags.isEmpty())

			val enumType = assertInstanceOf<ZigType.Enum>(expr)
			assertFalse(enumType.isExhaustive)
			val marker = assertInstanceOf<ZigBlank>(enumType.nonExhaustive)
			assertEquals("_", marker.text(source))
			assertEquals(1, enumType.fields.size)
			assertEquals("ok", enumType.fields.single().name.text)
		}

		@Test
		fun `reports EnumLayout on extern, packed, and bitpack enums`() {
			for ([source, expectedKeyword] in [
				"extern enum { a }" to "extern",
				"packed enum(u8) { a }" to "packed",
				"bitpack enum(u8) { a }" to "bitpack",
			]) {
				val [expr, diags] = parseType(source)
				val enumType = assertInstanceOf<ZigType.Enum>(expr)
				assertEquals([DiagnosticCode.ZigAstError.EnumLayout], diags.map { it.code })
				assertEquals(expectedKeyword, source.substring(diags.single().startOffset, diags.single().endOffset))
				assertEquals(1, enumType.fields.size)
			}
		}

		@Test
		fun `reports invalid enum field clauses while preserving valid field parts`() {
			val source = "enum { comptime a: u8 align(4) = 1, *u8 }"
			val [expr, diags] = parseType(source)

			val enumType = assertInstanceOf<ZigType.Enum>(expr)
			assertEquals(
				[
					DiagnosticCode.ZigAstError.EnumFieldComptime,
					DiagnosticCode.ZigAstError.EnumFieldWithType,
					DiagnosticCode.ZigAstError.EnumFieldWithAlignment,
					DiagnosticCode.ZigAstError.EnumFieldMissingName,
				],
				diags.map { it.code },
			)
			assertEquals("comptime", source.substring(diags[0].startOffset, diags[0].endOffset))
			assertEquals("u8", source.substring(diags[1].startOffset, diags[1].endOffset))
			assertEquals("align(4)", source.substring(diags[2].startOffset, diags[2].endOffset))
			assertEquals("*u8", source.substring(diags[3].startOffset, diags[3].endOffset))

			val field = enumType.fields.single()
			assertEquals("a", field.name.text)
			assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(field.value).value)
		}

		@Test
		fun `reports non-exhaustive marker diagnostics`() {
			val source = "enum(u8) { a, _ = 1, b, _ }"
			val [expr, diags] = parseType(source)

			val enumType = assertInstanceOf<ZigType.Enum>(expr)
			assertEquals(
				[
					DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerValue,
					DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerNotLast,
					DiagnosticCode.ZigAstError.DuplicateNonExhaustiveEnumMarker,
				],
				diags.map { it.code },
			)
			assertEquals("1", source.substring(diags[0].startOffset, diags[0].endOffset))
			assertEquals("_", source.substring(diags[1].startOffset, diags[1].endOffset))
			assertEquals("_", source.substring(diags[2].startOffset, diags[2].endOffset))

			assertFalse(enumType.isExhaustive)
			assertEquals(["a", "b"], enumType.fields.map { it.name.text })
		}
	}

	@Nested
	inner class Unions {

		@Test
		fun `projects bare, explicitly tagged, and auto-enum unions with fields and declarations`() {
			val bareSource = """
				union {
					//! Bare union
					/// Integer arm
					int: i32 align(4),
					none,
					pub fn tag() void {}
				}
			""".trimIndent()
			val [bareExpr, bareDiags] = parseType(bareSource)
			assertTrue(bareDiags.isEmpty())
			val bare = assertInstanceOf<ZigType.Union>(bareExpr)
			assertEquals([" Bare union"], bare.topLevelDocComments)
			assertEquals(ZigUnionLayout.Auto(null), bare.layout)
			assertNull(bare.tag)
			assertNull(bare.backingType)
			assertEquals(2, bare.fields.size)
			assertEquals(1, bare.declarations.size)

			val [intField, noneField] = bare.fields
			assertEquals([" Integer arm"], intField.docComments)
			assertEquals("int", intField.name.text)
			assertEquals("i32", assertInstanceOf<ZigExpression.Reference>(intField.type).name.text)
			assertNotNull(intField.alignment)
			assertNull(intField.tagValue)

			assertEquals("none", noneField.name.text)
			assertNull(noneField.type)
			assertNull(noneField.tagValue)

			val explicitSource = "union(Tag) { a: u8, b: u16 }"
			val [explicitExpr, explicitDiags] = parseType(explicitSource)
			assertTrue(explicitDiags.isEmpty())
			val explicit = assertInstanceOf<ZigType.Union>(explicitExpr)
			val explicitTag = assertInstanceOf<ZigUnionTag.Explicit>(explicit.tag)
			assertEquals("(Tag)", explicitTag.text(explicitSource))
			assertEquals("Tag", assertInstanceOf<ZigExpression.Reference>(explicitTag.expression).name.text)

			val autoEnumSource = "union(enum(u8)) { a: i32 = 1, b = 2 }"
			val [autoEnumExpr, autoEnumDiags] = parseType(autoEnumSource)
			assertTrue(autoEnumDiags.isEmpty())
			val autoEnum = assertInstanceOf<ZigType.Union>(autoEnumExpr)
			val autoTag = assertInstanceOf<ZigUnionTag.AutoEnum>(autoEnum.tag)
			assertEquals("(enum(u8))", autoTag.text(autoEnumSource))
			assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(autoTag.backingType).name.text)
			assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(autoEnum.fields[0].tagValue).value)
			assertNull(autoEnum.fields[1].type)
			assertEquals(BigInteger.TWO, assertInstanceOf<ZigIntLiteral>(autoEnum.fields[1].tagValue).value)
		}

		@Test
		fun `projects extern and bitpack union layouts`() {
			val externSource = "extern union { a: u32, b: f32 }"
			val [externExpr, externDiags] = parseType(externSource)
			assertTrue(externDiags.isEmpty())
			val externUnion = assertInstanceOf<ZigType.Union>(externExpr)
			assertEquals("extern", assertInstanceOf<ZigUnionLayout.Extern>(externUnion.layout).text(externSource))
			assertNull(externUnion.tag)
			assertNull(externUnion.backingType)

			val bitpackPlain = assertInstanceOf<ZigType.Union>(parseType("packed union { a: u8, b: i8 }").first)
			assertInstanceOf<ZigUnionLayout.Bitpack>(bitpackPlain.layout)
			assertNull(bitpackPlain.backingType)

			val bitpackBackedSource = "bitpack union(u32) { a: u32, b: f32 }"
			val [bitpackExpr, bitpackDiags] = parseType(bitpackBackedSource)
			assertTrue(bitpackDiags.isEmpty())
			val bitpackUnion = assertInstanceOf<ZigType.Union>(bitpackExpr)
			assertEquals("bitpack", assertInstanceOf<ZigUnionLayout.Bitpack>(bitpackUnion.layout).text(bitpackBackedSource))
			assertEquals("u32", assertInstanceOf<ZigExpression.Reference>(bitpackUnion.backingType).name.text)
			assertNull(bitpackUnion.tag)
		}

		@Test
		fun `reports UnionTagWithLayout on extern union tags and bitpack enum tags`() {
			for ([source, expectedSpan] in [
				"extern union(Tag) { a: u32 }" to "(Tag)",
				"extern union(enum) { a: u32 }" to "(enum)",
				"bitpack union(enum) { a: u32 }" to "(enum)",
				"packed union(enum(u8)) { a: u8 }" to "(enum(u8))",
			]) {
				val [expr, diags] = parseType(source)
				val unionType = assertInstanceOf<ZigType.Union>(expr)
				assertEquals([DiagnosticCode.ZigAstError.UnionTagWithLayout], diags.map { it.code })
				assertEquals(expectedSpan, source.substring(diags.single().startOffset, diags.single().endOffset))
				assertEquals(1, unionType.fields.size)
			}
		}

		@Test
		fun `reports UnionFieldComptime and UnionFieldMissingName while preserving valid fields`() {
			val source = "union { comptime a: u8, *u8, _: u16 }"
			val [expr, diags] = parseType(source)

			val unionType = assertInstanceOf<ZigType.Union>(expr)
			assertEquals(
				[
					DiagnosticCode.ZigAstError.UnionFieldComptime,
					DiagnosticCode.ZigAstError.UnionFieldMissingName,
					DiagnosticCode.ZigAstError.UnionFieldMissingName,
				],
				diags.map { it.code },
			)
			assertEquals("comptime", source.substring(diags[0].startOffset, diags[0].endOffset))
			assertEquals("*u8", source.substring(diags[1].startOffset, diags[1].endOffset))
			assertEquals("_", source.substring(diags[2].startOffset, diags[2].endOffset))

			val field = unionType.fields.single()
			assertEquals("a", field.name.text)
			assertEquals("u8", assertInstanceOf<ZigExpression.Reference>(field.type).name.text)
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

	@Nested
	inner class ErrorSets {

		@Test
		fun `projects empty and documented error sets`() {
			val [emptyExpr, emptyDiags] = parseType("error{}")
			assertTrue(emptyDiags.isEmpty())
			assertTrue(assertInstanceOf<ZigType.ErrorSet>(emptyExpr).members.isEmpty())

			val source = """
				error {
					/// Allocation failed
					OutOfMemory,
					@"custom error",
				}
			""".trimIndent()
			val [expr, diags] = parseType(source)
			assertTrue(diags.isEmpty())

			val errorSet = assertInstanceOf<ZigType.ErrorSet>(expr)
			assertEquals(2, errorSet.members.size)

			val [m0, m1] = errorSet.members
			assertEquals([" Allocation failed"], m0.docComments)
			assertEquals("OutOfMemory", m0.name.text)
			assertEquals("custom error", m1.name.text)
			assertTrue(m1.name.isQuoted)
		}

		@Test
		fun `skips malformed error set members while preserving valid ones`() {
			val source = """error { @"a\x00b", Valid }"""
			val [expr, diags] = parseType(source)

			val errorSet = assertInstanceOf<ZigType.ErrorSet>(expr)
			assertEquals([DiagnosticCode.ZigAstError.NullByteInIdentifier], diags.map { it.code })
			assertEquals(["Valid"], errorSet.members.map { it.name.text })
		}
	}
}