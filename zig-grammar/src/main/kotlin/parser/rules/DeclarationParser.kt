package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind

private val VAR_NAME_BARRIER = TokenSet.of(
	TokenKind.Colon,
	TokenKind.Comma,
	TokenKind.Assign,
	TokenKind.Semicolon,
)
private val VAR_TYPE_BARRIER = TokenSet.of(
	TokenKind.AlignKeyword,
	TokenKind.AddrspaceKeyword,
	TokenKind.LinksectionKeyword,
	TokenKind.Comma,
	TokenKind.Assign,
	TokenKind.Semicolon,
)
private val VAR_INIT_BARRIER = TokenSet.of(TokenKind.Semicolon)
private val FN_SIGNATURE_BARRIER = TokenSet.of(TokenKind.LeftBrace, TokenKind.Semicolon)
private val FN_NAME_BARRIER = TokenSet.of(TokenKind.LeftParen, TokenKind.LeftBrace, TokenKind.Semicolon)
private val RIGHT_PAREN = TokenSet.of(TokenKind.RightParen)
private val COMMA = TokenSet.of(TokenKind.Comma)

/**
 * Parses container-level doc comments, declarations, and fields up to [stop] (or EOF).
 */
internal fun ParserState.parseContainerMembers(stop: TokenSet = TokenSet.EMPTY) {
	withIsolatedBarriers {
		while (current() == TokenKind.TopLevelDocComment) {
			bump()
		}

		repeatUntil(stop = stop, syncOn = CONTAINER_DECL_SYNC) {
			parseContainerMember()
		}
	}
}

private fun ParserState.parseContainerMember() {
	if (current() == TokenKind.TestKeyword) {
		parseTestDeclaration()
		return
	}
	if (current() == TokenKind.ComptimeKeyword && !isComptimeFieldStart()) {
		parseComptimeDeclaration()
		return
	}
	if (current() !in CONTAINER_MEMBER_START) return

	val mark = start()

	while (current() == TokenKind.DocComment) {
		bump()
	}

	when {
		isDeclarationStart() -> finishDeclaration(mark)
		isComptimeFieldStart() || current() in CONTAINER_FIELD_START -> finishContainerField(mark)
		else -> {
			reportError(DiagnosticCode.ParserError.ExpectedDeclaration)
			finish(mark, NodeKind.PlaceholderDeclaration)
		}
	}
}

private fun ParserState.isComptimeFieldStart(): Boolean =
	current() == TokenKind.ComptimeKeyword && peek(1) in CONTAINER_FIELD_START

private fun ParserState.isDeclarationStart(): Boolean = when (current()) {
	in VAR_KEYWORDS, TokenKind.FnKeyword -> true
	TokenKind.ExternKeyword -> peek(1) !in CONTAINER_KEYWORDS
	in DECL_MODIFIERS -> true
	else -> false
}

private fun ParserState.finishDeclaration(mark: SyntaxStreamBuilder.StartMark) {
	while (current() in DECL_MODIFIERS) {
		val modifier = bump()
		if (modifier == TokenKind.ExternKeyword) {
			eat(TokenKind.StringLiteral)
		}
	}

	when (current()) {
		TokenKind.ConstKeyword, TokenKind.VarKeyword -> {
			parseVarHeader()
			finishVarDeclaration(mark)
		}
		TokenKind.FnKeyword -> finishFnDeclaration(mark)
		else -> {
			reportError(DiagnosticCode.ParserError.ExpectedDeclaration)
			finish(mark, NodeKind.PlaceholderDeclaration)
		}
	}
}

private fun ParserState.parseTestDeclaration() = node(NodeKind.TestDeclaration) {
	bump() // 'test'
	if (current() == TokenKind.StringLiteral || current() == TokenKind.Identifier) {
		bump()
	}
	parseBlock(allowLabel = false)
}

private fun ParserState.parseComptimeDeclaration() = node(NodeKind.ComptimeDeclaration) {
	bump() // 'comptime'
	parseBlock(allowLabel = false)
}

/**
 * Parses a variable declaration header (`const`/`var name [: Type] [clauses]`) without an
 * initializer or trailing semicolon.
 */
internal fun ParserState.parseVarHeader() {
	bump() // 'const' or 'var'

	withBarrier(VAR_NAME_BARRIER) {
		expect(TokenKind.Identifier)
	}

	if (eat(TokenKind.Colon)) {
		withBarrier(VAR_TYPE_BARRIER) {
			parseTypeExpression()
		}
	}

	while (true) {
		when (current()) {
			TokenKind.AlignKeyword -> parseAlignment()
			TokenKind.AddrspaceKeyword -> parseAddrSpace()
			TokenKind.LinksectionKeyword -> parseLinkSection()
			else -> break
		}
	}
}

/**
 * Finishes a `VarDeclaration` after [parseVarHeader] has parsed its header.
 */
internal fun ParserState.finishVarDeclaration(mark: SyntaxStreamBuilder.StartMark) {
	if (eat(TokenKind.Assign)) {
		withBarrier(VAR_INIT_BARRIER) {
			parseExpression()
		}
	}

	expect(TokenKind.Semicolon)
	finish(mark, NodeKind.VarDeclaration)
}

/**
 * Parses a function signature in type expression position (`fn (Params) ReturnType`).
 */
internal fun ParserState.parseFnType() = node(NodeKind.FnType) {
	parseFnSignature(requireName = false)
}

private fun ParserState.finishFnDeclaration(mark: SyntaxStreamBuilder.StartMark) {
	withBarrier(FN_SIGNATURE_BARRIER) {
		parseFnSignature(requireName = true)
	}

	if (current() == TokenKind.LeftBrace) {
		parseBlock()
	} else {
		expect(TokenKind.Semicolon)
	}

	finish(mark, NodeKind.FnDeclaration)
}

private fun ParserState.parseFnSignature(requireName: Boolean) {
	bump() // 'fn'

	if (requireName) {
		withBarrier(FN_NAME_BARRIER) {
			expect(TokenKind.Identifier)
		}
	} else {
		eat(TokenKind.Identifier)
	}

	parseParameterList()

	while (true) {
		when (current()) {
			TokenKind.AlignKeyword -> parseAlignment()
			TokenKind.AddrspaceKeyword -> parseAddrSpace()
			TokenKind.LinksectionKeyword -> parseLinkSection()
			TokenKind.CallconvKeyword -> parseCallConv()
			else -> break
		}
	}

	eat(TokenKind.ExclamationMark)
	parseTypeExpression()
}

private fun ParserState.parseParameterList() = node(NodeKind.ParameterList) {
	inParentheses {
		repeatUntil(stop = RIGHT_PAREN, syncOn = PARAM_START) {
			if (current() !in PARAM_START) return@repeatUntil
			withBarrier(COMMA) {
				parseParameter()
			}
			eatOrExpectComma(PARAM_START)
		}
	}
}

private fun ParserState.parseParameter() = node(NodeKind.Parameter) {
	if (eat(TokenKind.Ellipsis)) return@node

	while (current() == TokenKind.DocComment) {
		bump()
	}

	while (current() == TokenKind.NoaliasKeyword || current() == TokenKind.ComptimeKeyword) {
		bump()
	}

	if ((current() == TokenKind.Identifier || current() == TokenKind.BlankIdentifier) &&
		peek(1) == TokenKind.Colon
	) {
		bump() // parameter name
		bump() // ':'
	}

	if (!eat(TokenKind.AnytypeKeyword)) {
		parseTypeExpression()
	}
}