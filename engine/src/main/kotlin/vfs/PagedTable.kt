package com.zigocracy.sdk.engine.vfs

/**
 * Immutable copy-on-write table indexed by dense non-negative integer IDs (such as [FileId.raw]).
 *
 * Stores entries in fixed-size 1024-slot pages so reads are O(1) array lookups without hashing
 * or boxing, and point updates copy only the root page directory plus one affected page.
 */
internal class PagedTable<T : Any> private constructor(
	private val pages: Array<Array<Any?>?>,
) {
	@Suppress("UNCHECKED_CAST")
	fun get(index: Int): T? {
		if (index < 0) return null
		val pageIndex = index ushr PAGE_SHIFT
		if (pageIndex >= pages.size) return null
		val page = pages[pageIndex] ?: return null
		return page[index and PAGE_MASK] as T?
	}

	fun set(index: Int, value: T?): PagedTable<T> {
		require(index >= 0) { "Index must be non-negative, got $index" }
		val pageIndex = index ushr PAGE_SHIFT
		val slotIndex = index and PAGE_MASK

		if (value == null) {
			if (pageIndex >= pages.size) return this
			val existingPage = pages[pageIndex] ?: return this
			if (existingPage[slotIndex] == null) return this

			val newPages = pages.copyOf()
			val newPage = existingPage.copyOf()
			newPage[slotIndex] = null
			newPages[pageIndex] = newPage
			return PagedTable(newPages)
		}

		val newPages = if (pageIndex >= pages.size) {
			pages.copyOf(pageIndex + 1)
		} else {
			pages.copyOf()
		}
		val existingPage = newPages[pageIndex]
		val newPage = existingPage?.copyOf() ?: arrayOfNulls(PAGE_SIZE)
		newPage[slotIndex] = value
		newPages[pageIndex] = newPage
		return PagedTable(newPages)
	}

	companion {
		internal const val PAGE_SHIFT = 10
		internal const val PAGE_SIZE = 1 shl PAGE_SHIFT
		internal const val PAGE_MASK = PAGE_SIZE - 1

		private val EMPTY = PagedTable<Any>(emptyArray())

		@Suppress("UNCHECKED_CAST")
		fun <T : Any> empty(): PagedTable<T> = EMPTY as PagedTable<T>
	}
}