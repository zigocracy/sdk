package com.zigocracy.sdk.zig.diagnostics

private val DIAGNOSTIC_ORDER: Comparator<SyntaxDiagnostic> = Comparator { a, b ->
	val byStart = a.startOffset.compareTo(b.startOffset)
	if (byStart != 0) byStart else a.width.compareTo(b.width)
}

/**
 * Combines two diagnostic lists into a single list ordered by `(startOffset, width)`.
 *
 * Diagnostics that share the same span preserve their original order, with items from [first]
 * placed before items from [second]. When one input is empty and the other is already in order,
 * that list is returned directly without copying.
 */
fun mergeDiagnostics(
	first: List<SyntaxDiagnostic>,
	second: List<SyntaxDiagnostic>,
): List<SyntaxDiagnostic> {
	if (second.isEmpty()) return ensureSorted(first)
	if (first.isEmpty()) return ensureSorted(second)
	return ArrayList<SyntaxDiagnostic>(first.size + second.size).apply {
		addAll(first)
		addAll(second)
		sortWith(DIAGNOSTIC_ORDER)
	}
}

private fun ensureSorted(list: List<SyntaxDiagnostic>): List<SyntaxDiagnostic> {
	for (i in 1 until list.size) {
		if (DIAGNOSTIC_ORDER.compare(list[i - 1], list[i]) > 0) {
			return ArrayList(list).apply { sortWith(DIAGNOSTIC_ORDER) }
		}
	}
	return list
}