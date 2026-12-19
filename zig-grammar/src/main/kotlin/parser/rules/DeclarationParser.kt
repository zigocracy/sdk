package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.TokenSet
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.syntax.SyntaxStreamBuilder
import com.zigocracy.sdk.zig.syntax.TokenKind

private val VAR_NAME_BARRIER = TokenSet.of(TokenKind.Colon, TokenKind.Assign, TokenKind.Semicolon)
private val VAR_TYPE_BARRIER = TokenSet.of(TokenKind.Assign, TokenKind.Semicolon)
private val VAR_INIT_BARRIER = TokenSet.of(TokenKind.Semicolon)

/**
 * Parses container-level doc comments and member declarations up to [stop] (or EOF).
 */
internal fun ParserState.parseContainerMembers(stop: TokenSet = TokenSet.EMPTY) {
	while (current() == TokenKind.TopLevelDocComment) {
		bump()
	}

	repeatUntil(stop = stop, syncOn = CONTAINER_MEMBER_SYNC) {
		parseContainerMember()
	}
}

private fun ParserState.parseContainerMember() {
	if (current() !in CONTAINER_MEMBER_SYNC) return

	val mark = start()

	while (current() == TokenKind.DocComment) {
		bump()
	}

	while (current() in VAR_DECL_MODIFIERS) {
		val modifier = bump()
		if (modifier == TokenKind.ExternKeyword) {
			eat(TokenKind.StringLiteral)
		}
	}

	when (current()) {
		TokenKind.ConstKeyword, TokenKind.VarKeyword -> finishVarDeclaration(mark)
		else -> {
			reportError(DiagnosticCode.ParserError.ExpectedDeclaration)
			finish(mark, NodeKind.PlaceholderDeclaration)
		}
	}
}

/**
 * Parses a block-local `const` or `var` declaration.
 */
internal fun ParserState.parseLocalVarDeclaration() {
	val mark = start()
	finishVarDeclaration(mark)
}

private fun ParserState.finishVarDeclaration(mark: SyntaxStreamBuilder.StartMark) {
	bump() // 'const' or 'var'

	withBarrier(VAR_NAME_BARRIER) {
		expect(TokenKind.Identifier)
	}

	if (eat(TokenKind.Colon)) {
		withBarrier(VAR_TYPE_BARRIER) {
			parseTypeExpression()
		}
	}

	if (eat(TokenKind.Assign)) {
		withBarrier(VAR_INIT_BARRIER) {
			parseExpression()
		}
	}

	expect(TokenKind.Semicolon)
	finish(mark, NodeKind.VarDeclaration)
}