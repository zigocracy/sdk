package com.zigocracy.sdk.zig

/**
 * Target Zig language version.
 *
 * Values are ordered chronologically so callers can compare versions directly
 * (`version >= ZigVersion.Dev`).
 */
enum class ZigVersion(val label: String) {
	V0_17("0.17"),
	Dev("0.18-dev"),
	;

	override fun toString(): String = label

	companion {
		/** Latest stable Zig release. */
		val LATEST_STABLE: ZigVersion = V0_17
	}
}