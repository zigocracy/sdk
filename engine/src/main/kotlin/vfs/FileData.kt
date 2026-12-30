package com.zigocracy.sdk.engine.vfs

/**
 * The contents of a file returned by [VfsSnapshot.read].
 *
 * Call [decodeUtf8] when you need UTF-8 text (for example, to parse source code) or [encodeUtf8]
 * when you need raw bytes (for example, for `@embedFile` or binary assets):
 *
 * ```kotlin
 * when (val decoded = data.decodeUtf8()) {
 *     is TextDecodeResult.Ok -> parse(decoded.text)
 *     TextDecodeResult.InvalidUtf8 -> reportInvalidEncoding()
 * }
 * ```
 *
 * Because `==` compares representations strictly ([Text] never equals [Bytes]), use
 * [contentEquals] to compare logical content regardless of form.
 */
sealed interface FileData {
	/**
	 * Decodes this content as strict UTF-8, preserving any leading BOM (`U+FEFF`).
	 *
	 * Returns the stored string without decoding when already [Text].
	 */
	fun decodeUtf8(): TextDecodeResult

	/**
	 * Encodes this content as strict UTF-8 [Bytes].
	 *
	 * Returns itself without copying when already [Bytes].
	 */
	fun encodeUtf8(): ByteEncodeResult

	/**
	 * Returns `true` if [other] has the same logical content, bridging [Text] and [Bytes] via
	 * strict UTF-8 when their representations differ.
	 *
	 * Returns `false` if a [Text] instance contains an unpaired UTF-16 surrogate and cannot be
	 * encoded as UTF-8.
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
	 * Immutable raw byte content.
	 *
	 * Both [copyOf] and [copyBytes] copy the backing array so callers cannot mutate stored bytes.
	 */
	class Bytes private constructor(private val rawBytes: ByteArray) : FileData {
		val size: Int get() = rawBytes.size

		internal val contentHash: ContentHash by lazy(LazyThreadSafetyMode.PUBLICATION) {
			ContentHash.of(rawBytes)
		}

		/**
		 * Returns the byte at [index].
		 *
		 * @throws IndexOutOfBoundsException if [index] is outside `0..<size`.
		 */
		fun byteAt(index: Int): Byte = rawBytes[index]

		/** Returns an independent copy of the stored bytes. */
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
			/** Creates a [Bytes] instance from a copy of [bytes]. */
			fun copyOf(bytes: ByteArray): Bytes = Bytes(bytes.copyOf())

			internal fun wrapTrusted(bytes: ByteArray): Bytes = Bytes(bytes)
		}
	}

	/** Text content backed by a Kotlin [String]. */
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

/** Result of [FileData.decodeUtf8]. */
sealed interface TextDecodeResult {
	@JvmInline
	value class Ok(val text: String) : TextDecodeResult

	/** The stored bytes are not valid UTF-8. */
	data object InvalidUtf8 : TextDecodeResult
}

/** Result of [FileData.encodeUtf8]. */
sealed interface ByteEncodeResult {
	@JvmInline
	value class Ok(val bytes: FileData.Bytes) : ByteEncodeResult

	/** The text contains an unpaired UTF-16 surrogate and cannot be encoded as UTF-8. */
	data object InvalidUtf16 : ByteEncodeResult
}