package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.ZigVersion
import com.zigocracy.sdk.zig.syntax.TokenKind

/**
 * Built-in English implementation of [DiagnosticLocalizer].
 */
object EnglishDiagnosticLocalizer : DiagnosticLocalizer {
	override fun localize(
		code: DiagnosticCode,
		zigVersion: ZigVersion,
	): DiagnosticPresentation = when (code) {
		// region StringError
		DiagnosticCode.StringError.UnterminatedString -> DiagnosticPresentation(
			message = "Unclosed string",
			help = "Add a closing double quote `\"` at the end of this string.",
		)

		DiagnosticCode.StringError.UnknownEscapeSequence -> DiagnosticPresentation(
			message = "Unknown escape sequence",
			note = "Valid Zig escapes are `\\n`, `\\r`, `\\t`, `\\\\`, `\\'`, `\\\"`, `\\xNN`, and `\\u{...}`.",
			help = "Write `\\\\` for a literal backslash, or use `\\xNN` for an arbitrary byte (for example `\\x00`).",
		)

		DiagnosticCode.StringError.MalformedHexEscape -> DiagnosticPresentation(
			message = "Invalid hex escape",
			note = "A `\\x` escape represents one byte using two hexadecimal digits.",
			help = "Write exactly two hex digits after `\\x`, for example `\\x0a` or `\\xFF`.",
		)

		DiagnosticCode.StringError.MalformedUnicodeEscape -> DiagnosticPresentation(
			message = "Invalid Unicode escape",
			note = "A `\\u{...}` escape represents a Unicode code point using 1 to 6 hexadecimal digits.",
			help = "Write 1 to 6 hex digits inside braces after `\\u`, for example `\\u{1f408}`.",
		)
		// endregion

		// region CharError
		DiagnosticCode.CharError.UnterminatedChar -> DiagnosticPresentation(
			message = "Unclosed character",
			help = "Add a closing single quote `'` at the end of this character.",
		)

		DiagnosticCode.CharError.EmptyCharLiteral -> DiagnosticPresentation(
			message = "Empty character",
			note = "Single quotes hold one Unicode code point.",
			help = "Write a character inside `''`, or use double quotes `\"\"` for an empty string.",
		)

		DiagnosticCode.CharError.OverlongCharLiteral -> DiagnosticPresentation(
			message = "Multiple characters in single quotes",
			note = "Single quotes hold one Unicode code point.",
			help = "Use double quotes `\"\"` for strings, or keep a single character inside `''`.",
		)
		// endregion

		// region CommentError
		DiagnosticCode.CommentError.AmbiguousCommentStyle -> DiagnosticPresentation(
			message = "Ambiguous comment style",
			note = "Four or more slashes like `////` are treated as a regular comment, not a doc comment.",
			help = "Use `///` for a doc comment, or add a space after `//` for a visual divider.",
		)
		// endregion

		// region NumberError
		DiagnosticCode.NumberError.LeadingZero -> DiagnosticPresentation(
			message = "Leading zero in number",
			note = "Zig does not use leading zeros for octal numbers.",
			help = "Remove the leading `0`, or use `0o` for octal numbers, for example `0o77`.",
		)

		DiagnosticCode.NumberError.MissingDigitAfterBase -> DiagnosticPresentation(
			message = "Missing digits after base prefix",
			help = "Write at least one digit after the base prefix, for example `0x1`, `0b1`, or `0o1`.",
		)

		DiagnosticCode.NumberError.InvalidDigit -> DiagnosticPresentation(
			message = "Invalid digit for number base",
			note = "Valid digits are `0-1` for binary (`0b`), `0-7` for octal (`0o`), `0-9` for decimal, and `0-9` or `a-f` for hex (`0x`).",
			help = "Replace the invalid digit, or change the base prefix if you meant another base.",
		)

		DiagnosticCode.NumberError.MalformedUnderscore -> DiagnosticPresentation(
			message = "Misplaced underscore in number",
			note = "Underscores are digit separators and can only appear between digits.",
			help = "Move or remove `_` so it only separates digits, for example `1_000` or `0xFF_00`.",
		)

		DiagnosticCode.NumberError.MultipleDecimalPoints -> DiagnosticPresentation(
			message = "Multiple decimal points in number",
			note = "A number can have only one decimal point.",
			help = "Remove the extra decimal point, for example `3.14`.",
		)

		DiagnosticCode.NumberError.MissingExponentDigits -> DiagnosticPresentation(
			message = "Missing exponent digits",
			note = "An exponent marker (`e` for decimal, `p` for hex) introduces a power-of-10 or power-of-2 scale.",
			help = "Write digits after `e` or `p`, for example `1e5` or `0x1p2`.",
		)
		// endregion

		// region ParserError
		is DiagnosticCode.ParserError.ExpectedToken -> DiagnosticPresentation(
			message = "Expected ${describeToken(code.expected)}",
		)

		DiagnosticCode.ParserError.ExpectedDeclaration -> DiagnosticPresentation(
			message = "Expected declaration",
		)

		DiagnosticCode.ParserError.ExpectedExpression -> DiagnosticPresentation(
			message = "Expected expression",
		)

		is DiagnosticCode.ParserError.UnexpectedToken -> DiagnosticPresentation(
			message = "Unexpected ${describeToken(code.found)}",
		)

		is DiagnosticCode.ParserError.AmbiguousPrecedence -> DiagnosticPresentation(
			message = "Ambiguous precedence between ${describeToken(code.left)} and ${describeToken(code.right)}",
			note = "These operators do not define a relative precedence in Zig.",
			help = "Add parentheses around the left or right operation to make the grouping explicit.",
		)

		is DiagnosticCode.ParserError.UnchainableOperator -> DiagnosticPresentation(
			message = "Cannot chain ${describeToken(code.operator)}",
			help = when (code.operator) {
				TokenKind.Equals,
				TokenKind.NotEquals,
				TokenKind.LessThan,
				TokenKind.LessEqual,
				TokenKind.GreaterThan,
				TokenKind.GreaterEqual ->
					"Add parentheses, or combine separate comparisons with `and`, for example `a < b and b < c`."

				else -> "Add parentheses to group the operands explicitly."
			},
		)

		is DiagnosticCode.ParserError.MismatchedBinaryOperatorWhitespace -> DiagnosticPresentation(
			message = "Inconsistent spacing around ${describeToken(code.operator)}",
			note = "Binary operators need matching spacing on both sides.",
			help = "Add spaces on both sides or remove them from both sides, for example `a + b` or `a+b`.",
		)

		DiagnosticCode.ParserError.InvalidLogicalAnd -> DiagnosticPresentation(
			message = "Zig uses keyword `and` instead of operator `&&`",
			help = "Replace `&&` with `and`, for example `a and b`.",
		)

		is DiagnosticCode.ParserError.CompoundDestructuringAssignment -> DiagnosticPresentation(
			message = "Destructuring cannot use ${describeToken(code.operator)}",
			help = "Use `=` for destructuring, or update each variable in a separate assignment.",
		)
		// endregion

		// region ZonError
		DiagnosticCode.ZonError.UnsupportedExpression -> DiagnosticPresentation(
			message = "Expression is not allowed in ZON",
			note = "ZON allows strings, characters, numbers, booleans, `null`, enum literals, structs, and tuples.",
		)

		DiagnosticCode.ZonError.NegativeZero -> DiagnosticPresentation(
			message = "Negative zero integer `-0` is not allowed in ZON",
			help = "Use `0` for integer zero, or `-0.0` for negative floating-point zero.",
		)

		DiagnosticCode.ZonError.NegativeNaN -> DiagnosticPresentation(
			message = "Negative `nan` is not allowed in ZON",
			help = "Use `nan` without a leading `-`.",
		)

		DiagnosticCode.ZonError.NullByteInIdentifier -> DiagnosticPresentation(
			message = "Identifier cannot contain a null byte",
		)

		is DiagnosticCode.ZonError.DuplicateField -> DiagnosticPresentation(
			message = "Duplicate field `.${code.name}` in ZON struct",
		)

		DiagnosticCode.ZonError.MixedContainerEntries -> DiagnosticPresentation(
			message = "Cannot mix struct fields and tuple elements in `.{ ... }`",
			help = "Use `.field = value` for every entry in a struct, or omit field names for a tuple.",
		)

		DiagnosticCode.ZonError.InvalidUtf8String -> DiagnosticPresentation(
			message = "String literal is not valid UTF-8",
		)
		// endregion

		// region ZigAstError
		DiagnosticCode.ZigAstError.NullByteInIdentifier -> DiagnosticPresentation(
			message = "Identifier cannot contain a null byte",
			help = "Remove `\\x00` or `\\u{0}` from this identifier.",
		)

		DiagnosticCode.ZigAstError.InvalidUtf8Identifier -> DiagnosticPresentation(
			message = "Identifier is not valid UTF-8",
			help = "Replace non-UTF-8 `\\xNN` escapes with valid UTF-8 bytes or a Unicode escape.",
		)

		DiagnosticCode.ZigAstError.FloatExponentOutOfRange -> DiagnosticPresentation(
			message = "Float exponent exceeds supported range",
			help = "Use a smaller exponent.",
		)

		DiagnosticCode.ZigAstError.FnTypeNamed -> DiagnosticPresentation(
			message = "Function type cannot have a name",
			help = "Remove the function name, for example `fn (i32) void`.",
		)

		DiagnosticCode.ZigAstError.FnTypeAlignment -> DiagnosticPresentation(
			message = "Function type cannot have an alignment",
			help = "Remove the `align(...)` clause from this function type.",
		)

		DiagnosticCode.ZigAstError.FnTypeAddrSpace -> DiagnosticPresentation(
			message = "Function type cannot have an address space",
			help = "Remove the `addrspace(...)` clause from this function type.",
		)

		DiagnosticCode.ZigAstError.FnTypeLinkSection -> DiagnosticPresentation(
			message = "Function type cannot have a link section",
			help = "Remove the `linksection(...)` clause from this function type.",
		)

		DiagnosticCode.ZigAstError.FnTypeInferredErrorSet -> DiagnosticPresentation(
			message = "Function type cannot infer an error set",
			help = "Specify an explicit error set before `!`, for example `anyerror!void`.",
		)

		DiagnosticCode.ZigAstError.StructBackingType -> DiagnosticPresentation(
			message = "Only `${bitpackKeyword(zigVersion)}` structs can have a backing type",
			help = "Use `${bitpackKeyword(zigVersion)} struct(T)`, or remove the backing type.",
		)

		DiagnosticCode.ZigAstError.OpaqueLayout -> DiagnosticPresentation(
			message = "Opaque type cannot have a layout modifier",
			help = "Remove `extern` or `${bitpackKeyword(zigVersion)}` before `opaque`.",
		)

		DiagnosticCode.ZigAstError.OpaqueField -> DiagnosticPresentation(
			message = "Opaque type cannot contain fields",
			help = "Remove the field, or use `struct` if this type has data fields.",
		)

		DiagnosticCode.ZigAstError.EnumLayout -> DiagnosticPresentation(
			message = "Enum type cannot have a layout modifier",
			help = "Remove `extern` or `${bitpackKeyword(zigVersion)}`, and specify an integer backing type like `enum(u8)` instead.",
		)

		DiagnosticCode.ZigAstError.EnumFieldMissingName -> DiagnosticPresentation(
			message = "Enum field is missing a name",
			help = "Write an identifier for this enum field, for example `red` or `green = 2`.",
		)

		DiagnosticCode.ZigAstError.EnumFieldWithType -> DiagnosticPresentation(
			message = "Enum field cannot have a type",
			help = "Remove the type annotation, or use `union(enum)` for tagged fields.",
		)

		DiagnosticCode.ZigAstError.EnumFieldWithAlignment -> DiagnosticPresentation(
			message = "Enum field cannot have an alignment",
			help = "Remove the `align(...)` clause from this enum field.",
		)

		DiagnosticCode.ZigAstError.EnumFieldComptime -> DiagnosticPresentation(
			message = "Enum field cannot be marked `comptime`",
			help = "Remove `comptime` from this enum field.",
		)

		DiagnosticCode.ZigAstError.DuplicateNonExhaustiveEnumMarker -> DiagnosticPresentation(
			message = "Duplicate non-exhaustive enum marker `_`",
			help = "Keep a single `_` marker at the end of the enum.",
		)

		DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerValue -> DiagnosticPresentation(
			message = "Non-exhaustive marker `_` cannot have a value",
			help = "Remove the `=` value from `_`, or give this enum field a name.",
		)

		DiagnosticCode.ZigAstError.NonExhaustiveEnumMarkerNotLast -> DiagnosticPresentation(
			message = "Non-exhaustive marker `_` is not last",
			help = "Move `_` after all named enum fields.",
		)

		DiagnosticCode.ZigAstError.UnionTagWithLayout -> DiagnosticPresentation(
			message = "Union with a layout modifier cannot have a tag type",
			help = "Remove `extern` or `${bitpackKeyword(zigVersion)}`, or remove the tag type.",
		)

		DiagnosticCode.ZigAstError.UnionFieldMissingName -> DiagnosticPresentation(
			message = "Union field is missing a name",
			help = "Give this union field a name, for example `int: i32`.",
		)

		DiagnosticCode.ZigAstError.UnionFieldComptime -> DiagnosticPresentation(
			message = "Union field cannot be marked `comptime`",
			help = "Remove `comptime` from this union field.",
		)

		DiagnosticCode.ZigAstError.MixedInitializerEntries -> DiagnosticPresentation(
			message = "Initializer mixes named fields and positional elements",
			help = "Use either `.field = value` entries or positional values throughout the initializer.",
		)

		DiagnosticCode.ZigAstError.MultipleAsmClobbers -> DiagnosticPresentation(
			message = "Inline assembly accepts a single clobbers expression",
			help = "Pass a single clobbers struct expression, such as `.{ .memory = true }`.",
		)
		// endregion
	}

