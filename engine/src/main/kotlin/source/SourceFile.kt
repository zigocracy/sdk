package com.zigocracy.sdk.engine.source

import com.zigocracy.sdk.engine.vfs.FileId
import com.zigocracy.sdk.engine.vfs.VfsPath
import com.zigocracy.sdk.zig.text.CodeUnits
import com.zigocracy.sdk.zig.text.LineMap

/**
 * In-memory source text of a workspace file, paired with its VFS identity ([fileId], [path])
 * and a lazy [LineMap] for [CodeUnits] offset lookups.
 */
class SourceFile(
	val fileId: FileId,
	val path: VfsPath,
	val text: String,
) {
	/** Total length of [text] in [CodeUnits]. */
	val width: CodeUnits get() = text.length

	/** Line-start index for translating [CodeUnits] offsets into 1-based line and column coordinates. */
	val lineMap: LineMap by lazy(LazyThreadSafetyMode.PUBLICATION) { LineMap.buildFor(text) }

	/**
	 * Extracts the slice starting at [start] with length [width] in [CodeUnits].
	 *
	 * @throws IllegalArgumentException if `[start, start + width)` falls outside `[0, this.width]`.
	 */
	fun getTextSlice(start: CodeUnits, width: CodeUnits): String {
		require(start >= 0 && width >= 0 && start + width <= text.length) {
			"Invalid slice boundaries. Got start: $start, width: $width, but file max width is ${text.length}."
		}
		return text.substring(start, start + width)
	}

	companion {
		/**
		 * Builds a standalone virtual [SourceFile] backed by [text].
		 *
		 * The returned file uses a placeholder `FileId(0)` that does not belong to any
		 * [Vfs][com.zigocracy.sdk.engine.vfs.Vfs]. Use this helper in standalone tests or
		 * formatters where no [VfsSnapshot][com.zigocracy.sdk.engine.vfs.VfsSnapshot] is involved.
		 *
		 * @throws IllegalArgumentException if [path] is not a valid absolute virtual path.
		 */
		fun fromVirtualText(text: String, path: String = "/test.zig"): SourceFile {
			val virtualPath = requireNotNull(VfsPath.Virtual.parse(path)) {
				"Invalid virtual path: $path"
			}
			return SourceFile(FileId(0), virtualPath, text)
		}
	}
}