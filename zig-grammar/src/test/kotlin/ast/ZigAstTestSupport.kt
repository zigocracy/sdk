package com.zigocracy.sdk.zig.ast

import com.zigocracy.sdk.zig.ast.builder.ZigAstBuilder
import com.zigocracy.sdk.zig.diagnostics.DiagnosticCode
import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.parser.Parser
import com.zigocracy.sdk.zig.parser.ParserState
import com.zigocracy.sdk.zig.parser.rules.parseExpression
import com.zigocracy.sdk.zig.parser.rules.parseTypeExpression
import com.zigocracy.sdk.zig.syntax.NodeKind
import com.zigocracy.sdk.zig.text.impl.StringTextStream
import org.junit.jupiter.api.assertInstanceOf
import org.junit.jupiter.api.assertNotNull

internal fun parseAst(source: String): ZigDocument =
	Parser.parseSyntax(StringTextStream(source)).toZigAst(source)

internal fun parseExpr(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
	val state = ParserState(StringTextStream(source))
	val mark = state.startRoot()
	state.parseExpression()
	val stream = state.finishRoot(mark, NodeKind.File)
	return ZigAstBuilder(stream, source).buildRootExpression()
}

internal fun parseType(source: String): Pair<ZigExpression, List<SyntaxDiagnostic>> {
	val state = ParserState(StringTextStream(source))
	val mark = state.startRoot()
	state.parseTypeExpression()
	val stream = state.finishRoot(mark, NodeKind.File)
	return ZigAstBuilder(stream, source).buildRootExpression()
}

internal fun parseStatement(statement: String): Pair<ZigStatement, List<SyntaxDiagnostic>> {
	val source = "fn f() void { $statement }"
	val doc = parseAst(source)
	val fn = assertInstanceOf<ZigFnDeclaration>(doc.root.declarations.single())
	val body = fn.body
	assertNotNull(body)
	return body.statements.single() to doc.diagnostics
}

internal fun parseBodyStatement(statement: String): Pair<ZigExpression, List<DiagnosticCode>> {
	val source = "fn f() void { $statement }"
	val doc = parseAst(source)
	val fn = assertInstanceOf<ZigFnDeclaration>(doc.root.declarations.single())
	val body = fn.body
	assertNotNull(body)
	val stmt = assertInstanceOf<ZigStatement.Expression>(body.statements.single())
	return stmt.expression to doc.diagnostics.map { it.code }
}