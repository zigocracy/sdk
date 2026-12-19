package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.TokenKind

internal val VAR_DECL_MODIFIERS: TokenSet = TokenSet.of(
	TokenKind.PubKeyword,
	TokenKind.ExportKeyword,
	TokenKind.ExternKeyword,
	TokenKind.ThreadlocalKeyword,
)

internal val VAR_DECL_START: TokenSet = TokenSet.of(
	TokenKind.DocComment,
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
) + VAR_DECL_MODIFIERS

internal val CONTAINER_MEMBER_SYNC: TokenSet = VAR_DECL_START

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
) + PREFIX_EXPR_OPS

internal val STATEMENT_SYNC: TokenSet = TokenSet.of(
	TokenKind.ConstKeyword,
	TokenKind.VarKeyword,
	TokenKind.ReturnKeyword,
	TokenKind.LeftBrace,
)