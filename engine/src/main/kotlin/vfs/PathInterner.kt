package com.zigocracy.sdk.engine.vfs

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe, append-only bijection between canonical [VfsPath] values and eternal [FileId] keys.
 *
 * Updates [idToPath] strictly before publishing into [pathToId] so any caller holding an interned
 * [FileId] immediately observes its reverse mapping without locking.
 */
internal class PathInterner {
	private val pathToId = ConcurrentHashMap<VfsPath, FileId>()
	private val lock = Any()
	private var nextRawId: Int = 0

	@Volatile
	private var idToPath: PagedTable<VfsPath> = PagedTable.empty()

	fun intern(path: VfsPath): FileId {
		pathToId[path]?.let { return it }

		synchronized(lock) {
			pathToId[path]?.let { return it }
			check(nextRawId != Int.MAX_VALUE) { "FileId space exhausted" }
			val id = FileId(nextRawId++)
			idToPath = idToPath.set(id.raw, path)
			pathToId[path] = id
			return id
		}
	}

	fun lookupId(path: VfsPath): FileId? = pathToId[path]

	fun pathOf(id: FileId): VfsPath? = idToPath.get(id.raw)
}