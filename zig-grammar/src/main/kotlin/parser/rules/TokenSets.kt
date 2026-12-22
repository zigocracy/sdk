package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.TokenKind

internal val DECL_MODIFIERS: TokenSet = TokenSet.of(
	TokenKind.PubKeyword,
	TokenKind.ExportKeyword,
	TokenKind.ExternKeyword,
	TokenKind.ThreadlocalKeyword,
	TokenKind.InlineKeyword,
	TokenKind.NoinlineKeyword,
)

internal val VAR_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
)

internal val JUMP_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.ReturnKeyword,
	TokenKind.BreakKeyword,
	TokenKind.ContinueKeyword,
	TokenKind.ResumeKeyword,
)

internal val CONTAINER_DECL_SYNC: TokenSet = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.FnKeyword,
	TokenKind.TestKeyword,
	TokenKind.ComptimeKeyword,
) + VAR_KEYWORDS + DECL_MODIFIERS

internal val PREFIX_EXPR_OPS: TokenSet = TokenSet.of(
	TokenKind.ExclamationMark,
	TokenKind.Minus,
	TokenKind.Tilde,
	TokenKind.MinusWrap,
	TokenKind.BitwiseAnd,
	TokenKind.TryKeyword,
)

internal val CONTROL_FLOW_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.IfKeyword,
	TokenKind.WhileKeyword,
	TokenKind.ForKeyword,
	TokenKind.SwitchKeyword,
	TokenKind.InlineKeyword,
)

internal val CONTAINER_LAYOUT_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.ExternKeyword,
	TokenKind.PackedKeyword,
	TokenKind.BitpackKeyword,
)

internal val CONTAINER_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.StructKeyword,
	TokenKind.EnumKeyword,
	TokenKind.UnionKeyword,
	TokenKind.OpaqueKeyword,
)

internal val CONTAINER_TYPE_START: TokenSet = CONTAINER_LAYOUT_KEYWORDS + CONTAINER_KEYWORDS

internal val CONTAINER_FIELD_START: TokenSet = TokenSet.of(
	TokenKind.Identifier,
	TokenKind.BlankIdentifier,
	TokenKind.LeftParen,
	TokenKind.Dot,
	TokenKind.ErrorKeyword,
	TokenKind.UnreachableKeyword,
	TokenKind.BuiltinIdentifier,
	TokenKind.QuestionMark,
	TokenKind.AnyframeKeyword,
	TokenKind.Asterisk,
	TokenKind.Repeat,
	TokenKind.LeftBracket,
) + CONTROL_FLOW_KEYWORDS + CONTAINER_TYPE_START

internal val CONTAINER_MEMBER_START: TokenSet = CONTAINER_DECL_SYNC + CONTAINER_FIELD_START

internal val TYPE_START: TokenSet = CONTAINER_FIELD_START + TokenSet.of(
	TokenKind.IntegerLiteral,
	TokenKind.FloatLiteral,
	TokenKind.CharLiteral,
	TokenKind.StringLiteral,
	TokenKind.MultilineStringPart,
	TokenKind.FnKeyword,
	TokenKind.ComptimeKeyword,
)

internal val EXPRESSION_START: TokenSet = TYPE_START + PREFIX_EXPR_OPS + JUMP_KEYWORDS + TokenSet.of(
	TokenKind.LeftBrace,
	TokenKind.NosuspendKeyword,
	TokenKind.AsmKeyword,
)

internal val PARAM_START: TokenSet = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.NoaliasKeyword,
	TokenKind.ComptimeKeyword,
	TokenKind.AnytypeKeyword,
	TokenKind.Ellipsis,
) + TYPE_START

internal val COMPOUND_ASSIGN_OPS: TokenSet = TokenSet.of(
	TokenKind.PlusAssign,
	TokenKind.MinusAssign,
	TokenKind.AsteriskAssign,
	TokenKind.SlashAssign,
	TokenKind.PercentAssign,
	TokenKind.BitwiseAndAssign,
	TokenKind.BitwiseOrAssign,
	TokenKind.BitwiseXorAssign,
	TokenKind.ShlAssign,
	TokenKind.ShrAssign,
	TokenKind.PlusWrapAssign,
	TokenKind.MinusWrapAssign,
	TokenKind.AsteriskWrapAssign,
	TokenKind.PlusSaturateAssign,
	TokenKind.MinusSaturateAssign,
	TokenKind.AsteriskSaturateAssign,
	TokenKind.ShlSaturateAssign,
)

internal val ASSIGN_OPS: TokenSet = TokenSet.of(TokenKind.Assign) + COMPOUND_ASSIGN_OPS

internal val DEFER_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.DeferKeyword,
	TokenKind.ErrdeferKeyword,
)

internal val BLOCK_MODIFIER_KEYWORDS: TokenSet = TokenSet.of(
	TokenKind.ComptimeKeyword,
	TokenKind.NosuspendKeyword,
	TokenKind.SuspendKeyword,
)

internal val STATEMENT_SYNC: TokenSet =
	VAR_KEYWORDS + JUMP_KEYWORDS + DEFER_KEYWORDS + BLOCK_MODIFIER_KEYWORDS + CONTROL_FLOW_KEYWORDS + TokenSet.of(
		TokenKind.LeftBrace,
	)