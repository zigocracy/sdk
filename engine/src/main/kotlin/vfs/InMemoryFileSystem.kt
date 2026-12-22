package com.zigocracy.sdk.engine.vfs

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory [FileSystem] fake for deterministic testing across modules.
 *
 * Missing paths return [VfsReadResult.NotFound].
 */
class InMemoryFileSystem : FileSystem {
	private val entries = ConcurrentHashMap<VfsPath.System, VfsReadResult>()

	fun putBytes(path: VfsPath.System, bytes: ByteArray) {
		entries[path] = VfsReadResult.Found(FileData.Bytes.copyOf(bytes))
	}

	fun putText(path: VfsPath.System, text: String) {
		entries[path] = VfsReadResult.Found(
			FileData.Bytes.wrapTrusted(text.encodeToByteArray(throwOnInvalidSequence = true))
		)
	}

	fun putDirectory(path: VfsPath.System) {
		entries[path] = VfsReadResult.IsDirectory
	}

	fun putResult(path: VfsPath.System, result: VfsReadResult) {
		entries[path] = result
	}

	fun remove(path: VfsPath.System) {
		entries.remove(path)
	}

	override fun read(path: VfsPath.System): VfsReadResult = entries[path] ?: VfsReadResult.NotFound
}