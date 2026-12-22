package com.zigocracy.sdk.engine.vfs

/**
 * Expected change frequency of a file, used to skip redundant validation of stable dependency
 * subgraphs.
 *
 * Ordered from most volatile ([Low]) to most stable ([High]).
 */
enum class Durability {
	/** Workspace source files edited frequently. */
	Low,

	/** Project manifests and build configuration such as `build.zig` or `build.zig.zon`. */
	Medium,

	/** Standard library files and immutable external package dependencies. */
	High,
}