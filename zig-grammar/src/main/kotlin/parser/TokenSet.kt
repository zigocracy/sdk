package com.zigocracy.sdk.zig.parser

import com.zigocracy.sdk.zig.syntax.TokenKind
import java.util.EnumSet

/**
 * Immutable set of [TokenKind] values used by grammar rules for lookahead checks and error
 * recovery.
 *
 * Build sets with collection literals (`[TokenKind.PubKeyword, ...]`) or [TokenSet.of], and
 * combine or narrow them with `+` and `-`:
 * ```kotlin
 * val modifiers: TokenSet = [TokenKind.PubKeyword, TokenKind.ExternKeyword]
 * val withoutPub = modifiers - TokenKind.PubKeyword
 * ```
 */
internal class TokenSet private constructor(
	private val bits: EnumSet<TokenKind>,
) {
	val isEmpty: Boolean get() = bits.isEmpty()

	/**
	 * Checks whether [kind] belongs to this set. Always returns `false` for `null`.
	 */
	operator fun contains(kind: TokenKind?): Boolean = kind != null && kind in bits

	/**
	 * Returns a new set containing all token kinds from this set and [other].
	 */
	operator fun plus(other: TokenSet): TokenSet =
		TokenSet(bits.clone().apply { addAll(other.bits) })

	/**
	 * Returns a new set containing all token kinds from this set and [kind].
	 */
	operator fun plus(kind: TokenKind): TokenSet =
		TokenSet(bits.clone().apply { add(kind) })

	/**
	 * Returns a new set containing all token kinds from this set except those in [other].
	 */
	operator fun minus(other: TokenSet): TokenSet =
		TokenSet(bits.clone().apply { removeAll(other.bits) })

	/**
	 * Returns a new set containing all token kinds from this set except [kind].
	 */
	operator fun minus(kind: TokenKind): TokenSet =
		TokenSet(bits.clone().apply { remove(kind) })

	override fun equals(other: Any?): Boolean =
		this === other || (other is TokenSet && bits == other.bits)

	override fun hashCode(): Int = bits.hashCode()

	override fun toString(): String = "TokenSet$bits"

	companion object {
		val EMPTY: TokenSet = TokenSet(EnumSet.noneOf(TokenKind::class.java))

		/**
		 * Creates a [TokenSet] containing the given [kinds].
		 */
		operator fun of(vararg kinds: TokenKind): TokenSet {
			if (kinds.isEmpty()) return EMPTY
			val bits = EnumSet.noneOf(TokenKind::class.java)
			for (kind in kinds) {
				bits.add(kind)
			}
			return TokenSet(bits)
		}
	}
}