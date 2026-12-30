package com.zigocracy.sdk.engine.parse

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.zigocracy.sdk.engine.vfs.FileData
import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.TextDecodeResult
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.engine.vfs.VfsSnapshot
import java.lang.ref.WeakReference
import java.util.concurrent.Executor

/**
 * Weight-bounded [ParseCache] implementation that retains frequently queried files during scans
 * over large dependency trees such as the Zig standard library.
 *
 * Each entry's weight is `content.text.length + 16 * content.stream.events.size`, approximating
 * the memory footprint of its decoded text and syntax events.
 *
 * @param maxWeight Maximum combined entry weight retained by the cache.
 * @param maintenanceExecutor Executor used for eviction maintenance. Defaults to same-thread
 *   execution (`Executor(Runnable::run)`), avoiding background threads in CLI tools and tests.
 */
class DefaultParseCache(
	maxWeight: Long = DEFAULT_MAX_WEIGHT,
	maintenanceExecutor: Executor = Executor(Runnable::run),
) : ParseCache {
	init {
		require(maxWeight > 0L) { "maxWeight must be positive, got $maxWeight" }
	}

	@JvmRecord
	private data class CacheKey(val fileId: FileId, val mode: ParseMode)

	private class CacheEntry(
		val identityRef: WeakReference<Any>,
		val content: ParsedContent,
	)

	private val cache: Cache<CacheKey, CacheEntry> = Caffeine.newBuilder()
		.maximumWeight(maxWeight)
		.weigher<CacheKey, CacheEntry> { _, entry -> computeWeight(entry.content) }
		.executor(maintenanceExecutor)
		.build()

	override fun parseZig(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZig> =
		parseCached(snapshot, fileId, ParseMode.Zig, ::parseZig) { it as? ParsedZig }

	override fun parseZon(snapshot: VfsSnapshot, fileId: FileId): ParseResult<ParsedZon> =
		parseCached(snapshot, fileId, ParseMode.Zon, ::parseZon) { it as? ParsedZon }

	override fun evict(fileId: FileId) {
		for (mode in ParseMode.entries) {
			cache.invalidate(CacheKey(fileId, mode))
		}
	}

	override fun clear() {
		cache.invalidateAll()
	}

	internal fun cleanUp() {
		cache.cleanUp()
	}

	internal fun estimatedSize(): Long = cache.estimatedSize()

	private inline fun <T : ParsedContent> parseCached(
		snapshot: VfsSnapshot,
		fileId: FileId,
		mode: ParseMode,
		parseText: (String) -> T,
		castOrNull: (ParsedContent) -> T?,
	): ParseResult<T> {
		val key = CacheKey(fileId, mode)
		return when (val readResult = snapshot.read(fileId)) {
			is VfsReadResult.Found -> parseFound(key, readResult.data, parseText, castOrNull)
			is VfsReadResult.NotFound -> {
				cache.invalidate(key)
				ParseResult.NotFound
			}
			is VfsReadResult.IsDirectory -> {
				cache.invalidate(key)
				ParseResult.IsDirectory
			}
			is VfsReadResult.TooLarge -> {
				cache.invalidate(key)
				ParseResult.TooLarge(readResult.sizeBytes, readResult.maxBytes)
			}
			is VfsReadResult.IoError -> {
				cache.invalidate(key)
				ParseResult.IoError(readResult.kind, readResult.message)
			}
		}
	}

	private inline fun <T : ParsedContent> parseFound(
		key: CacheKey,
		data: FileData,
		parseText: (String) -> T,
		castOrNull: (ParsedContent) -> T?,
	): ParseResult<T> {
		val token = identityToken(data)
		val existing = cache.getIfPresent(key)
		val existingTyped = existing?.let { castOrNull(it.content) }
		if (existing != null && existingTyped != null) {
			if (existing.identityRef.get() === token) {
				return ParseResult.Ok(existingTyped)
			}
			if (matchesExistingText(existingTyped.text, data)) {
				cache.put(key, CacheEntry(WeakReference(token), existingTyped))
				return ParseResult.Ok(existingTyped)
			}
		}

		val text = when (val decoded = data.decodeUtf8()) {
			is TextDecodeResult.Ok -> decoded.text
			is TextDecodeResult.InvalidUtf8 -> {
				cache.invalidate(key)
				return ParseResult.InvalidUtf8
			}
		}

		val parsed = parseText(text)
		cache.put(key, CacheEntry(WeakReference(token), parsed))
		return ParseResult.Ok(parsed)
	}

	// FileData.Text is a @JvmInline value class; identity checks must target its underlying
	// String reference rather than a freshly boxed FileData wrapper.
	private fun identityToken(data: FileData): Any = when (data) {
		is FileData.Bytes -> data
		is FileData.Text -> data.text
	}

	// Bridges representation transitions (didOpen without edits: Bytes -> Text; didSave + didClose:
	// Text -> Bytes) without re-parsing unchanged source text.
	private fun matchesExistingText(cachedText: String, data: FileData): Boolean = when (data) {
		is FileData.Text -> cachedText == data.text
		is FileData.Bytes -> FileData.Text(cachedText).contentEquals(data)
	}

	companion {
		/**
		 * Default weight ceiling (`content.text.length + 16 * content.stream.events.size`), roughly
		 * enough to retain several thousand typical Zig source files including the standard library.
		 */
		const val DEFAULT_MAX_WEIGHT: Long = 64_000_000L

		internal fun computeWeight(content: ParsedContent): Int {
			val estimate = content.text.length.toLong() + content.stream.events.size.toLong() * 16L
			return estimate.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
		}
	}
}