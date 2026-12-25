package com.example.cleannotes.workspace

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** web-model.json holds what the web's own sheets-model.ts answers; the phone must say the same. */
class SheetsTest {
	private val web = Json.parseToJsonElement(
		checkNotNull(javaClass.getResource("/sheets/web-model.json")).readText()
	).jsonObject
	private fun list(name: String) = web.getValue(name).jsonArray.map { it.jsonObject }
	private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
	private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
	private fun format(name: String) = ColumnFormat.entries.first { it.name.lowercase() == name }
	private fun expected(json: JsonElement): Any? = when {
		json is JsonNull -> null
		json is JsonObject -> CellError(json.text("e"))
		json.jsonPrimitive.isString -> json.jsonPrimitive.content
		else -> json.jsonPrimitive.booleanOrNull ?: json.jsonPrimitive.double
	}
	private fun plain(name: String) = web.getValue(name).jsonObject.mapValues { it.value.jsonPrimitive.content }

	@Test
	fun formulasGiveWhatTheWebGives() {
		val wrong = mutableListOf<String>()
		for (case in list("evals")) {
			val formula = case.text("f")
			val evaluator = SheetEvaluator(Sheet("x", 20, true, List(6) { SheetColumn() }, plain("data") + ("E5" to formula)))
			val value = evaluator.value("E5")
			val want = expected(case.getValue("v"))
			val same = if (value is Double && want is Double) value == want || Math.abs(value - want) < 1e-12 else value == want
			if (!same) wrong += "$formula → $value, web $want"
			if (displayValue(value) != case.text("d")) wrong += "$formula shows ${displayValue(value)}, web ${case.text("d")}"
			if (displayValue(value, ColumnFormat.CURRENCY) != case.text("c")) wrong += "$formula € ${displayValue(value, ColumnFormat.CURRENCY)}, web ${case.text("c")}"
		}
		assertEquals("", wrong.joinToString("\n"))
		val circular = SheetEvaluator(Sheet("x", 5, true, List(3) { SheetColumn() }, mapOf("A1" to "=B1", "B1" to "=A1", "C1" to "=C1+1")))
		assertEquals(web.getValue("circ").jsonArray.map(::expected), listOf("A1", "B1", "C1").map(circular::value))
	}

	@Test
	fun numbersAreReadAndWrittenAsOnTheWeb() {
		val wrong = mutableListOf<String>()
		for (case in list("numbers")) {
			val got = parseNumber(case.text("r"))
			val want = expected(case.getValue("v")) as Double?
			if (got != want) wrong += "read '${case.text("r")}' → $got, web $want"
		}
		for (case in list("formats")) {
			val got = formatNumber(case.getValue("v").jsonPrimitive.double, format(case.text("f")))
			if (got != case.text("d")) wrong += "write ${case["v"]} ${case.text("f")} → $got, web ${case.text("d")}"
		}
		assertEquals("", wrong.joinToString("\n"))
	}

	@Test
	fun copyingInsertingAndDeletingRewriteReferencesAsOnTheWeb() {
		for (case in list("translate"))
			assertEquals(case.text("o"), translateFormula(case.text("f"), case.int("r"), case.int("c")))
		for (case in list("shift")) {
			val axis = if (case.text("a") == "row") SheetAxis.ROW else SheetAxis.COLUMN
			assertEquals("$case", case.text("o"), shiftFormula(case.text("f"), axis, case.int("at"), case.int("n")))
		}
		val debts = Json.decodeFromJsonElement<Sheet>(web.getValue("debts"))
		assertEquals(plain("shifted"), shiftCells(debts.cells, SheetAxis.COLUMN, 1, 1))
	}

	@Test
	fun templatesAndFilesMatchTheWeb() {
		for ((template, name) in listOf(SheetTemplate.BLANK to "blank", SheetTemplate.DEBTS to "debts", SheetTemplate.EXPENSES to "expenses"))
			assertEquals(Json.decodeFromJsonElement<Sheet>(web.getValue("templates").jsonObject.getValue(name)), template.sheet("X"))
		val debts = Json.decodeFromJsonElement<Sheet>(web.getValue("debts"))
		val values = SheetEvaluator(debts)
		for ((key, shown) in plain("debtsShown")) {
			val (col, row) = parseKey(key)!!
			assertEquals(key, shown, values.display(col, row))
		}
		for (case in list("csv"))
			assertEquals(case.getValue("o").jsonArray.map { row -> row.jsonArray.map { it.jsonPrimitive.content } }, parseDelimited(case.text("t")))
		val imported = importSheet("Banco", "Fecha;Importe\n01/02/2026;1,5\n")
		assertEquals("1,5", imported.cells["B2"])
		assertTrue(imported.toCsv().endsWith("Fecha;Importe\r\n01/02/2026;1,5"))
	}
}
