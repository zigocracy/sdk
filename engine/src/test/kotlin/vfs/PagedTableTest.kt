package com.zigocracy.sdk.engine.vfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PagedTableTest {
	@Test
	fun `empty table safely returns null for negative and out-of-bounds indices`() {
		val empty = PagedTable.empty<String>()
		assertNull(empty.get(-1))
		assertNull(empty.get(0))
		assertNull(empty.get(1024))
		assertNull(empty.get(100_000))
	}

	@Test
	fun `copy-on-write preserves old snapshots across page boundaries`() {
		val t0 = PagedTable.empty<String>()
		val t1 = t0.set(0, "zero").set(1023, "end-of-page-0")
		val t2 = t1.set(1024, "start-of-page-1").set(2048, "start-of-page-2").set(0, "updated-zero")

		assertNull(t0.get(0))

		assertEquals("zero", t1.get(0))
		assertEquals("end-of-page-0", t1.get(1023))
		assertNull(t1.get(1024))
		assertNull(t1.get(2048))

		assertEquals("updated-zero", t2.get(0))
		assertEquals("end-of-page-0", t2.get(1023))
		assertEquals("start-of-page-1", t2.get(1024))
		assertEquals("start-of-page-2", t2.get(2048))
	}

	@Test
	fun `clearing a slot isolates previous snapshots`() {
		val t1 = PagedTable.empty<String>().set(42, "value")
		val t2 = t1.set(42, null)

		assertEquals("value", t1.get(42))
		assertNull(t2.get(42))
	}
}