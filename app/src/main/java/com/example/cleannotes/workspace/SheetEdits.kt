package com.example.cleannotes.workspace

/** Changes to a [Sheet], each giving a new one that is still within what the web accepts. */

fun Sheet.raw(col: Int, row: Int): String = cells[cellKey(col, row)].orEmpty()

fun Sheet.withCell(col: Int, row: Int, raw: String): Sheet = withCells(mapOf((col to row) to raw))

fun Sheet.withCells(values: Map<Pair<Int, Int>, String>): Sheet {
	val next = LinkedHashMap(cells)
	for ((cell, raw) in values) {
		val (col, row) = cell
		if (col !in columns.indices || row !in 0 until rows) continue
		val key = cellKey(col, row)
		if (raw.isBlank()) next.remove(key) else next[key] = raw.clip(SheetLimits.CELL_LENGTH)
	}
	require(next.size <= SheetLimits.CELLS) { "La hoja admite hasta ${SheetLimits.CELLS} celdas con contenido." }
	return if (next == cells) this else copy(cells = next)
}

fun Sheet.insertRows(at: Int, count: Int = 1): Sheet {
	val added = count.coerceAtMost(SheetLimits.ROWS - rows)
	if (added <= 0) return this
	return copy(rows = rows + added, cells = shiftCells(cells, SheetAxis.ROW, at, added))
}

fun Sheet.deleteRow(at: Int): Sheet =
	if (rows <= 1) this else copy(rows = rows - 1, cells = shiftCells(cells, SheetAxis.ROW, at, -1))

/** The new column looks like the one it was added next to. */
fun Sheet.insertColumn(at: Int): Sheet {
	if (columns.size >= SheetLimits.COLUMNS) return this
	val like = columns[(at - 1).coerceIn(columns.indices)]
	return copy(
		columns = columns.toMutableList().apply { add(at, like) },
		cells = shiftCells(cells, SheetAxis.COLUMN, at, 1),
	)
}

fun Sheet.deleteColumn(at: Int): Sheet =
	if (columns.size <= 1) this
	else copy(
		columns = columns.filterIndexed { index, _ -> index != at },
		cells = shiftCells(cells, SheetAxis.COLUMN, at, -1),
	)

fun Sheet.withColumn(at: Int, transform: (SheetColumn) -> SheetColumn): Sheet =
	copy(columns = columns.mapIndexed { index, column ->
		if (index == at) transform(column).let { it.copy(width = it.width.coerceIn(40, 600)) } else column
	})

/** Writes copied text from ([col], [row]) on, growing the sheet downwards when it needs more rows. */
fun Sheet.paste(col: Int, row: Int, text: String): Sheet {
	val lines = if ('\t' in text || '\n' in text.trimEnd('\n', '\r')) parseDelimited(text) else listOf(listOf(text))
	val grown = copy(rows = maxOf(rows, minOf(SheetLimits.ROWS, row + lines.size)))
	return grown.withCells(buildMap {
		lines.forEachIndexed { r, line -> line.forEachIndexed { c, value -> put((col + c) to (row + r), value) } }
	})
}

/** The table a phone fills in as a form: the headed columns that follow each other from the first. */
val Sheet.formColumns: List<Int>
	get() {
		if (headerRow) {
			val headed = columns.indices.takeWhile { raw(it, 0).isNotBlank() }
			if (headed.isNotEmpty()) return headed
		}
		val last = cells.keys.mapNotNull(::parseKey).maxOfOrNull { it.first } ?: 3
		return (0..last.coerceIn(0, minOf(columns.lastIndex, 11))).toList()
	}

fun Sheet.columnTitle(col: Int): String {
	if (headerRow) raw(col, 0).takeIf { it.isNotBlank() }?.let { header ->
		return if (header.startsWith("=")) SheetEvaluator(this).display(col, 0) else header
	}
	return "Columna ${columnName(col)}"
}

/** The first row after the last one with something typed in it; formulas alone do not count. */
fun Sheet.nextFormRow(): Int {
	val form = formColumns.toHashSet()
	val last = cells.entries.mapNotNull { (key, raw) ->
		parseKey(key)?.takeIf { it.first in form && !raw.startsWith("=") }?.second
	}.maxOrNull() ?: -1
	return maxOf(last + 1, if (headerRow) 1 else 0)
}

/** The formula of a cell, or the one it would have if the column's formula above reached down to it. */
fun Sheet.formulaFor(col: Int, row: Int): String? {
	val own = raw(col, row)
	if (own.startsWith("=")) return own
	if (own.isNotBlank()) return null
	val first = if (headerRow) 1 else 0
	for (above in row - 1 downTo first) {
		val raw = raw(col, above)
		if (raw.startsWith("=")) return translateFormula(raw, row - above, 0)
		if (raw.isNotBlank()) return null
	}
	return null
}

/** Saves a form: what was typed, and the column formulas the row was missing. */
fun Sheet.withFormRow(row: Int, values: Map<Int, String>): Sheet {
	require(row < SheetLimits.ROWS) { "La hoja ya tiene ${SheetLimits.ROWS} filas, el máximo." }
	val grown = if (row < rows) this else copy(rows = row + 1)
	val formulas = formColumns.filter { it !in values }.mapNotNull { col -> formulaFor(col, row)?.let { (col to row) to it } }
	return grown.withCells(values.mapKeys { (col, _) -> col to row } + formulas)
}

/** What this column tends to say, so a repeated name is a tap away. */
fun Sheet.suggestions(col: Int, limit: Int = 5): List<String> {
	if (columns[col].format !in listOf(ColumnFormat.AUTO, ColumnFormat.TEXT)) return emptyList()
	return (if (headerRow) 1 until rows else 0 until rows)
		.map { raw(col, it).trim() }
		.filter { it.length in 1..40 && !it.startsWith("=") && parseNumber(it) == null }
		.groupingBy { it }.eachCount().filterValues { it > 1 }
		.entries.sortedByDescending { it.value }.take(limit).map { it.key }
}

/** Closes the parentheses a formula left open, which is easy to miss on a phone. */
fun closeFormula(raw: String): String {
	if (!raw.startsWith("=")) return raw
	var open = 0
	var quoted = false
	for (char in raw) when {
		char == '"' -> quoted = !quoted
		quoted -> {}
		char == '(' -> open++
		char == ')' -> open--
	}
	return if (quoted || open <= 0) raw else raw + ")".repeat(open)
}

/** Whether a reference can go at [cursor]: right after an operator, a separator or an opening. */
fun acceptsReference(formula: String, cursor: Int): Boolean =
	formula.startsWith("=") && cursor > 0 && formula.take(cursor).trimEnd().lastOrNull()?.let { it in "=(;,+-*/<>&^:" } == true &&
		formula.take(cursor).count { it == '"' } % 2 == 0
