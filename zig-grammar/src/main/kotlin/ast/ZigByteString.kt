package com.zigocracy.sdk.zig.ast

/**
 * Immutable byte sequence decoded from a Zig string literal.
 *
 * Zig string literals hold raw bytes and may include arbitrary `\xNN` escapes that are not valid
 * UTF-8. Use [decodeUtf8OrNull] when a context expects UTF-8 text (such as `@import` paths or
 * library names), or index bytes directly via [get] and [indices] without copying.
 */
class ZigByteString private constructor(private val rawBytes: ByteArray) {
	val size: Int get() = rawBytes.size

	val isEmpty: Boolean get() = rawBytes.isEmpty()

	val isNotEmpty: Boolean get() = rawBytes.isNotEmpty()

	val indices: IntRange get() = rawBytes.indices

	operator fun get(index: Int): Byte = rawBytes[index]

	/** Returns a fresh defensive copy of the underlying bytes. */
	fun copyBytes(): ByteArray = rawBytes.copyOf()

	/** Decodes these bytes as strict UTF-8, or returns `null` if they contain invalid UTF-8. */
	fun decodeUtf8OrNull(): String? = try {
		rawBytes.decodeToString(throwOnInvalidSequence = true)
	} catch (_: CharacterCodingException) {
		null
	}

	override fun equals(other: Any?): Boolean =
		this === other || (other is ZigByteString && rawBytes.contentEquals(other.rawBytes))

	override fun hashCode(): Int = rawBytes.contentHashCode()

	override fun toString(): String = "ZigByteString(size=$size)"

	companion {
		/** Shared empty byte string returned for zero-length literals. */
		val EMPTY: ZigByteString = ZigByteString(ByteArray(0))

		/** Creates an immutable [ZigByteString] from a defensive copy of [bytes]. */
		fun copyOf(bytes: ByteArray): ZigByteString =
			if (bytes.isEmpty()) EMPTY else ZigByteString(bytes.copyOf())

		internal fun wrapTrusted(bytes: ByteArray): ZigByteString =
			if (bytes.isEmpty()) EMPTY else ZigByteString(bytes)
	}
}