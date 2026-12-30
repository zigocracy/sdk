package com.zigocracy.sdk.lsp.analysis

import com.zigocracy.sdk.engine.parse.ParsedContent
import com.zigocracy.sdk.engine.parse.collectSyntaxDiagnostics
import com.zigocracy.sdk.zig.ZigVersion
import com.zigocracy.sdk.zig.diagnostics.DiagnosticPresentation
import com.zigocracy.sdk.zig.diagnostics.EnglishDiagnosticLocalizer
import org.eclipse.lsp4j.*
import com.zigocracy.sdk.zig.diagnostics.DiagnosticSeverity as ZigSeverity
import org.eclipse.lsp4j.DiagnosticSeverity as LspSeverity

internal class LspDiagnosticCollector(
	private val content: ParsedContent,
	private val supportsRelatedInformation: Boolean
) {
	fun collectAndEncode(uri: String): List<Diagnostic> {
		val lspDiagnostics = mutableListOf<Diagnostic>()
		val lineMap = content.lineMap

		for (diag in collectSyntaxDiagnostics(content)) {
			val startCoords = lineMap.getCoordinates(diag.startOffset)
			val endCoords = lineMap.getCoordinates(diag.endOffset)

			val startPos = Position(startCoords.line - 1, startCoords.column - 1)
			val endPos = Position(endCoords.line - 1, endCoords.column - 1)
			val tokenRange = Range(startPos, endPos)

			val lspSeverity = mapSeverity(diag.code.severity)
			// TODO: Pass the active workspace ZigVersion instead of LATEST_STABLE.
			val presentation = EnglishDiagnosticLocalizer.localize(diag.code, ZigVersion.LATEST_STABLE)

			val diagnostic = if (supportsRelatedInformation) {
				encodeWithRelatedInformation(tokenRange, lspSeverity, presentation, uri)
			} else {
				encodeWithMergedMessage(tokenRange, lspSeverity, presentation)
			}

			lspDiagnostics.add(diagnostic)
		}
		return lspDiagnostics
	}

	private fun encodeWithRelatedInformation(
		tokenRange: Range,
		lspSeverity: LspSeverity,
		presentation: DiagnosticPresentation,
		uri: String
	): Diagnostic {
		val diagnostic = Diagnostic(tokenRange, presentation.message).apply {
			severity = lspSeverity
			source = "zigocracy"
		}

		val related = buildList {
			presentation.note?.let { noteText ->
				add(DiagnosticRelatedInformation(Location(uri, tokenRange), "Note: $noteText"))
			}
			presentation.help?.let { helpText ->
				add(DiagnosticRelatedInformation(Location(uri, tokenRange), "Help: $helpText"))
			}
		}
		if (related.isNotEmpty()) {
			diagnostic.relatedInformation = related
		}

		return diagnostic
	}

	private fun encodeWithMergedMessage(
		tokenRange: Range,
		lspSeverity: LspSeverity,
		presentation: DiagnosticPresentation
	): Diagnostic {
		val formattedMessage = buildString {
			append(presentation.message)
			presentation.note?.let { noteText ->
				appendLine()
				append("Note: ")
				append(noteText)
			}
			presentation.help?.let { helpText ->
				appendLine()
				append("Help: ")
				append(helpText)
			}
		}

		return Diagnostic(tokenRange, formattedMessage).apply {
			severity = lspSeverity
			source = "zigocracy"
		}
	}
}

private fun mapSeverity(severity: ZigSeverity): LspSeverity = when (severity) {
	ZigSeverity.Error -> LspSeverity.Error
	ZigSeverity.Warning -> LspSeverity.Warning
}