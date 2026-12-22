package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class TokenSetTest {

	@Nested
	inner class Membership {

		@Test
		fun `empty set is empty and rejects every token kind and null`() {
			assertTrue(TokenSet.EMPTY.isEmpty)
			assertTrue(TokenSet.of().isEmpty)
			assertEquals(TokenSet.EMPTY, TokenSet.of())
			assertFalse(null in TokenSet.EMPTY)

			for (kind in TokenKind.entries) {
				assertFalse(kind in TokenSet.EMPTY, "Expected $kind not to be in EMPTY")
			}
		}

		@Test
		fun `contains only the specified token kinds and always rejects null`() {
			val set = TokenSet.of(
				TokenKind.ConstKeyword,
				TokenKind.VarKeyword,
				TokenKind.Semicolon,
				TokenKind.ConstKeyword,
			)

			assertFalse(set.isEmpty)
			assertTrue(TokenKind.ConstKeyword in set)
			assertTrue(TokenKind.VarKeyword in set)
			assertTrue(TokenKind.Semicolon in set)
			assertFalse(TokenKind.FnKeyword in set)
			assertFalse(null in set)
		}
	}

	@Nested
	inner class SetAlgebra {

		@Test
		fun `adding tokens or sets produces a union without mutating either operand`() {
			val left = TokenSet.of(TokenKind.ConstKeyword)
			val right = TokenSet.of(TokenKind.PubKeyword, TokenKind.Semicolon)

			val combined = left + TokenKind.VarKeyword + right

			assertEquals(TokenSet.of(TokenKind.ConstKeyword), left)
			assertEquals(TokenSet.of(TokenKind.PubKeyword, TokenKind.Semicolon), right)

			assertTrue(TokenKind.ConstKeyword in combined)
			assertTrue(TokenKind.VarKeyword in combined)
			assertTrue(TokenKind.PubKeyword in combined)
			assertTrue(TokenKind.Semicolon in combined)
			assertFalse(TokenKind.FnKeyword in combined)
		}

		@Test
		fun `removing tokens or sets produces a difference without mutating either operand`() {
			val full = TokenSet.of(TokenKind.Identifier, TokenKind.Colon, TokenKind.Semicolon)
			val toRemove = TokenSet.of(TokenKind.Semicolon, TokenKind.FnKeyword)

			val narrowed = full - TokenKind.Colon - toRemove

			assertEquals(TokenSet.of(TokenKind.Identifier, TokenKind.Colon, TokenKind.Semicolon), full)
			assertEquals(TokenSet.of(TokenKind.Semicolon, TokenKind.FnKeyword), toRemove)
			assertEquals(TokenSet.of(TokenKind.Identifier), narrowed)

			val emptied = narrowed - TokenKind.Identifier
			assertTrue(emptied.isEmpty)
			assertEquals(TokenSet.EMPTY, emptied)
		}

		@Test
		fun `sets with the same elements are equal regardless of construction order`() {
			val fromOf = TokenSet.of(TokenKind.VarKeyword, TokenKind.ConstKeyword, TokenKind.VarKeyword)
			val fromPlus = TokenSet.EMPTY + TokenKind.ConstKeyword + TokenKind.VarKeyword
			val different = TokenSet.of(TokenKind.ConstKeyword)

			assertEquals(fromOf, fromPlus)
			assertEquals(fromOf.hashCode(), fromPlus.hashCode())
			assertNotEquals(fromOf, different)
		}
		@Test
		fun `collection literals produce the same sets as TokenSet of`() {
			val empty: TokenSet = []
			val literal: TokenSet = [TokenKind.ConstKeyword, TokenKind.VarKeyword]

			assertEquals(TokenSet.EMPTY, empty)
			assertEquals(TokenSet.of(TokenKind.ConstKeyword, TokenKind.VarKeyword), literal)
		}
	}
}