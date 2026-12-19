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

internal val CONTAINER_MEMBER_SYNC: TokenSet = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
	TokenKind.FnKeyword,
) + DECL_MODIFIERS

internal val PREFIX_EXPR_OPS: TokenSet = TokenSet.of(
	TokenKind.ExclamationMark,
	TokenKind.Minus,
	TokenKind.Tilde,
	TokenKind.MinusWrap,
	TokenKind.BitwiseAnd,
	TokenKind.TryKeyword,
)

internal val EXPRESSION_START: TokenSet = TokenSet.of(
	TokenKind.Identifier,
	TokenKind.BlankIdentifier,
	TokenKind.IntegerLiteral,
	TokenKind.FloatLiteral,
	TokenKind.CharLiteral,
	TokenKind.StringLiteral,
	TokenKind.MultilineStringPart,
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
	TokenKind.LeftBrace,
	TokenKind.ReturnKeyword,
	TokenKind.FnKeyword,
) + PREFIX_EXPR_OPS

internal val PARAM_START: TokenSet = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.NoaliasKeyword,
	TokenKind.ComptimeKeyword,
	TokenKind.AnytypeKeyword,
	TokenKind.Ellipsis,
) + EXPRESSION_START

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

internal val STATEMENT_SYNC: TokenSet = TokenSet.of(
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
	TokenKind.ReturnKeyword,
	TokenKind.LeftBrace,
)