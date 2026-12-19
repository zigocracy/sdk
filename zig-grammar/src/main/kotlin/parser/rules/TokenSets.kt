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