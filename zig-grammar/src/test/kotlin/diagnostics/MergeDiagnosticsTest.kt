package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class MergeDiagnosticsTest {

	@Test
	fun `returns non-empty sorted list directly without copying when the other list is empty`() {
		val sorted = listOf(
			SyntaxDiagnostic(DiagnosticCode.ParserError.ExpectedExpression, startOffset = 2, width = 1),
			SyntaxDiagnostic(DiagnosticCode.ZigAstError.MultipleAsmClobbers, startOffset = 10, width = 3),
		)
		val empty = emptyList<SyntaxDiagnostic>()

		assertSame(empty, mergeDiagnostics(empty, empty))
		assertSame(sorted, mergeDiagnostics(sorted, empty))
		assertSame(sorted, mergeDiagnostics(empty, sorted))
	}

	@Test
	fun `reorders an unsorted single list when the other list is empty`() {
		val late = SyntaxDiagnostic(DiagnosticCode.ParserError.ExpectedExpression, startOffset = 20, width = 1)
		val early = SyntaxDiagnostic(DiagnosticCode.ZigAstError.MultipleAsmClobbers, startOffset = 4, width = 2)

		assertEquals(listOf(early, late), mergeDiagnostics(listOf(late, early), emptyList()))
		assertEquals(listOf(early, late), mergeDiagnostics(emptyList(), listOf(late, early)))
	}

	@Test
	fun `merges two lists by startOffset then width while preserving order on identical spans`() {
		val d1 = SyntaxDiagnostic(DiagnosticCode.ParserError.ExpectedExpression, startOffset = 5, width = 0)
		val d2 = SyntaxDiagnostic(DiagnosticCode.ParserError.ExpectedToken(TokenKind.Semicolon), startOffset = 5, width = 3)
		val d3 = SyntaxDiagnostic(DiagnosticCode.ZigAstError.MultipleAsmClobbers, startOffset = 5, width = 3)
		val d4 = SyntaxDiagnostic(DiagnosticCode.ZigAstError.StructBackingType, startOffset = 1, width = 6)
		val d5 = SyntaxDiagnostic(DiagnosticCode.ParserError.InvalidLogicalAnd, startOffset = 12, width = 2)

		val merged = mergeDiagnostics(listOf(d2, d5, d1), listOf(d3, d4))
		assertEquals(listOf(d4, d1, d2, d3, d5), merged)
	}
}