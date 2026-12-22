package com.zigocracy.sdk.engine.parse

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.zigocracy.sdk.engine.vfs.FileData
import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.TextDecodeResult
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.engine.vfs.VfsReadResult
import com.zigocracy.sdk.engine.vfs.VfsSnapshot
import java.lang.ref.WeakReference
import java.util.concurrent.Executor

/**
 * Weight-bounded [ParseCache] implementation that retains frequently queried files during one-off
 * scans over large dependency trees such as the Zig standard library.
 *
 * Each entry's weight is `sourceFile.width + 16 * stream.events.size`, approximating the memory
 * footprint of its decoded text and syntax events.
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
		val parsed: ParsedFile,
	)

	private val cache: Cache<CacheKey, CacheEntry> = Caffeine.newBuilder()
		.maximumWeight(maxWeight)
		.weigher<CacheKey, CacheEntry> { _, entry -> computeWeight(entry.parsed) }
		.executor(maintenanceExecutor)
		.build()

	override fun parse(snapshot: VfsSnapshot, fileId: FileId, mode: ParseMode): ParseResult {
		val key = CacheKey(fileId, mode)
		val path = snapshot.pathOf(fileId)
		if (path == null) {
			cache.invalidate(key)
			return ParseResult.NotFound
		}

		return when (val readResult = snapshot.read(fileId)) {
			is VfsReadResult.Found -> parseFound(key, fileId, path, mode, readResult.data)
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

	private fun parseFound(
		key: CacheKey,
		fileId: FileId,
		path: VfsPath,
		mode: ParseMode,
		data: FileData,
	): ParseResult {
		val token = identityToken(data)
		val existing = cache.getIfPresent(key)
		if (existing != null) {
			if (existing.identityRef.get() === token) {
				return ParseResult.Parsed(existing.parsed)
			}
			if (matchesExistingText(existing.parsed.sourceFile.text, data)) {
				cache.put(key, CacheEntry(WeakReference(token), existing.parsed))
				return ParseResult.Parsed(existing.parsed)
			}
		}

		val text = when (val decoded = data.decodeUtf8()) {
			is TextDecodeResult.Ok -> decoded.text
			is TextDecodeResult.InvalidUtf8 -> {
				cache.invalidate(key)
				return ParseResult.InvalidUtf8
			}
		}

		val parsed = ParsedFile.parseText(fileId, path, text, mode)
		cache.put(key, CacheEntry(WeakReference(token), parsed))
		return ParseResult.Parsed(parsed)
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
		 * Default weight ceiling (`sourceFile.width + 16 * stream.events.size`), roughly enough
		 * to retain several thousand typical Zig source files including the standard library.
		 */
		const val DEFAULT_MAX_WEIGHT: Long = 64_000_000L

		internal fun computeWeight(parsed: ParsedFile): Int {
			val estimate = parsed.sourceFile.width.toLong() + parsed.stream.events.size.toLong() * 16L
			return estimate.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
		}
	}
}