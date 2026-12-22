package com.zigocracy.sdk.engine.vfs

/**
 * Expected change frequency of a workspace path, ordered from most volatile ([Low]) to most
 * stable ([High]).
 *
 * Revisions cascade downward across durability tiers: a [High] change advances [High], [Medium],
 * and [Low]; a [Medium] change advances [Medium] and [Low]; a [Low] change advances only [Low].
 * Assign tiers to directory subtrees via [DurabilityRule]s so stable dependency subgraphs stay
 * valid while you edit volatile workspace files.
 *
 * @see VfsSnapshot.lastChangedAt
 */
enum class Durability {
	/** Workspace source files edited frequently. */
	Low,

	/** Project manifests and build configuration such as `build.zig` or `build.zig.zon`. */
	Medium,

	/** Standard library files and immutable external package dependencies. */
	High,
}