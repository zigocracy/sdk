package com.zigocracy.sdk.engine.vfs

/**
 * Result of strictly decoding a [FileData] payload as UTF-8.
 */
sealed interface TextDecodeResult {
	@JvmInline
	value class Ok(val text: String) : TextDecodeResult

	data object InvalidUtf8 : TextDecodeResult
}

/**
 * Result of strictly encoding a [FileData] payload as UTF-8 bytes.
 */
sealed interface ByteEncodeResult {
	@JvmInline
	value class Ok(val bytes: FileData.Bytes) : ByteEncodeResult

	data object InvalidUtf16 : ByteEncodeResult
}

/**
 * Immutable file payload stored in its native arrival representation to avoid keeping duplicate
 * `ByteArray` and `String` copies in the JVM heap.
 *
 * Disk files arrive as [Bytes]; editor overlays arrive as [Text].
 */
sealed interface FileData {
	/**
	 * Decodes the payload as strict UTF-8 without stripping a leading BOM (`U+FEFF`).
	 */
	fun decodeUtf8(): TextDecodeResult

	/**
	 * Encodes the payload as strict UTF-8 bytes.
	 */
	fun encodeUtf8(): ByteEncodeResult

	/**
	 * Compares two payloads by content, bridging [Text] and [Bytes] via strict UTF-8 encoding
	 * when comparing across representations.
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
	 * Raw byte payload read from storage.
	 */
	class Bytes private constructor(private val rawBytes: ByteArray) : FileData {
		val size: Int get() = rawBytes.size

		fun byteAt(index: Int): Byte = rawBytes[index]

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
			fun copyOf(bytes: ByteArray): Bytes = Bytes(bytes.copyOf())

			internal fun wrapTrusted(bytes: ByteArray): Bytes = Bytes(bytes)
		}
	}

	/**
	 * UTF-16 text payload supplied by an in-memory overlay (such as an LSP buffer).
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