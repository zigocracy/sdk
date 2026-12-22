package com.zigocracy.sdk.zig.ast

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ZigByteStringTest {

	@Test
	fun `compares byte contents for equality and hashing`() {
		val a = ZigByteString.copyOf(byteArrayOf(1, 2, 3))
		val b = ZigByteString.copyOf(byteArrayOf(1, 2, 3))
		val c = ZigByteString.copyOf(byteArrayOf(1, 2, 4))

		assertEquals(a, b)
		assertEquals(a.hashCode(), b.hashCode())
		assertNotEquals(a, c)
		assertEquals(3, a.size)
		assertFalse(a.isEmpty)
		assertTrue(a.isNotEmpty)
		assertEquals(0..2, a.indices)
		assertEquals(2.toByte(), a[1])
	}

	@Test
	fun `reuses shared EMPTY instance for zero-length byte strings`() {
		val fromCopy = ZigByteString.copyOf(byteArrayOf())
		val fromWrap = ZigByteString.wrapTrusted(byteArrayOf())

		assertSame(ZigByteString.EMPTY, fromCopy)
		assertSame(ZigByteString.EMPTY, fromWrap)
		assertTrue(ZigByteString.EMPTY.isEmpty)
		assertFalse(ZigByteString.EMPTY.isNotEmpty)
		assertEquals(0, ZigByteString.EMPTY.size)
		assertEquals(IntRange.EMPTY, ZigByteString.EMPTY.indices)
	}

	@Test
	fun `defensively copies bytes on copyOf and copyBytes`() {
		val source = byteArrayOf(10, 20)
		val str = ZigByteString.copyOf(source)
		source[0] = 99
		assertEquals(10.toByte(), str[0])

		val exported = str.copyBytes()
		exported[1] = 88
		assertEquals(20.toByte(), str[1])
		assertArrayEquals(byteArrayOf(10, 20), str.copyBytes())
	}

	@Test
	fun `decodes valid UTF-8 and returns null on invalid byte sequences`() {
		val valid = ZigByteString.copyOf("привет".encodeToByteArray())
		assertEquals("привет", valid.decodeUtf8OrNull())

		val nonUtf8 = ZigByteString.copyOf(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
		assertNull(nonUtf8.decodeUtf8OrNull())
	}

	@Test
	fun `formats toString safely without dumping raw byte contents`() {
		val controlChars = ZigByteString.copyOf(byteArrayOf(0x00, 0x07, 0xFF.toByte()))
		assertEquals("ZigByteString(size=3)", controlChars.toString())
		assertEquals("ZigByteString(size=0)", ZigByteString.EMPTY.toString())
	}

	@Test
	fun `throws on out-of-bounds index access`() {
		val str = ZigByteString.copyOf(byteArrayOf(42))
		assertThrows(IndexOutOfBoundsException::class.java) { str[-1] }
		assertThrows(IndexOutOfBoundsException::class.java) { str[1] }
		assertThrows(IndexOutOfBoundsException::class.java) { ZigByteString.EMPTY[0] }
	}
}