package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.rules.parseExpression
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.text.unicode.CodePoint

class ZigAstLiteralsTest {

	private fun parseExpr(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
		val state = ParserState(StringTextStream(source))
		val mark = state.startRoot()
		state.parseExpression()
		val stream = state.finishRoot(mark, NodeKind.File)
		return ZigAstBuilder(stream, source).buildRootExpression()
	}

	@Test
	fun `reuses stream diagnostics list without copying when no AST errors occur`() {
		val source = "42"
		val state = ParserState(StringTextStream(source))
		val mark = state.startRoot()
		state.parseExpression()
		val stream = state.finishRoot(mark, NodeKind.File)

		val (_, diagnostics) = ZigAstBuilder(stream, source).buildRootExpression()
		assertSame(stream.diagnostics, diagnostics)
	}

	@Test
	fun `decodes integer, float, char, single-line string, and multiline string literals`() {
		val (intExpr, intDiags) = parseExpr("0xFF_00")
		assertTrue(intDiags.isEmpty())
		assertEquals(BigInteger.valueOf(0xFF00), assertInstanceOf<ZigIntLiteral>(intExpr).value)

		val (floatExpr, floatDiags) = parseExpr("0x1.8p0")
		assertTrue(floatDiags.isEmpty())
		assertEquals(0, BigDecimal("1.5").compareTo(assertInstanceOf<ZigFloatLiteral>(floatExpr).value))

		val (tinyHex, tinyDiags) = parseExpr("0x1p-16494")
		assertTrue(tinyDiags.isEmpty())
		assertInstanceOf<ZigFloatLiteral>(tinyHex)

		val (charExpr, charDiags) = parseExpr("""'\u{1F408}'""")
		assertTrue(charDiags.isEmpty())
		assertEquals(CodePoint(0x1F408), assertInstanceOf<ZigCharLiteral>(charExpr).value)

		val (strExpr, strDiags) = parseExpr(""""hello\xFF"""")
		assertTrue(strDiags.isEmpty())
		val bytes = assertInstanceOf<ZigStringLiteral>(strExpr).value
		assertArrayEquals(
			byteArrayOf('h'.code.toByte(), 'e'.code.toByte(), 'l'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(), 0xFF.toByte()),
			bytes.copyBytes(),
		)
		assertNull(bytes.decodeUtf8OrNull())

		val multiline = """
			\\line 1
			\\line 2
		""".trimIndent()
		val (multiExpr, multiDiags) = parseExpr(multiline)
		assertTrue(multiDiags.isEmpty())
		assertEquals("line 1\nline 2", assertInstanceOf<ZigStringLiteral>(multiExpr).value.decodeUtf8OrNull())
	}

	@Test
	fun `unwraps grouped expressions and projects primary expressions and blocks`() {
		val (grouped, groupedDiags) = parseExpr("(((42)))")
		assertTrue(groupedDiags.isEmpty())
		assertEquals(BigInteger.valueOf(42), assertInstanceOf<ZigIntLiteral>(grouped).value)

		val (plainRef, _) = parseExpr("u32")
		val plainName = assertInstanceOf<ZigExpression.Reference>(plainRef).name
		assertEquals("u32", plainName.text)
		assertFalse(plainName.isQuoted)

		val (quotedRef, _) = parseExpr("""@"u32"""")
		val quotedName = assertInstanceOf<ZigExpression.Reference>(quotedRef).name
		assertEquals("u32", quotedName.text)
		assertTrue(quotedName.isQuoted)

		val (blank, _) = parseExpr("_")
		assertInstanceOf<ZigBlank>(blank)

		val (dotId, _) = parseExpr(".foo")
		assertEquals("foo", assertInstanceOf<ZigExpression.DotIdentifier>(dotId).name?.text)

		val (errAccess, _) = parseExpr("error.OutOfMemory")
		assertEquals("OutOfMemory", assertInstanceOf<ZigExpression.ErrorAccess>(errAccess).name?.text)

		val (unreachable, _) = parseExpr("unreachable")
		assertInstanceOf<ZigExpression.Unreachable>(unreachable)

		val (blockExpr, blockDiags) = parseExpr("blk: { 1; }")
		assertTrue(blockDiags.isEmpty())
		val block = assertInstanceOf<ZigBlock>(blockExpr)
		assertEquals("blk", block.label?.text)
		val stmt = assertInstanceOf<ZigStatement.Expression>(block.statements.single())
		assertEquals(BigInteger.ONE, assertInstanceOf<ZigIntLiteral>(stmt.expression).value)
	}

	@Test
	fun `reports ZigAstError for null-byte identifiers, invalid UTF-8 identifiers, and extreme float exponents`() {
		val (nullExpr, nullDiags) = parseExpr("""@"a\x00b"""")
		assertInstanceOf<ZigExpression.Error>(nullExpr)
		assertEquals([DiagnosticCode.ZigAstError.NullByteInIdentifier], nullDiags.map { it.code })

		val (utf8Expr, utf8Diags) = parseExpr("""@"\xFF"""")
		assertInstanceOf<ZigExpression.Error>(utf8Expr)
		assertEquals([DiagnosticCode.ZigAstError.InvalidUtf8Identifier], utf8Diags.map { it.code })

		val (hexExpExpr, hexExpDiags) = parseExpr("0x1p200000")
		assertInstanceOf<ZigExpression.Error>(hexExpExpr)
		assertEquals([DiagnosticCode.ZigAstError.FloatExponentOutOfRange], hexExpDiags.map { it.code })

		val (decExpExpr, decExpDiags) = parseExpr("1e10000000000")
		assertInstanceOf<ZigExpression.Error>(decExpExpr)
		assertEquals([DiagnosticCode.ZigAstError.FloatExponentOutOfRange], decExpDiags.map { it.code })

		val (missingDot, missingDotDiags) = parseExpr(".")
		val dotNode = assertInstanceOf<ZigExpression.DotIdentifier>(missingDot)
		assertNull(dotNode.name)
		assertNotNull(missingDotDiags.firstOrNull())
	}
}