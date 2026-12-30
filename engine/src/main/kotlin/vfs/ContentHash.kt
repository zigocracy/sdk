package com.zigocracy.sdk.engine.vfs

import java.security.MessageDigest

/**
 * SHA-256 digest of a file's raw bytes, used to identify identical content across [Vfs]
 * instances without comparing full payloads.
 *
 * Computed over raw bytes (before text decoding) so files differing only in line endings
 * (`CRLF` vs `LF`) or a leading UTF-8 BOM produce distinct digests.
 */
internal class ContentHash private constructor(private val digest: ByteArray) {
	fun toHexString(): String = digest.toHexString()

	override fun equals(other: Any?): Boolean =
		this === other || (other is ContentHash && digest.contentEquals(other.digest))

	// First 4 bytes of SHA-256 are already uniformly distributed.
	override fun hashCode(): Int =
		((digest[0].toInt() and 0xFF) shl 24) or
			((digest[1].toInt() and 0xFF) shl 16) or
			((digest[2].toInt() and 0xFF) shl 8) or
			(digest[3].toInt() and 0xFF)

	override fun toString(): String = "ContentHash(${toHexString()})"

	companion {
		fun of(bytes: ByteArray): ContentHash =
			ContentHash(MessageDigest.getInstance("SHA-256").digest(bytes))
	}
}