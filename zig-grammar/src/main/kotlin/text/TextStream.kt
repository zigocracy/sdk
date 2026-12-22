package com.zigocracy.sdk.zig.text

/**
 * A mutable text stream that tracks and advances the current reading position.
 */
interface TextStream : TextReader {
	/**
	 * The current absolute offset from the beginning of the text.
	 */
	val textCursor: CodeUnits

	/**
	 * Reads the character at the given absolute [offset] from the beginning of the text, or
	 * returns `null` if [offset] is out of bounds.
	 */
	fun charAt(offset: CodeUnits): Char?

	/**
	 * Advances the reading position strictly monotonically forward by the specified width.
	 *
	 * The width must be positive to ensure the stream cannot stall or move backward.
	 *
	 * @param width The number of code units to consume.
	 */
	fun advance(width: CodeUnits)
}