package com.zigocracy.sdk.engine.vfs

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class FileDataTest {
	@Test
	fun `Bytes decodes valid UTF-8 with Cyrillic and preserves leading BOM`() {
		val raw = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
			"const s = \"привет\";".encodeToByteArray()
		val data = FileData.Bytes.copyOf(raw)

		val ok = assertInstanceOf<TextDecodeResult.Ok>(data.decodeUtf8())
		assertTrue(ok.text.startsWith("\uFEFF"))
		assertEquals("\uFEFFconst s = \"привет\";", ok.text)
	}

	@Test
	fun `Bytes rejects invalid UTF-8 sequences instead of substituting replacement char`() {
		val invalid = FileData.Bytes.copyOf(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
		assertEquals(TextDecodeResult.InvalidUtf8, invalid.decodeUtf8())
	}

	@Test
	fun `Text rejects unpaired UTF-16 surrogates when encoding to UTF-8`() {
		val unpaired = FileData.Text("bad\uD800surrogate")
		assertEquals(ByteEncodeResult.InvalidUtf16, unpaired.encodeUtf8())
	}

	@Test
	fun `Bytes is immutable and compares by value`() {
		val source = byteArrayOf(1, 2, 3)
		val a = FileData.Bytes.copyOf(source)
		source[0] = 99

		assertEquals(1.toByte(), a.byteAt(0))
		val exported = a.copyBytes()
		exported[1] = 88
		assertEquals(2.toByte(), a.byteAt(1))

		val b = FileData.Bytes.copyOf(byteArrayOf(1, 2, 3))
		assertEquals(a, b)
		assertEquals(a.hashCode(), b.hashCode())
		assertEquals(VfsReadResult.Found(a), VfsReadResult.Found(b))
	}

	@Test
	fun `contentEquals bridges Text and Bytes via UTF-8`() {
		val text = FileData.Text("pub fn main() void {}")
		val bytes = FileData.Bytes.copyOf("pub fn main() void {}".encodeToByteArray())
		val otherBytes = FileData.Bytes.copyOf("pub fn main() !void {}".encodeToByteArray())

		assertTrue(text.contentEquals(bytes))
		assertTrue(bytes.contentEquals(text))
		assertFalse(text.contentEquals(otherBytes))

		val encoded = assertInstanceOf<ByteEncodeResult.Ok>(text.encodeUtf8())
		assertArrayEquals(bytes.copyBytes(), encoded.bytes.copyBytes())

		val zeroCopy = assertInstanceOf<ByteEncodeResult.Ok>(bytes.encodeUtf8())
		assertTrue(zeroCopy.bytes === bytes)
	}

	@Test
	fun `Bytes contentHash computes SHA-256 lazily and distinguishes CRLF and BOM`() {
		val empty = FileData.Bytes.copyOf(ByteArray(0))
		assertEquals(
			"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
			empty.contentHash.toHexString(),
		)
		assertSame(empty.contentHash, empty.contentHash)

		val lf = FileData.Bytes.copyOf("const a = 1;\n".encodeToByteArray())
		val lfCopy = FileData.Bytes.copyOf("const a = 1;\n".encodeToByteArray())
		val crlf = FileData.Bytes.copyOf("const a = 1;\r\n".encodeToByteArray())
		val bomLf = FileData.Bytes.copyOf(
			byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "const a = 1;\n".encodeToByteArray(),
		)

		assertEquals(lf.contentHash, lfCopy.contentHash)
		assertEquals(lf.contentHash.hashCode(), lfCopy.contentHash.hashCode())
		assertNotEquals(lf.contentHash, crlf.contentHash)
		assertNotEquals(lf.contentHash, bomLf.contentHash)
	}
}