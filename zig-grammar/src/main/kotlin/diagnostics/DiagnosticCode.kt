package com.zigocracy.sdk.zig.diagnostics

import com.zigocracy.sdk.zig.syntax.TokenKind

sealed interface DiagnosticCode {
	val severity: DiagnosticSeverity

	public enum class NumberError(
		override val severity: DiagnosticSeverity = DiagnosticSeverity.Error
	) : DiagnosticCode {
		LeadingZero(DiagnosticSeverity.Error),
		MissingDigitAfterBase(DiagnosticSeverity.Error),
		InvalidDigit(DiagnosticSeverity.Error),
		MalformedUnderscore(DiagnosticSeverity.Error),
		MultipleDecimalPoints(DiagnosticSeverity.Error),
		MissingExponentDigits(DiagnosticSeverity.Error);
	}

	public enum class StringError(
		override val severity: DiagnosticSeverity = DiagnosticSeverity.Error
	) : DiagnosticCode {
		UnterminatedString,
		UnknownEscapeSequence,
		MalformedHexEscape,
		MalformedUnicodeEscape;
	}

	public enum class CharError(
		override val severity: DiagnosticSeverity = DiagnosticSeverity.Error
	) : DiagnosticCode {
		UnterminatedChar,
		EmptyCharLiteral,
		OverlongCharLiteral;
	}

	public enum class CommentError(
		override val severity: DiagnosticSeverity = DiagnosticSeverity.Error
	) : DiagnosticCode {
		AmbiguousCommentStyle(DiagnosticSeverity.Warning);
	}

	/**
	 * Syntax diagnostics reported when the structure of Zig source code is invalid or incomplete.
	 *
	 * Variants carry structured [TokenKind] payloads when a specific token is involved, so callers
	 * can inspect the token directly and each [DiagnosticLocalizer] can phrase messages naturally
	 * in its own language.
	 */
	public sealed interface ParserError : DiagnosticCode {
		override val severity: DiagnosticSeverity get() = DiagnosticSeverity.Error

		@JvmRecord
		data class ExpectedToken(val expected: TokenKind) : ParserError

		data object ExpectedDeclaration : ParserError

		data object ExpectedExpression : ParserError

		@JvmRecord
		data class UnexpectedToken(val found: TokenKind) : ParserError

		@JvmRecord
		data class AmbiguousPrecedence(val left: TokenKind, val right: TokenKind) : ParserError

		@JvmRecord
		data class UnchainableOperator(val operator: TokenKind) : ParserError

		@JvmRecord
		data class MismatchedBinaryOperatorWhitespace(val operator: TokenKind) : ParserError

		data object InvalidLogicalAnd : ParserError

		@JvmRecord
		data class CompoundDestructuringAssignment(val operator: TokenKind) : ParserError
	}

	/**
	 * Diagnostics reported when a syntactically parsed expression violates ZON rules.
	 */
	public sealed interface ZonError : DiagnosticCode {
		override val severity: DiagnosticSeverity get() = DiagnosticSeverity.Error

		data object UnsupportedExpression : ZonError

		data object NegativeZero : ZonError

		data object NegativeNaN : ZonError

		data object NullByteInIdentifier : ZonError

		@JvmRecord
		data class DuplicateField(val name: String) : ZonError

		data object MixedContainerEntries : ZonError

		data object InvalidUtf8String : ZonError
	}

	/**
	 * Diagnostics reported when projecting a parsed Zig
	 * [SyntaxStream][com.zigocracy.sdk.zig.syntax.SyntaxStream] into the Zig AST.
	 */
	sealed interface ZigAstError : DiagnosticCode {
		override val severity: DiagnosticSeverity get() = DiagnosticSeverity.Error

		data object NullByteInIdentifier : ZigAstError

		data object InvalidUtf8Identifier : ZigAstError

		data object FloatExponentOutOfRange : ZigAstError

		data object FnTypeNamed : ZigAstError

		data object FnTypeAlignment : ZigAstError

		data object FnTypeAddrSpace : ZigAstError

		data object FnTypeLinkSection : ZigAstError

		data object FnTypeInferredErrorSet : ZigAstError

		data object StructBackingType : ZigAstError

		data object OpaqueLayout : ZigAstError

		data object OpaqueField : ZigAstError

		data object EnumLayout : ZigAstError

		data object EnumFieldMissingName : ZigAstError

		data object EnumFieldWithType : ZigAstError

		data object EnumFieldWithAlignment : ZigAstError

		data object EnumFieldComptime : ZigAstError

		data object DuplicateNonExhaustiveEnumMarker : ZigAstError

		data object NonExhaustiveEnumMarkerValue : ZigAstError

		data object NonExhaustiveEnumMarkerNotLast : ZigAstError

		data object UnionTagWithLayout : ZigAstError

		data object UnionFieldMissingName : ZigAstError

		data object UnionFieldComptime : ZigAstError

		data object MixedInitializerEntries : ZigAstError

		data object MultipleAsmClobbers : ZigAstError
	}
}