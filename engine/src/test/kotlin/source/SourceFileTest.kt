package com.zigocracy.sdk.engine.source

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SourceFileTest {
	@Test
	fun `fromVirtualText slices text and lazily builds LineMap`() {
		val file = SourceFile.fromVirtualText("const a = 1;\nconst b = 2;")
		assertEquals(25, file.width)
		assertEquals("const a", file.getTextSlice(0, 7))
		assertEquals(2, file.lineMap.getLineCount())
		assertEquals(2, file.lineMap.getCoordinates(13).line)
		assertEquals(1, file.lineMap.getCoordinates(13).column)

		assertThrows<IllegalArgumentException> { file.getTextSlice(-1, 2) }
		assertThrows<IllegalArgumentException> { file.getTextSlice(20, 10) }
	}

	@Test
	fun `fromVirtualText rejects invalid virtual paths`() {
		assertThrows<IllegalArgumentException> { SourceFile.fromVirtualText("const x = 1;", "relative.zig") }
	}
}