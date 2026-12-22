package com.zigocracy.sdk.lsp.server

import com.zigocracy.sdk.engine.vfs.VfsPath
import java.util.HexFormat

/**
 * Translates LSP document URIs into canonical [VfsPath] values.
 *
 * `file://` URIs map to [VfsPath.System]; non-file schemes such as `untitled:` or `git:` map into
 * isolated [VfsPath.Virtual] namespaces using UTF-8 percent-encoding so unsaved and diff buffers
 * never collide with disk paths.
 */
internal object LspUriMapper {
	private val hex = HexFormat.of()

	fun toVfsPath(uri: String): VfsPath? {
		if (uri.isEmpty()) return null
		if (uri.startsWith("file://", ignoreCase = true)) {
			return VfsPath.System.fromUri(uri)
		}

		val prefix = if (uri.startsWith("untitled:", ignoreCase = true)) "/__untitled/" else "/__uri/"
		val encoded = encodeOpaqueSegment(uri)
		return VfsPath.Virtual.parse("$prefix$encoded")
	}

	private fun encodeOpaqueSegment(uri: String): String = buildString(uri.length) {
		for (byte in uri.encodeToByteArray()) {
			val code = byte.toInt() and 0xFF
			val isSafe = (code in 'a'.code..'z'.code) ||
				(code in 'A'.code..'Z'.code) ||
				(code in '0'.code..'9'.code) ||
				code == '.'.code || code == '-'.code || code == '_'.code
			if (isSafe) {
				append(code.toChar())
			} else {
				append('%')
				append(hex.toHexDigits(byte))
			}
		}
	}
}