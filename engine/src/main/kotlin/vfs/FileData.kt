package com.zigocracy.sdk.engine.vfs

/**
 * Outcome of strictly decoding [FileData] as UTF-8.
 */
sealed interface TextDecodeResult {
	/** Valid UTF-8 text. */
	@JvmInline
	value class Ok(val text: String) : TextDecodeResult

	/** The underlying bytes contain an invalid UTF-8 byte sequence. */
	data object InvalidUtf8 : TextDecodeResult
}

/**
 * Outcome of strictly encoding [FileData] as UTF-8 bytes.
 */
sealed interface ByteEncodeResult {
	/** Valid UTF-8 bytes. */
	@JvmInline
	value class Ok(val bytes: FileData.Bytes) : ByteEncodeResult

	/** The underlying text contains an unpaired UTF-16 surrogate. */
	data object InvalidUtf16 : ByteEncodeResult
}

/**
 * Immutable file content stored in the form it arrived in: [Bytes] from [FileSystem] reads and
 * [Text] from in-memory overlays.
 *
 * Convert between representations on demand via [decodeUtf8] and [encodeUtf8].
 */
sealed interface FileData {
	/**
	 * Decodes this content as strict UTF-8, preserving any leading BOM (`U+FEFF`).
	 */
	fun decodeUtf8(): TextDecodeResult

	/**
	 * Encodes this content as strict UTF-8 bytes.
	 */
	fun encodeUtf8(): ByteEncodeResult

	/**
	 * Compares two payloads by content, bridging [Text] and [Bytes] via strict UTF-8 encoding
	 * when their representations differ.
	 */
	fun contentEquals(other: FileData): Boolean = when (this) {
		is Text -> when (other) {
			is Text -> text == other.text
			is Bytes -> when (val encoded = encodeUtf8()) {
				is ByteEncodeResult.Ok -> other == encoded.bytes
				is ByteEncodeResult.InvalidUtf16 -> false
			}
		}
		is Bytes -> when (other) {
			is Bytes -> this == other
			is Text -> other.contentEquals(this)
		}
	}

	/**
	 * Immutable raw byte content read from [FileSystem].
	 *
	 * Defensive copies on construction ([copyOf]) and export ([copyBytes]) guarantee that callers
	 * cannot mutate cached snapshot bytes. Equality and hashing compare byte contents.
	 */
	class Bytes private constructor(private val rawBytes: ByteArray) : FileData {
		/** Number of bytes in this payload. */
		val size: Int get() = rawBytes.size

		/** Returns the byte at [index] without copying the backing array. */
		fun byteAt(index: Int): Byte = rawBytes[index]

		/** Returns a fresh defensive copy of the backing byte array. */
		fun copyBytes(): ByteArray = rawBytes.copyOf()

		override fun decodeUtf8(): TextDecodeResult = try {
			TextDecodeResult.Ok(rawBytes.decodeToString(throwOnInvalidSequence = true))
		} catch (_: CharacterCodingException) {
			TextDecodeResult.InvalidUtf8
		}

		override fun encodeUtf8(): ByteEncodeResult = ByteEncodeResult.Ok(this)

		override fun equals(other: Any?): Boolean =
			this === other || (other is Bytes && rawBytes.size == other.rawBytes.size && rawBytes.contentEquals(other.rawBytes))

		override fun hashCode(): Int = rawBytes.contentHashCode()

		override fun toString(): String = "FileData.Bytes(size=$size)"

		companion {
			/** Creates an immutable [Bytes] instance from a defensive copy of [bytes]. */
			fun copyOf(bytes: ByteArray): Bytes = Bytes(bytes.copyOf())

			internal fun wrapTrusted(bytes: ByteArray): Bytes = Bytes(bytes)
		}
	}

	/**
	 * Text content supplied by an in-memory overlay.
	 *
	 * Calling [encodeUtf8] returns [ByteEncodeResult.InvalidUtf16] if [text] contains an unpaired
	 * UTF-16 surrogate.
	 */
	@JvmInline
	value class Text(val text: String) : FileData {
		override fun decodeUtf8(): TextDecodeResult = TextDecodeResult.Ok(text)

		override fun encodeUtf8(): ByteEncodeResult = try {
			ByteEncodeResult.Ok(Bytes.wrapTrusted(text.encodeToByteArray(throwOnInvalidSequence = true)))
		} catch (_: CharacterCodingException) {
			ByteEncodeResult.InvalidUtf16
		}

		override fun toString(): String = "FileData.Text(length=${text.length})"
	}
}