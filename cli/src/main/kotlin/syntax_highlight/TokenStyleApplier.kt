package com.zigocracy.sdk.cli.syntax_highlight

import com.zigocracy.sdk.zig.diagnostics.SyntaxDiagnostic
import com.zigocracy.sdk.zig.syntax.TokenEvent
import com.zigocracy.sdk.zig.text.CodeUnits

internal object TokenStyleApplier {
	fun applyStyles(
		rawText: String,
		event: TokenEvent,
		tokenStartOffset: CodeUnits,
		diagnostics: List<SyntaxDiagnostic>,
		theme: SyntaxHighlightTheme
	): String {
		val baseStyle = theme.getSyntaxStyle(event.kind)
		if (rawText.isEmpty() || diagnostics.isEmpty()) {
			return baseStyle(rawText)
		}

		val tokenEndOffset = tokenStartOffset + rawText.length
		val overlapping = diagnostics.filter { diag ->
			if (diag.width == 0) {
				diag.startOffset in tokenStartOffset until tokenEndOffset ||
					(diag.startOffset == tokenEndOffset && !event.kind.isLayoutTrivia)
			} else {
				diag.startOffset < tokenEndOffset && diag.endOffset > tokenStartOffset
			}
		}

		if (overlapping.isEmpty()) {
			return baseStyle(rawText)
		}

		// Get diagnostics that point to more precise parts of token
		val visualDiagnostics = overlapping.sortedBy { it.startOffset }
		val primaryDiagnostic = overlapping.minBy { it.code.severity }
		val errorTokenStyle = baseStyle + theme.getDiagnosticUnderline(primaryDiagnostic.code)

		return buildString {
			var cursor = 0
			for (diag in visualDiagnostics) {
				val localStart = (diag.startOffset - tokenStartOffset).coerceIn(0, rawText.length)
				if (localStart > cursor) {
					val leftPart = rawText.substring(cursor, localStart)
					append(errorTokenStyle(leftPart))
					cursor = localStart
				}

				val errorPartStyle = theme.getDiagnosticUnderline(primaryDiagnostic.code) +
					theme.getDiagnosticBackgroundHighlight(diag.code)

				if (diag.width == 0) {
					val targetPos = localStart.coerceAtLeast(cursor)
					if (targetPos < rawText.length) {
						val errorPart = rawText.substring(targetPos, targetPos + 1)
						append(errorPartStyle(errorPart))
						cursor = targetPos + 1
					} else {
						append(errorPartStyle(" "))
						cursor = rawText.length
					}
				} else {
					val localEnd = (diag.endOffset - tokenStartOffset).coerceIn(cursor, rawText.length)
					if (localEnd > cursor) {
						val errorPart = rawText.substring(cursor, localEnd)
						append(errorPartStyle(errorPart))
						cursor = localEnd
					}
				}
			}

			if (cursor < rawText.length) {
				val rightPart = rawText.substring(cursor)
				append(errorTokenStyle(rightPart))
			}
		}
	}
}