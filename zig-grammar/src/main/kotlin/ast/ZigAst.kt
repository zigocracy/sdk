package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.ast.builder.ZigAstBuilder
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.syntax.SyntaxStream
import com.zigocracy.sdk.zig.text.CodeUnits

/**
 * Typed, error-tolerant Abstract Syntax Tree of a parsed Zig document together with its diagnostics.
 *
 * Project a [SyntaxStream] into a [ZigDocument] with [SyntaxStream.toZigAst]:
 *
 * ```kotlin
 * val stream = Parser.parseSyntax(StringTextStream(source))
 * val document = stream.toZigAst(source)
 * ```
 *
 * Every AST node implements [ZigNode] and carries its exact span in [CodeUnits]. Layout trivia is
 * omitted, grouping parentheses are unwrapped, and literals and quoted identifiers are decoded into
 * JVM values.
 *
 * [diagnostics] holds every lexer and parser diagnostic from the source [SyntaxStream], followed
 * by any [ZigAstError][com.zigocracy.sdk.zig.diagnostics.DiagnosticCode.ZigAstError] reported
 * during projection.
 *
 * @see SyntaxStream.toZigAst
 */
@JvmRecord
data class ZigDocument(
	val root: ZigFile,
	val diagnostics: List<SyntaxDiagnostic>,
)

/**
 * Root container of a parsed Zig source file.
 *
 * In Zig, a source file acts as an implicit `struct`, so it may hold both [declarations] and struct
 * [fields] alongside file-level `//!` doc comments.
 */
@JvmRecord
data class ZigFile(
	val topLevelDocComments: List<String>,
	val declarations: List<ZigDeclaration>,
	val fields: List<ZigStructField>,
	override val startOffset: CodeUnits,
	override val width: CodeUnits,
) : ZigNode

/**
 * Projects this [SyntaxStream] into a typed, error-tolerant [ZigDocument].
 *
 * @param source The original source text that produced this stream.
 */
fun SyntaxStream.toZigAst(source: CharSequence): ZigDocument =
	ZigAstBuilder(this, source).buildDocument()