package com.zigocracy.sdk.engine.vfs

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/**
 * Disk-reading boundary used by [Vfs] for [VfsPath.System] entries.
 *
 * Implementations must be thread-safe: [VfsSnapshot] invokes [read] concurrently across reader
 * threads without external synchronization.
 */
interface FileSystem {
	/**
	 * Reads [path] from disk and returns a [VfsReadResult].
	 *
	 * Report I/O failures as [VfsReadResult.IoError] instead of throwing [IOException].
	 */
	fun read(path: VfsPath.System): VfsReadResult
}

/**
 * [FileSystem] backed by the host OS via `java.nio.file`.
 *
 * File size is checked before reading bytes into memory. Files larger than [maxFileSizeBytes]
 * return [VfsReadResult.TooLarge].
 */
class OsFileSystem(
	val maxFileSizeBytes: Long = DEFAULT_MAX_FILE_SIZE_BYTES,
) : FileSystem {
	init {
		require(maxFileSizeBytes >= 0L) { "maxFileSizeBytes must be non-negative, got $maxFileSizeBytes" }
	}

	override fun read(path: VfsPath.System): VfsReadResult {
		val nioPath = try {
			toOsPath(path)
		} catch (e: InvalidPathException) {
			return VfsReadResult.IoError(IoErrorKind.ReadFailed, e.message ?: "Invalid OS path")
		}

		return try {
			val attrs = Files.readAttributes(nioPath, BasicFileAttributes::class.java)
			if (attrs.isDirectory) return VfsReadResult.IsDirectory

			val size = attrs.size()
			if (size > maxFileSizeBytes) return VfsReadResult.TooLarge(size, maxFileSizeBytes)

			val bytes = Files.readAllBytes(nioPath)
			VfsReadResult.Found(FileData.Bytes.wrapTrusted(bytes))
		} catch (_: NoSuchFileException) {
			VfsReadResult.NotFound
		} catch (e: AccessDeniedException) {
			VfsReadResult.IoError(IoErrorKind.PermissionDenied, e.message ?: "Access denied")
		} catch (e: IOException) {
			VfsReadResult.IoError(IoErrorKind.ReadFailed, e.message ?: "Failed to read file")
		}
	}

	companion {
		const val DEFAULT_MAX_FILE_SIZE_BYTES: Long = 16L * 1024L * 1024L

		internal fun toOsPath(path: VfsPath.System): Path = Path.of(path.raw)
	}
}