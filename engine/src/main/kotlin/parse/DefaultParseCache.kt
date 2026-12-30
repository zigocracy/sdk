package com.zigocracy.sdk.engine.parse

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.zigocracy.sdk.engine.vfs.ByteEncodeResult
import com.zigocracy.sdk.engine.vfs.ContentHash
import com.zigocracy.sdk.engine.vfs.DefaultVfsSnapshot
import com.zigocracy.sdk.engine.vfs.FileData
import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.TextDecodeResult
import com.zigocracy.sdk.engine.vfs.VfsId
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.engine.vfs.VfsSnapshot

/**
 * Default thread-safe [ParseCache] with bounded memory budgets for editor overlays and disk files.
 *
 * Identical disk-backed files are shared across snapshots and separate
 * [Vfs][com.zigocracy.sdk.engine.vfs.Vfs] instances. Active editor overlays are tracked separately
 * so repeated typing does not displace shared disk entries.
 *
 * @param maxOverlayBytes Approximate memory budget in bytes for active editor overlays.
 * @param maxDiskBytes Approximate memory budget in bytes for shared disk-backed files.
 * @throws IllegalArgumentException if [maxOverlayBytes] or [maxDiskBytes] is not positive.
 */
class DefaultParseCache(
	maxOverlayBytes: Long = DEFAULT_MAX_OVERLAY_BYTES,
	maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
) : ParseCache {
	init {
		require(maxOverlayBytes > 0L) { "maxOverlayBytes must be positive, got $maxOverlayBytes" }
		require(maxDiskBytes > 0L) { "maxDiskBytes must be positive, got $maxDiskBytes" }
	}

	// L1 (overlays): per-VFS Caffeine cache keyed by (VfsId, FileId, ParseMode) with reference
	// identity checks on String text, avoiding content hashing while the user types.
	// L2 (disk): process-wide Caffeine W-TinyLFU CAS keyed by (ContentHash, ParseMode), shared
	// across snapshots and Vfs instances (including unmodified open overlays matching disk bytes).
	// Both caches run maintenance inline (Runnable::run) to avoid background threads in CLI/tests.

	@JvmRecord
	private data class OverlayKey(val vfsId: VfsId, val fileId: FileId, val mode: ParseMode)

	private class OverlayCacheEntry(val text: String, val content: ParsedContent)

	@JvmRecord
	private data class DiskKey(val contentHash: ContentHash, val mode: ParseMode)

	private val overlayCache: Cache<OverlayKey, OverlayCacheEntry> = Caffeine.newBuilder()
		.maximumWeight(maxOverlayBytes)
		.weigher<OverlayKey, OverlayCacheEntry> { _, entry -> estimateBytes(entry.content) }
		.executor(Runnable::run)
		.build()

	private val diskCache: Cache<DiskKey, ParsedContent> = Caffeine.newBuilder()
		.maximumWeight(maxDiskBytes)
		.weigher<DiskKey, ParsedContent> { _, content -> estimateBytes(content) }
		.executor(Runnable::run)
		.build()

	override fun parseZig(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZig> =
		parseCached(snapshot, fileId, ParseMode.Zig, ::parseZig) { it as? ParsedZig }

	override fun parseZon(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZon> =
		parseCached(snapshot, fileId, ParseMode.Zon, ::parseZon) { it as? ParsedZon }

	override fun evictOverlay(vfsId: VfsId, fileId: FileId) {
		for (mode in ParseMode.entries) {
			overlayCache.invalidate(OverlayKey(vfsId, fileId, mode))
		}
	}

	override fun evictOverlays(vfsId: VfsId) {
		val matching = overlayCache.asMap().keys.filter { it.vfsId == vfsId }
		if (matching.isNotEmpty()) {
			overlayCache.invalidateAll(matching)
		}
	}

	override fun clear() {
		overlayCache.invalidateAll()
		diskCache.invalidateAll()
	}

	private inline fun <T : ParsedContent> parseCached(
		snapshot: VfsSnapshot,
		fileId: FileId,
		mode: ParseMode,
		crossinline parseText: (String) -> T,
		crossinline castOrNull: (ParsedContent) -> T?,
	): ParseResult<T> {
		if (snapshot.hasOverlay(fileId)) {
			val matchedDisk = (snapshot as? DefaultVfsSnapshot)?.overlayDiskBytes(fileId)
			if (matchedDisk != null) {
				return parseDiskBytes(matchedDisk, mode, parseText, castOrNull)
			}
			return parseOverlay(snapshot, fileId, mode, parseText, castOrNull)
		}

		return when (val readResult = snapshot.read(fileId)) {
			is VfsReadResult.Found -> when (val data = readResult.data) {
				is FileData.Bytes -> parseDiskBytes(data, mode, parseText, castOrNull)
				is FileData.Text -> when (val encoded = data.encodeUtf8()) {
					is ByteEncodeResult.Ok -> parseDiskBytes(encoded.bytes, mode, parseText, castOrNull)
					is ByteEncodeResult.InvalidUtf16 -> ParseResult.Ok(parseText(data.text))
				}
			}
			is VfsReadResult.NotFound -> {
				overlayCache.invalidate(OverlayKey(snapshot.vfsId, fileId, mode))
				ParseResult.NotFound
			}
			is VfsReadResult.IsDirectory -> {
				overlayCache.invalidate(OverlayKey(snapshot.vfsId, fileId, mode))
				ParseResult.IsDirectory
			}
			is VfsReadResult.TooLarge -> {
				overlayCache.invalidate(OverlayKey(snapshot.vfsId, fileId, mode))
				ParseResult.TooLarge(readResult.sizeBytes, readResult.maxBytes)
			}
			is VfsReadResult.IoError -> {
				overlayCache.invalidate(OverlayKey(snapshot.vfsId, fileId, mode))
				ParseResult.IoError(readResult.kind, readResult.message)
			}
		}
	}

	private inline fun <T : ParsedContent> parseDiskBytes(
		bytes: FileData.Bytes,
		mode: ParseMode,
		crossinline parseText: (String) -> T,
		crossinline castOrNull: (ParsedContent) -> T?,
	): ParseResult<T> {
		val key = DiskKey(bytes.contentHash, mode)
		diskCache.getIfPresent(key)?.let(castOrNull)?.let { return ParseResult.Ok(it) }

		val text = when (val decoded = bytes.decodeUtf8()) {
			is TextDecodeResult.Ok -> decoded.text
			is TextDecodeResult.InvalidUtf8 -> return ParseResult.InvalidUtf8
		}

		val loaded = diskCache.get(key) { parseText(text) }
		val typed = castOrNull(loaded) ?: parseText(text)
		return ParseResult.Ok(typed)
	}

	private inline fun <T : ParsedContent> parseOverlay(
		snapshot: VfsSnapshot,
		fileId: FileId,
		mode: ParseMode,
		crossinline parseText: (String) -> T,
		crossinline castOrNull: (ParsedContent) -> T?,
	): ParseResult<T> {
		val key = OverlayKey(snapshot.vfsId, fileId, mode)
		val data = when (val readResult = snapshot.read(fileId)) {
			is VfsReadResult.Found -> readResult.data
			is VfsReadResult.NotFound -> {
				overlayCache.invalidate(key)
				return ParseResult.NotFound
			}
			is VfsReadResult.IsDirectory -> {
				overlayCache.invalidate(key)
				return ParseResult.IsDirectory
			}
			is VfsReadResult.TooLarge -> {
				overlayCache.invalidate(key)
				return ParseResult.TooLarge(readResult.sizeBytes, readResult.maxBytes)
			}
			is VfsReadResult.IoError -> {
				overlayCache.invalidate(key)
				return ParseResult.IoError(readResult.kind, readResult.message)
			}
		}

		val text = when (val decoded = data.decodeUtf8()) {
			is TextDecodeResult.Ok -> decoded.text
			is TextDecodeResult.InvalidUtf8 -> {
				overlayCache.invalidate(key)
				return ParseResult.InvalidUtf8
			}
		}

		// Lock-free fast path on hits to avoid write-lock contention on virtual threads.
		val existing = overlayCache.getIfPresent(key)
		if (existing != null && existing.text === text) {
			castOrNull(existing.content)?.let { return ParseResult.Ok(it) }
		}

		val computed = overlayCache.asMap().compute(key) { _, current ->
			val currentTyped = current?.let { castOrNull(it.content) }
			when {
				current != null && currentTyped != null && current.text === text -> current
				currentTyped != null && currentTyped.text == text -> OverlayCacheEntry(text, currentTyped)
				else -> OverlayCacheEntry(text, parseText(text))
			}
		}
		val typed = computed?.let { castOrNull(it.content) } ?: parseText(text)
		return ParseResult.Ok(typed)
	}

	companion {
		/** Default approximate memory budget in bytes for active editor overlays. */
		const val DEFAULT_MAX_OVERLAY_BYTES: Long = 16_000_000L

		/** Default approximate memory budget in bytes for shared disk-backed files. */
		const val DEFAULT_MAX_DISK_BYTES: Long = 64_000_000L

		// Conservative estimate accounting for decoded text, syntax events, and lazily built
		// LineMap/AST structures whose heap cost is incurred after Caffeine weighs the entry.
		private fun estimateBytes(content: ParsedContent): Int {
			val estimate = content.text.length.toLong() + content.stream.events.size.toLong() * 48L
			return estimate.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
		}
	}
}