package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.TokenKind

internal val DECL_MODIFIERS: TokenSet = [
	TokenKind.PubKeyword,
	TokenKind.ExportKeyword,
	TokenKind.ExternKeyword,
	TokenKind.ThreadlocalKeyword,
	TokenKind.InlineKeyword,
	TokenKind.NoinlineKeyword,
]

internal val VAR_KEYWORDS: TokenSet = [
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
]

internal val JUMP_KEYWORDS: TokenSet = [
	TokenKind.ReturnKeyword,
	TokenKind.BreakKeyword,
	TokenKind.ContinueKeyword,
	TokenKind.ResumeKeyword,
]

internal val CONTAINER_DECL_SYNC: TokenSet = VAR_KEYWORDS + DECL_MODIFIERS + [
	TokenKind.DocComment,
	TokenKind.FnKeyword,
	TokenKind.TestKeyword,
	TokenKind.ComptimeKeyword,
]

internal val PREFIX_EXPR_OPS: TokenSet = [
	TokenKind.ExclamationMark,
	TokenKind.Minus,
	TokenKind.Tilde,
	TokenKind.MinusWrap,
	TokenKind.BitwiseAnd,
	TokenKind.TryKeyword,
]

internal val CONTROL_FLOW_KEYWORDS: TokenSet = [
	TokenKind.IfKeyword,
	TokenKind.WhileKeyword,
	TokenKind.ForKeyword,
	TokenKind.SwitchKeyword,
	TokenKind.InlineKeyword,
]

internal val CONTAINER_LAYOUT_KEYWORDS: TokenSet = [
	TokenKind.ExternKeyword,
	TokenKind.PackedKeyword,
	TokenKind.BitpackKeyword,
]

internal val CONTAINER_KEYWORDS: TokenSet = [
	TokenKind.StructKeyword,
	TokenKind.EnumKeyword,
	TokenKind.UnionKeyword,
	TokenKind.OpaqueKeyword,
]

internal val CONTAINER_TYPE_START: TokenSet = CONTAINER_LAYOUT_KEYWORDS + CONTAINER_KEYWORDS

internal val CONTAINER_FIELD_START: TokenSet = CONTROL_FLOW_KEYWORDS + CONTAINER_TYPE_START + [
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
]

internal val CONTAINER_MEMBER_START: TokenSet = CONTAINER_DECL_SYNC + CONTAINER_FIELD_START

internal val TYPE_START: TokenSet = CONTAINER_FIELD_START + [
	TokenKind.IntegerLiteral,
	TokenKind.FloatLiteral,
	TokenKind.CharLiteral,
	TokenKind.StringLiteral,
	TokenKind.MultilineStringPart,
	TokenKind.FnKeyword,
	TokenKind.ComptimeKeyword,
]

internal val EXPRESSION_START: TokenSet = TYPE_START + PREFIX_EXPR_OPS + JUMP_KEYWORDS + [
	TokenKind.LeftBrace,
	TokenKind.NosuspendKeyword,
	TokenKind.AsmKeyword,
]

internal val PARAM_START: TokenSet = TYPE_START + [
	TokenKind.DocComment,
	TokenKind.NoaliasKeyword,
	TokenKind.ComptimeKeyword,
	TokenKind.AnytypeKeyword,
	TokenKind.Ellipsis,
]

internal val COMPOUND_ASSIGN_OPS: TokenSet = [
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
]

internal val ASSIGN_OPS: TokenSet = COMPOUND_ASSIGN_OPS + TokenKind.Assign

internal val DEFER_KEYWORDS: TokenSet = [
	TokenKind.DeferKeyword,
	TokenKind.ErrdeferKeyword,
]

internal val BLOCK_MODIFIER_KEYWORDS: TokenSet = [
	TokenKind.ComptimeKeyword,
	TokenKind.NosuspendKeyword,
	TokenKind.SuspendKeyword,
]

internal val STATEMENT_SYNC: TokenSet =
	VAR_KEYWORDS + JUMP_KEYWORDS + DEFER_KEYWORDS + BLOCK_MODIFIER_KEYWORDS + CONTROL_FLOW_KEYWORDS + TokenKind.LeftBrace