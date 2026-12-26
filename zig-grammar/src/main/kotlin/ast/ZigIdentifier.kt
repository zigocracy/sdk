package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * An identifier in Zig grammar positions that accept either a real name ([ZigName]) or the
 * placeholder `_` ([ZigBlank]).
 *
 * AST nodes use [ZigIdentifier] where `_` is legal (function parameters, struct fields, capture
 * payloads, and inline assembly operands), and [ZigName] where Zig requires a real name (function
 * and variable declarations, labels, and member accesses).
 */
sealed interface ZigIdentifier : ZigNode

/**
 * A named Zig identifier, written either plain (`foo`) or quoted (`@"foo bar"`).
 *
 * [text] holds the decoded name without surrounding `@"..."` quotes. [isQuoted] distinguishes
 * quoted identifiers from unquoted primitives and built-in values such as `u32`, `true`, `null`,
 * and `undefined`, which share the same token kind in Zig (`@"u32"` is a user identifier, whereas
 * `u32` is a primitive type).
 */
@JvmRecord
data class ZigName(
	val text: String,
	val isQuoted: Boolean,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigIdentifier

/**
 * The placeholder `_` identifier, which discards a value or marks an unnamed slot without binding
 * a name in scope.
 */
@JvmRecord
data class ZigBlank(
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigIdentifier, ZigExpression