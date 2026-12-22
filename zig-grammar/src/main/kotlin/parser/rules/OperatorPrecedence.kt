package com.zigocracy.sdk.zig.parser.rules

import com.zigocracy.sdk.zig.syntax.TokenKind
import java.util.EnumSet

/**
 * Outcome of comparing two adjacent binary operators in Zig's partial operator precedence order.
 */
internal enum class PrecedenceRelation {
	/** The left operator binds tighter (or both share a left-associative group). */
	BindLeft,

	/** The right operator binds tighter and forms the right operand of the left operator. */
	BindRight,

	/** Both operators belong to a non-chaining group (for example `==`, `<<`, or `%`). */
	Unchainable,

	/** Neither operator has defined precedence over the other; parentheses are required. */
	Ambiguous,
}

/**
 * Binary operator precedence groups in Zig's partial precedence order.
 */
internal enum class PrecedenceGroup(private val isChainable: Boolean) {
	Multiply(isChainable = true),
	Modulo(isChainable = false),
	Addition(isChainable = true),
	BitShift(isChainable = false),
	BitAnd(isChainable = true),
	BitXor(isChainable = true),
	BitOr(isChainable = true),
	Compare(isChainable = false),
	BoolAnd(isChainable = true),
	BoolOr(isChainable = true),
	OrElse(isChainable = true),
	Catch(isChainable = true);

	/**
	 * Returns how this enclosing operator group relates to an upcoming [right] operator group.
	 */
	fun relationTo(right: PrecedenceGroup): PrecedenceRelation = when {
		this == right -> if (isChainable) PrecedenceRelation.BindLeft else PrecedenceRelation.Unchainable
		right in looserGroups[ordinal] -> PrecedenceRelation.BindLeft
		this in looserGroups[right.ordinal] -> PrecedenceRelation.BindRight
		else -> PrecedenceRelation.Ambiguous
	}

	companion {
		private val looserGroups: Array<EnumSet<PrecedenceGroup>> = buildLooserGroups()

		private fun buildLooserGroups(): Array<EnumSet<PrecedenceGroup>> {
			val looser = Array(entries.size) { EnumSet.noneOf(PrecedenceGroup::class.java) }

			fun PrecedenceGroup.bindsTighterThan(vararg groups: PrecedenceGroup) {
				looser[ordinal].addAll(groups)
			}

			Multiply.bindsTighterThan(Addition)
			Modulo.bindsTighterThan(Addition)
			Addition.bindsTighterThan(Compare)
			BitShift.bindsTighterThan(Compare)
			BitAnd.bindsTighterThan(Compare)
			BitXor.bindsTighterThan(Compare)
			BitOr.bindsTighterThan(Compare)
			Compare.bindsTighterThan(BoolAnd, BoolOr)

			// Compute the transitive closure of the precedence DAG once at class load.
			for (mid in entries) {
				for (group in entries) {
					if (mid in looser[group.ordinal]) {
						looser[group.ordinal].addAll(looser[mid.ordinal])
					}
				}
			}

			return looser
		}

		/**
		 * Maps a binary operator [TokenKind] to its [PrecedenceGroup], or `null` if [kind] is not
		 * a binary operator.
		 */
		fun of(kind: TokenKind?): PrecedenceGroup? = when (kind) {
			TokenKind.Asterisk,
			TokenKind.AsteriskWrap,
			TokenKind.AsteriskSaturate,
			TokenKind.Slash,
			TokenKind.ErrorSetMerge,
			TokenKind.Repeat -> Multiply

			TokenKind.Percent -> Modulo

			TokenKind.Plus,
			TokenKind.Minus,
			TokenKind.PlusWrap,
			TokenKind.MinusWrap,
			TokenKind.PlusSaturate,
			TokenKind.MinusSaturate,
			TokenKind.Concat -> Addition

			TokenKind.Shl,
			TokenKind.Shr,
			TokenKind.ShlSaturate -> BitShift

			TokenKind.BitwiseAnd -> BitAnd
			TokenKind.BitwiseXor -> BitXor
			TokenKind.BitwiseOr -> BitOr

			TokenKind.Equals,
			TokenKind.NotEquals,
			TokenKind.LessThan,
			TokenKind.LessEqual,
			TokenKind.GreaterThan,
			TokenKind.GreaterEqual -> Compare

			TokenKind.AndKeyword -> BoolAnd
			TokenKind.OrKeyword -> BoolOr
			TokenKind.OrelseKeyword -> OrElse
			TokenKind.CatchKeyword -> Catch

			else -> null
		}
	}
}