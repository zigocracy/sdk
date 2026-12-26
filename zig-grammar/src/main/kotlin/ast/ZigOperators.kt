package com.zigocracy.sdk.zig.ast

/**
 * Prefix operator in [ZigExpression.Unary].
 */
enum class ZigUnaryOperator {
	Negate,      // -
	NegateWrap,  // -%
	BitwiseNot,  // ~
	LogicalNot,  // !
	AddressOf,   // &
	Try,         // try
	Comptime,    // comptime
	Nosuspend,   // nosuspend
}

/**
 * Infix operator in [ZigExpression.Binary].
 *
 * `catch` is represented separately by [ZigExpression.Catch] because it carries an optional error
 * capture payload.
 */
enum class ZigBinaryOperator {
	// region Arithmetic
	Plus,             // +
	Minus,            // -
	Asterisk,         // *
	Slash,            // /
	Percent,          // %
	PlusWrap,         // +%
	MinusWrap,        // -%
	AsteriskWrap,     // *%
	PlusSaturate,     // +|
	MinusSaturate,    // -|
	AsteriskSaturate, // *|
	// endregion

	// region Bitwise & Shifts
	BitwiseAnd,  // &
	BitwiseOr,   // |
	BitwiseXor,  // ^
	Shl,         // <<
	Shr,         // >>
	ShlSaturate, // <<|
	// endregion

	// region Comparison & Logical
	Equals,       // ==
	NotEquals,    // !=
	LessThan,     // <
	LessEqual,    // <=
	GreaterThan,  // >
	GreaterEqual, // >=
	And,          // and
	Or,           // or
	Orelse,       // orelse
	// endregion

	// region Array & Error Set
	Concat,        // ++
	Repeat,        // **
	ErrorSetMerge, // ||
	// endregion
}

/**
 * Postfix operator in [ZigExpression.Postfix].
 */
enum class ZigPostfixOperator {
	Dereference,    // .*
	OptionalUnwrap, // .?
}

/**
 * Compound assignment operator in [ZigExpression.CompoundAssignment].
 */
enum class ZigCompoundAssignmentOperator {
	// region Arithmetic
	Plus,             // +=
	Minus,            // -=
	Asterisk,         // *=
	Slash,            // /=
	Percent,          // %=
	PlusWrap,         // +%=
	MinusWrap,        // -%=
	AsteriskWrap,     // *%=
	PlusSaturate,     // +|=
	MinusSaturate,    // -|=
	AsteriskSaturate, // *|=
	// endregion

	// region Bitwise & Shifts
	BitwiseAnd,  // &=
	BitwiseOr,   // |=
	BitwiseXor,  // ^=
	Shl,         // <<=
	Shr,         // >>=
	ShlSaturate, // <<|=
	// endregion
}