	private fun bitpackKeyword(zigVersion: ZigVersion): String =
		if (zigVersion >= ZigVersion.Dev) "bitpack" else "packed"

	private fun describeToken(kind: TokenKind): String = when (kind) {
		// region Punctuation
		TokenKind.LeftParen -> "opening parenthesis `(`"
		TokenKind.RightParen -> "closing parenthesis `)`"
		TokenKind.LeftBrace -> "opening brace `{`"
		TokenKind.RightBrace -> "closing brace `}`"
		TokenKind.LeftBracket -> "opening bracket `[`"
		TokenKind.RightBracket -> "closing bracket `]`"
		TokenKind.Comma -> "comma `,`"
		TokenKind.Semicolon -> "semicolon `;`"
		TokenKind.Colon -> "colon `:`"
		TokenKind.Dot -> "dot `.`"
		TokenKind.Range -> "range operator `..`"
		TokenKind.Ellipsis -> "ellipsis `...`"
		// endregion

		// region Operator
		TokenKind.Assign -> "assignment operator `=`"
		TokenKind.FatArrow -> "arrow `=>`"
		TokenKind.SkinnyArrow -> "arrow `->`"
		TokenKind.QuestionMark -> "question mark `?`"
		TokenKind.ExclamationMark -> "exclamation mark `!`"
		TokenKind.Tilde -> "bitwise NOT operator `~`"
		TokenKind.PtrDereference -> "dereference operator `.*`"
		TokenKind.OptionalUnwrap -> "optional unwrap operator `.?`"
		TokenKind.Plus -> "operator `+`"
		TokenKind.Minus -> "operator `-`"
		TokenKind.Asterisk -> "operator `*`"
		TokenKind.Slash -> "operator `/`"
		TokenKind.Percent -> "operator `%`"
		TokenKind.Concat -> "concatenation operator `++`"
		TokenKind.Repeat -> "repetition operator `**`"
		TokenKind.ErrorSetMerge -> "error set merge operator `||`"
		TokenKind.Equals -> "equality operator `==`"
		TokenKind.NotEquals -> "inequality operator `!=`"
		TokenKind.LessThan -> "operator `<`"
		TokenKind.LessEqual -> "operator `<=`"
		TokenKind.GreaterThan -> "operator `>`"
		TokenKind.GreaterEqual -> "operator `>=`"
		TokenKind.BitwiseAnd -> "operator `&`"
		TokenKind.BitwiseOr -> "operator `|`"
		TokenKind.BitwiseXor -> "operator `^`"
		TokenKind.Shl -> "left shift operator `<<`"
		TokenKind.Shr -> "right shift operator `>>`"
		TokenKind.PlusWrap -> "wrapping addition operator `+%`"
		TokenKind.MinusWrap -> "wrapping subtraction operator `-%`"
		TokenKind.AsteriskWrap -> "wrapping multiplication operator `*%`"
		TokenKind.PlusSaturate -> "saturating addition operator `+|`"
		TokenKind.MinusSaturate -> "saturating subtraction operator `-|`"
		TokenKind.AsteriskSaturate -> "saturating multiplication operator `*|`"
		TokenKind.ShlSaturate -> "saturating left shift operator `<<|`"
		// endregion

		// region Assignment Operators
		TokenKind.PlusAssign -> "assignment operator `+=`"
		TokenKind.MinusAssign -> "assignment operator `-=`"
		TokenKind.AsteriskAssign -> "assignment operator `*=`"
		TokenKind.SlashAssign -> "assignment operator `/=`"
		TokenKind.PercentAssign -> "assignment operator `%=`"
		TokenKind.BitwiseAndAssign -> "assignment operator `&=`"
		TokenKind.BitwiseOrAssign -> "assignment operator `|=`"
		TokenKind.BitwiseXorAssign -> "assignment operator `^=`"
		TokenKind.ShlAssign -> "assignment operator `<<=`"
		TokenKind.ShrAssign -> "assignment operator `>>=`"
		TokenKind.PlusWrapAssign -> "assignment operator `+%=`"
		TokenKind.MinusWrapAssign -> "assignment operator `-%=`"
		TokenKind.AsteriskWrapAssign -> "assignment operator `*%=`"
		TokenKind.PlusSaturateAssign -> "assignment operator `+|=`"
		TokenKind.MinusSaturateAssign -> "assignment operator `-|=`"
		TokenKind.AsteriskSaturateAssign -> "assignment operator `*|=`"
		TokenKind.ShlSaturateAssign -> "assignment operator `<<|=`"
		// endregion

		// region Identifiers
		TokenKind.BuiltinIdentifier -> "builtin identifier"
		TokenKind.Identifier -> "identifier"
		TokenKind.BlankIdentifier -> "underscore `_`"
		// endregion

		// region Keywords
		TokenKind.AddrspaceKeyword -> "keyword `addrspace`"
		TokenKind.AlignKeyword -> "keyword `align`"
		TokenKind.AllowzeroKeyword -> "keyword `allowzero`"
		TokenKind.AndKeyword -> "keyword `and`"
		TokenKind.AnyframeKeyword -> "keyword `anyframe`"
		TokenKind.AnytypeKeyword -> "keyword `anytype`"
		TokenKind.AsmKeyword -> "keyword `asm`"
		TokenKind.BitpackKeyword -> "keyword `bitpack`"
		TokenKind.BreakKeyword -> "keyword `break`"
		TokenKind.CallconvKeyword -> "keyword `callconv`"
		TokenKind.CatchKeyword -> "keyword `catch`"
		TokenKind.ComptimeKeyword -> "keyword `comptime`"
		TokenKind.ConstKeyword -> "keyword `const`"
		TokenKind.ContinueKeyword -> "keyword `continue`"
		TokenKind.DeferKeyword -> "keyword `defer`"
		TokenKind.ElseKeyword -> "keyword `else`"
		TokenKind.EnumKeyword -> "keyword `enum`"
		TokenKind.ErrdeferKeyword -> "keyword `errdefer`"
		TokenKind.ErrorKeyword -> "keyword `error`"
		TokenKind.ExportKeyword -> "keyword `export`"
		TokenKind.ExternKeyword -> "keyword `extern`"
		TokenKind.FnKeyword -> "keyword `fn`"
		TokenKind.ForKeyword -> "keyword `for`"
		TokenKind.IfKeyword -> "keyword `if`"
		TokenKind.InlineKeyword -> "keyword `inline`"
		TokenKind.LinksectionKeyword -> "keyword `linksection`"
		TokenKind.NoaliasKeyword -> "keyword `noalias`"
		TokenKind.NoinlineKeyword -> "keyword `noinline`"
		TokenKind.NosuspendKeyword -> "keyword `nosuspend`"
		TokenKind.OpaqueKeyword -> "keyword `opaque`"
		TokenKind.OrKeyword -> "keyword `or`"
		TokenKind.OrelseKeyword -> "keyword `orelse`"
		TokenKind.PackedKeyword -> "keyword `packed`"
		TokenKind.PubKeyword -> "keyword `pub`"
		TokenKind.ResumeKeyword -> "keyword `resume`"
		TokenKind.ReturnKeyword -> "keyword `return`"
		TokenKind.StructKeyword -> "keyword `struct`"
		TokenKind.SuspendKeyword -> "keyword `suspend`"
		TokenKind.SwitchKeyword -> "keyword `switch`"
		TokenKind.TestKeyword -> "keyword `test`"
		TokenKind.ThreadlocalKeyword -> "keyword `threadlocal`"
		TokenKind.TryKeyword -> "keyword `try`"
		TokenKind.UnionKeyword -> "keyword `union`"
		TokenKind.UnreachableKeyword -> "keyword `unreachable`"
		TokenKind.VarKeyword -> "keyword `var`"
		TokenKind.VolatileKeyword -> "keyword `volatile`"
		TokenKind.WhileKeyword -> "keyword `while`"
		// endregion

		// region Literals
		TokenKind.StringLiteral -> "string"
		TokenKind.MultilineStringPart -> "multiline string"
		TokenKind.CharLiteral -> "character"
		TokenKind.IntegerLiteral -> "integer"
		TokenKind.FloatLiteral -> "floating-point number"
		// endregion

		// region Trivia
		TokenKind.Whitespace -> "whitespace"
		TokenKind.Newline -> "newline"
		TokenKind.Comment -> "comment"
		TokenKind.DocComment -> "doc comment"
		TokenKind.TopLevelDocComment -> "top-level doc comment"
		// endregion

		TokenKind.UnrecognizedToken -> "unrecognized token"
	}
}