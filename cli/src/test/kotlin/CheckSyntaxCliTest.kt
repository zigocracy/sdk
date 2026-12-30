package com.zigocracy.sdk.cli

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class CheckSyntaxCliTest {

	@Test
	fun `all official ZON test files pass via directory autodetection`() {
		val testDir = Path.of("..", "zig-grammar", "src", "test", "resources", "zig-official-zon-test")
		val result = CheckSyntaxCommand().test(listOf(testDir.toString()))

		assertEquals(0, result.statusCode, "Expected exit code 0, got output:\n${result.output}")
	}

	@Test
	fun `reports ZON validation diagnostics for invalid ZON file`(@TempDir tempDir: Path) {
		val badZon = tempDir.resolve("bad.zon")
		Files.writeString(badZon, "-0")

		val result = CheckSyntaxCommand().test(listOf("--error-style=gnu", badZon.toString()))

		assertEquals(1, result.statusCode, "Unexpected output:\n${result.output}")
		assertTrue(result.output.contains("Negative zero"), "Unexpected output:\n${result.output}")
	}

	@Test
	fun `allows forcing ZON mode on a non-zon file with --lang zon`(@TempDir tempDir: Path) {
		val customFile = tempDir.resolve("manifest.txt")
		Files.writeString(customFile, ".{ .name = .zigocracy }")

		val result = CheckSyntaxCommand().test(listOf("--lang", "zon", customFile.toString()))

		assertEquals(0, result.statusCode, "Unexpected output:\n${result.output}")
	}

	@Test
	fun `reports Zig AST diagnostics and orders them with parser errors by position`(@TempDir tempDir: Path) {
		val zigFile = tempDir.resolve("mixed.zig")
		Files.writeString(
			zigFile,
			"""
				const a = .{ .x = 1, 2 };
				const b = ;
			""".trimIndent(),
		)

		val result = CheckSyntaxCommand().test(listOf("--error-style=gnu", zigFile.toString()))

		assertEquals(1, result.statusCode, "Unexpected output:\n${result.output}")
		val line1Index = result.output.indexOf("$zigFile:1:")
		val line2Index = result.output.indexOf("$zigFile:2:")
		assertTrue(line1Index >= 0, "Expected AST diagnostic on line 1, got:\n${result.output}")
		assertTrue(line2Index > line1Index, "Expected line 1 AST diagnostic before line 2 parser error:\n${result.output}")
	}

	@Test
	fun `missing file reports error`() {
		val result = CheckSyntaxCommand().test(listOf("nonexistent.zon"))

		assertTrue(
			result.output.contains("does not exist", ignoreCase = true),
			"Should report file error, got: ${result.output}",
		)
	}
}