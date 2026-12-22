package com.zigocracy.sdk.lsp.server

import com.zigocracy.sdk.engine.vfs.VfsPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

class LspUriMapperTest {
	@Test
	fun `maps file URIs to VfsPath System and non-file URIs to UTF-8 percent-encoded Virtual paths`() {
		val system = assertInstanceOf<VfsPath.System>(LspUriMapper.toVfsPath("file:///c%3A/proj/main.zig"))
		assertEquals("c:/proj/main.zig", system.raw)

		val untitled = assertInstanceOf<VfsPath.Virtual>(LspUriMapper.toVfsPath("untitled:Untitled-1"))
		assertEquals("/__untitled/untitled%3aUntitled-1", untitled.raw)

		val emojiUri = assertInstanceOf<VfsPath.Virtual>(LspUriMapper.toVfsPath("untitled:🚀.zig"))
		assertTrue(emojiUri.raw.contains("%f0%9f%9a%80"))

		val gitDiff = assertInstanceOf<VfsPath.Virtual>(LspUriMapper.toVfsPath("git:/c:/proj/main.zig?ref=HEAD"))
		assertNotEquals(untitled, gitDiff)

		assertNull(LspUriMapper.toVfsPath(""))
		assertNull(LspUriMapper.toVfsPath("file:///c%3Afoo.zig"))
	}
}