package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.parser.rules.PrecedenceGroup.*
import com.zigocracy.sdk.zig.parser.rules.PrecedenceRelation.*
import com.zigocracy.sdk.zig.syntax.TokenKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class OperatorPrecedenceTest {

	@Nested
	inner class Arithmetic {

		@Test
		fun `multiplication and modulo bind tighter than addition`() {
			assertTighter(Multiply, Addition)
			assertTighter(Modulo, Addition)
		}

		@Test
		fun `modulo cannot chain or mix with multiplication`() {
			assertUnchainable(Modulo)
			assertAmbiguous(Multiply, Modulo)
		}
	}

	@Nested
	inner class Bitwise {

		@Test
		fun `same bitwise operators chain left-associatively`() {
			assertLeftAssociative(BitAnd, BitXor, BitOr)
		}

		@Test
		fun `different bitwise operators and shifts are ambiguous`() {
			assertAmbiguous(BitAnd, BitOr)
			assertAmbiguous(BitXor, BitOr)
			assertAmbiguous(BitShift, BitAnd)
			assertAmbiguous(BitShift, Addition)
		}

		@Test
		fun `shifts cannot be chained`() {
			assertUnchainable(BitShift)
		}
	}

	@Nested
	inner class ComparisonsAndLogical {

		@Test
		fun `arithmetic and bitwise bind tighter than comparisons`() {
			for (group in listOf(Multiply, Modulo, Addition, BitShift, BitAnd, BitXor, BitOr)) {
				assertTighter(group, Compare)
			}
		}

		@Test
		fun `comparisons cannot be chained`() {
			assertUnchainable(Compare)
		}

		@Test
		fun `comparisons bind tighter than logical operators`() {
			assertTighter(Compare, BoolAnd)
			assertTighter(Compare, BoolOr)
			assertTighter(Multiply, BoolAnd)
			assertTighter(BitAnd, BoolOr)
		}

		@Test
		fun `and and or chain with themselves but not each other`() {
			assertLeftAssociative(BoolAnd, BoolOr)
			assertAmbiguous(BoolAnd, BoolOr)
		}
	}

	@Nested
	inner class RecoveryOperators {

		@Test
		fun `orelse and catch only chain with themselves`() {
			assertLeftAssociative(OrElse, Catch)
			for (isolated in listOf(OrElse, Catch)) {
				for (other in PrecedenceGroup.entries) {
					if (other != isolated) assertAmbiguous(isolated, other)
				}
			}
		}
	}

	@Nested
	inner class StructuralInvariants {

		@Test
		fun `relation is antisymmetric for all distinct groups`() {
			for (left in PrecedenceGroup.entries) {
				for (right in PrecedenceGroup.entries) {
					if (left == right) continue
					val forward = left.relationTo(right)
					val reverse = right.relationTo(left)
					when (forward) {
						BindLeft -> assertEquals(BindRight, reverse, "$left vs $right")
						BindRight -> assertEquals(BindLeft, reverse, "$left vs $right")
						Ambiguous -> assertEquals(Ambiguous, reverse, "$left vs $right")
						Unchainable -> error("Distinct groups $left and $right must not be Unchainable")
					}
				}
			}
		}

		@Test
		fun `maps binary operator tokens and ignores non-binary tokens`() {
			assertEquals(Multiply, PrecedenceGroup.of(TokenKind.Repeat))
			assertEquals(Modulo, PrecedenceGroup.of(TokenKind.Percent))
			assertEquals(Addition, PrecedenceGroup.of(TokenKind.Concat))
			assertEquals(Catch, PrecedenceGroup.of(TokenKind.CatchKeyword))
			assertNull(PrecedenceGroup.of(TokenKind.Assign))
			assertNull(PrecedenceGroup.of(TokenKind.Identifier))
			assertNull(PrecedenceGroup.of(null))
		}
	}

	private fun assertTighter(higher: PrecedenceGroup, lower: PrecedenceGroup) {
		assertEquals(BindLeft, higher.relationTo(lower), "$higher should bind tighter than $lower")
		assertEquals(BindRight, lower.relationTo(higher), "$lower should bind looser than $higher")
	}

	private fun assertAmbiguous(left: PrecedenceGroup, right: PrecedenceGroup) {
		assertEquals(Ambiguous, left.relationTo(right), "$left vs $right should be ambiguous")
		assertEquals(Ambiguous, right.relationTo(left), "$right vs $left should be ambiguous")
	}

	private fun assertUnchainable(vararg groups: PrecedenceGroup) {
		for (group in groups) {
			assertEquals(Unchainable, group.relationTo(group), "$group should be unchainable")
		}
	}

	private fun assertLeftAssociative(vararg groups: PrecedenceGroup) {
		for (group in groups) {
			assertEquals(BindLeft, group.relationTo(group), "$group should chain left-associatively")
		}
	}
}