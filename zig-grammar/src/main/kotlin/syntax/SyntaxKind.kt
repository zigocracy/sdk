package com.zigocracy.sdk.zig.syntax

sealed interface SyntaxKind

enum class TokenKind : SyntaxKind {
	// region Punctuation
	LeftParen,      // (
	RightParen,     // )
	LeftBrace,      // {
	RightBrace,     // }
	LeftBracket,    // [
	RightBracket,   // ]
	Comma,       // ,
	Semicolon,   // ;
	Colon,       // :
	Dot,         // .
	Range,      // ..
	Ellipsis,       // ...
	// endregion

	// region Operator
	Assign,            // =
	FatArrow,          // =>
	SkinnyArrow,       // ->
	QuestionMark,      // ?
	ExclamationMark,   // !
	Tilde,             // ~

	PtrDereference,    // .*
	OptionalUnwrap,    // .?

	Plus,              // +
	Minus,             // -
	Asterisk,          // *
	Slash,             // /
	Percent,           // %

	Concat,            // ++
	Repeat,            // **
	ErrorSetMerge,     // ||

	Equals,            // ==
	NotEquals,         // !=
	LessThan,          // <
	LessEqual,         // <=
	GreaterThan,       // >
	GreaterEqual,      // >=

	BitwiseAnd,        // &
	BitwiseOr,         // |
	BitwiseXor,        // ^
	Shl,               // <<
	Shr,               // >>

	PlusWrap,          // +%
	MinusWrap,         // -%
	AsteriskWrap,      // *%

	PlusSaturate,      // +|
	MinusSaturate,     // -|
	AsteriskSaturate,  // *|
	ShlSaturate,       // <<|

	// region Assignment Operators
	PlusAssign,             // +=
	MinusAssign,            // -=
	AsteriskAssign,         // *=
	SlashAssign,            // /=
	PercentAssign,          // %=
	BitwiseAndAssign,       // &=
	BitwiseOrAssign,        // |=
	BitwiseXorAssign,       // ^=
	ShlAssign,              // <<=
	ShrAssign,              // >>=
	PlusWrapAssign,         // +%=
	MinusWrapAssign,        // -%=
	AsteriskWrapAssign,     // *%=
	PlusSaturateAssign,     // +|=
	MinusSaturateAssign,    // -|=
	AsteriskSaturateAssign, // *|=
	ShlSaturateAssign,      // <<|=
	// endregion

	// endregion

	// region Identifiers
	BuiltinIdentifier,
	Identifier,
	BlankIdentifier, // _
	// endregion

	// region Keywords
	AddrspaceKeyword,
	AlignKeyword,
	AllowzeroKeyword,
	AndKeyword,
	AnyframeKeyword,
	AnytypeKeyword,
	AsmKeyword,
	BitpackKeyword,
	BreakKeyword,
	CallconvKeyword,
	CatchKeyword,
	ComptimeKeyword,
	ConstKeyword,
	ContinueKeyword,
	DeferKeyword,
	ElseKeyword,
	EnumKeyword,
	ErrdeferKeyword,
	ErrorKeyword,
	ExportKeyword,
	ExternKeyword,
	FnKeyword,
	ForKeyword,
	IfKeyword,
	InlineKeyword,
	LinksectionKeyword,
	NoaliasKeyword,
	NoinlineKeyword,
	NosuspendKeyword,
	OpaqueKeyword,
	OrKeyword,
	OrelseKeyword,
	PackedKeyword,
	PubKeyword,
	ResumeKeyword,
	ReturnKeyword,
	StructKeyword,
	SuspendKeyword,
	SwitchKeyword,
	TestKeyword,
	ThreadlocalKeyword,
	TryKeyword,
	UnionKeyword,
	UnreachableKeyword,
	VarKeyword,
	VolatileKeyword,
	WhileKeyword,
	// endregion

	// region Literals
	StringLiteral,
	MultilineStringPart,
	CharLiteral,

	IntegerLiteral,
	FloatLiteral,

	// endregion

	// region Trivia

	// region Layout Trivia
	Whitespace,
	Newline,
	Comment,
	// endregion

	// region Doc Comments
	DocComment,
	TopLevelDocComment,
	// endregion

	// endregion

	/** Source text that is not part of any valid lexical token. */
	UnrecognizedToken;

	/**
	 * True if this token belongs to layout trivia.
	 *
	 * Trivia in Zigocracy is divided into two categories:
	 * - **Layout trivia:** formatting and regular comments outside grammar rules.
	 * - **Doc comments:** documentation comments whose placement is part of Zig's grammar.
	 */
	val isLayoutTrivia: Boolean
		get() = when (this) {
			Whitespace, Newline, Comment -> true
			else -> false
		}
}

enum class NodeKind : SyntaxKind {
	File,

	// region Declarations
	VarDeclaration,
	FnDeclaration,
	TestDeclaration,
	ComptimeDeclaration,
	PlaceholderDeclaration,
	// endregion

	// region Expressions
	IdentifierExpression,
	DotIdentifierExpression,
	ErrorAccessExpression,
	UnreachableExpression,
	LiteralExpression,
	GroupedExpression,
	UnaryExpression,
	BinaryExpression,
	FieldAccessExpression,
	DereferenceExpression,
	OptionalUnwrapExpression,
	IndexExpression,
	SliceExpression,
	CallExpression,
	BuiltinCallExpression,
	ErrorUnionExpression,
	InitializerExpression,
	ReturnExpression,
	BreakExpression,
	ContinueExpression,
	ResumeExpression,
	ComptimeExpression,
	NosuspendExpression,
	IfExpression,
	WhileExpression,
	ForExpression,
	SwitchExpression,
	AsmExpression,
	PlaceholderExpression,
	// endregion

	// region Types
	OptionalType,
	PointerType,
	ArrayType,
	AnyframeType,
	FnType,
	ErrorSetType,
	StructType,
	EnumType,
	UnionType,
	OpaqueType,
	// endregion

	// region Clauses
	Payload,
	/** Defines a label in scope (`blk:`) at the start of a block, loop, or switch. */
	LabelDeclaration,
	/** References an enclosing label (`:blk`) in a `break` or `continue` expression. */
	LabelReference,
	ContinueClause,
	ForRange,
	SwitchProng,
	SwitchRange,
	ErrorSetMember,
	BackingType,
	UnionTag,
	ContainerField,
	AsmOutput,
	AsmInput,
	AsmClobbers,
	ArgumentList,
	ParameterList,
	Parameter,
	FieldInitializer,
	VarBinding,
	Alignment,
	AddrSpace,
	LinkSection,
	CallConv,
	// endregion

	// region Statements
	Block,
	Assignment,
	DestructuringAssignment,
	DeferStatement,
	ErrdeferStatement,
	SuspendStatement,
	ExpressionStatement,
	PlaceholderStatement,
	// endregion

	// region Recovery
	/** Source tokens that could not be parsed as part of the surrounding construct. */
	UnexpectedTokens;
	// endregion
}