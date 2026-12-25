package com.example.cleannotes.workspace

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.truncate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Spreadsheets as Clean Mind Web keeps them: cells hold the text the user typed and values are
 * worked out on demand. The rules mirror the web's sheets-model.ts, checked against its output.
 */
@Serializable
enum class ColumnFormat(val label: String) {
	@SerialName("auto") AUTO("Automático"),
	@SerialName("text") TEXT("Texto"),
	@SerialName("number") NUMBER("Número"),
	@SerialName("currency") CURRENCY("Moneda (€)"),
	@SerialName("percent") PERCENT("Porcentaje"),
	@SerialName("date") DATE("Fecha"),
}

@Serializable
data class SheetColumn(val width: Int = 120, val format: ColumnFormat = ColumnFormat.AUTO)

@Serializable
data class Sheet(
	val name: String,
	val rows: Int,
	val headerRow: Boolean = true,
	val columns: List<SheetColumn>,
	val cells: Map<String, String> = emptyMap(),
)

object SheetLimits {
	const val ROWS = 2000
	const val COLUMNS = 52
	const val CELLS = 30000
	const val CELL_LENGTH = 4000
	const val NAME = 120
}

/** Numbers are [Double], text [String], logic [Boolean]; blank cells are null. */
data class CellError(val code: String) {
	override fun toString() = code
}

private class FormulaFailure(val error: CellError) : Exception(error.code, null, false, false)

private fun failure(code: String = "#ERROR!") = FormulaFailure(CellError(code))

fun columnName(index: Int): String {
	var name = ""
	var n = index + 1
	while (n > 0) {
		name = ('A' + (n - 1) % 26) + name
		n = (n - 1) / 26
	}
	return name
}

fun columnIndex(name: String): Int = name.uppercase().fold(0) { n, c -> n * 26 + (c - 'A') + 1 } - 1

fun cellKey(col: Int, row: Int) = "${columnName(col)}${row + 1}"

private val KeyPattern = Regex("([A-Z]{1,2})(\\d{1,4})")

/** Column and row of a key such as "B12", both from zero. */
fun parseKey(key: String): Pair<Int, Int>? =
	KeyPattern.matchEntire(key)?.let { columnIndex(it.groupValues[1]) to it.groupValues[2].toInt() - 1 }

private val NumberSpace = Regex("[\\s\\u00A0\\u202F€$£]")
private val NumberShape = Regex("[+-]?(\\d[\\d.,]*|[.,]\\d+)")
private val EnglishThousands = Regex("[+-]?\\d{1,3}(,\\d{3}){2,}")
private val SpanishThousands = Regex("[+-]?\\d{1,3}(\\.\\d{3})+")

/** Reads numbers typed the Spanish way ("1.234,50 €", "12,5", "15%") or the English way ("12.5"). */
fun parseNumber(raw: String): Double? {
	var text = raw.replace(NumberSpace, "")
	if (text.isEmpty()) return null
	var scale = 1.0
	if (text.endsWith("%")) {
		scale = 0.01
		text = text.dropLast(1)
	}
	val negative = text.length >= 2 && text.startsWith("(") && text.endsWith(")")
	if (negative) text = text.substring(1, text.length - 1)
	if (!NumberShape.matches(text)) return null
	val comma = text.lastIndexOf(',')
	val dot = text.lastIndexOf('.')
	if (comma >= 0 && dot >= 0)
		text = if (comma > dot) text.replace(".", "").replaceFirst(",", ".") else text.replace(",", "")
	else if (comma >= 0)
		text = if (EnglishThousands.matches(text)) text.replace(",", "") else text.replaceFirst(",", ".")
	else if (SpanishThousands.matches(text)) text = text.replace(".", "")
	if (text.count { it == '.' || it == ',' } > 1) return null
	val value = (text.toDoubleOrNull() ?: return null) * scale
	return if (!value.isFinite()) null else if (negative) -value else value
}

fun literalValue(raw: String, format: ColumnFormat = ColumnFormat.AUTO): Any? {
	if (raw.isBlank()) return null
	if (format == ColumnFormat.TEXT) return raw
	return when (raw.trim().uppercase()) {
		"VERDADERO", "TRUE" -> true
		"FALSO", "FALSE" -> false
		else -> parseNumber(raw) ?: raw
	}
}

// ---------- Formula parser ----------

private sealed interface Node {
	data class Value(val v: Any) : Node
	data class Ref(val col: Int, val row: Int) : Node
	data class Range(val c1: Int, val r1: Int, val c2: Int, val r2: Int) : Node
	data class Call(val name: String, val args: List<Node>) : Node
	data class Binary(val op: String, val a: Node, val b: Node) : Node
	data class Negative(val a: Node) : Node
	data class Percent(val a: Node) : Node
}

private sealed interface Token {
	data class Leaf(val node: Node) : Token
	data class Name(val v: String) : Token
	data class Op(val v: String) : Token
}

private val CellRange = Regex("\\$?([A-Za-z]{1,2})\\$?(\\d{1,4}):\\$?([A-Za-z]{1,2})\\$?(\\d{1,4})(?![A-Za-z0-9_.(])")
private val CellRef = Regex("\\$?([A-Za-z]{1,2})\\$?(\\d{1,4})(?![A-Za-z0-9_.(:])")
private val ColumnRange = Regex("\\$?([A-Za-z]{1,2}):\\$?([A-Za-z]{1,2})(?![A-Za-z0-9_.(])")
private val Identifier = Regex("[A-Za-z_][A-Za-z0-9_.]*")
private val NumberToken = Regex("(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?")
private val DecimalComma = Regex(",\\d+")
private val ErrorToken = Regex("#[A-Z/0-9!?]+")
private val Quoted = Regex("\"[^\"]*\"")
private val Operators =
	listOf("<=", ">=", "<>", "+", "-", "*", "/", "^", "&", "=", "<", ">", "(", ")", ";", ",", "%")

/** The match starting exactly at [at]. Regex.matchAt only settled in later Kotlin versions. */
private fun Regex.sticky(text: String, at: Int): MatchResult? {
	val matcher = toPattern().matcher(text)
	// Transparent bounds let the lookahead see what follows, as it does in the web.
	matcher.region(at, text.length)
	return if (matcher.lookingAt()) find(text, at)?.takeIf { it.range.first == at } else null
}

private fun wordBefore(text: String, at: Int): Boolean {
	val c = text.getOrNull(at - 1) ?: return false
	return c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '$'
}

private fun range(a: Int, b: Int, r1: Int, r2: Int) = Node.Range(minOf(a, b), minOf(r1, r2), maxOf(a, b), maxOf(r1, r2))

private fun tokenize(source: String, maxRows: Int): List<Token> {
	val tokens = mutableListOf<Token>()
	// Spanish spreadsheets separate arguments with ";" and use "," for decimals.
	val semicolons = ';' in source.replace(Quoted, "")
	var depth = 0
	var i = 0
	while (i < source.length) {
		val char = source[i]
		if (char.isWhitespace()) {
			i++
			continue
		}
		if (char == '"') {
			val value = StringBuilder()
			i++
			while (true) {
				if (i >= source.length) throw failure()
				if (source[i] == '"') {
					if (source.getOrNull(i + 1) == '"') {
						value.append('"')
						i += 2
						continue
					}
					i++
					break
				}
				value.append(source[i++])
			}
			tokens += Token.Leaf(Node.Value(value.toString()))
			continue
		}
		if (char == '#') {
			val match = ErrorToken.sticky(source, i) ?: throw failure()
			tokens += Token.Leaf(Node.Value(CellError(match.value)))
			i += match.value.length
			continue
		}
		if (!wordBefore(source, i)) {
			val cells = CellRange.sticky(source, i)
			if (cells != null) {
				val (a, r1, b, r2) = cells.destructured
				tokens += Token.Leaf(range(columnIndex(a), columnIndex(b), r1.toInt() - 1, r2.toInt() - 1))
				i += cells.value.length
				continue
			}
			val cell = CellRef.sticky(source, i)
			if (cell != null) {
				val (col, row) = cell.destructured
				tokens += Token.Leaf(Node.Ref(columnIndex(col), row.toInt() - 1))
				i += cell.value.length
				continue
			}
			val columns = ColumnRange.sticky(source, i)
			if (columns != null) {
				val (a, b) = columns.destructured
				tokens += Token.Leaf(range(columnIndex(a), columnIndex(b), 0, maxRows - 1))
				i += columns.value.length
				continue
			}
		}
		val number = NumberToken.sticky(source, i)
		if (number != null) {
			var text = number.value
			i += text.length
			val decimal = DecimalComma.sticky(source, i)
			if (decimal != null && '.' !in text && (semicolons || depth == 0)) {
				text += "." + decimal.value.drop(1)
				i += decimal.value.length
			}
			tokens += Token.Leaf(Node.Value(text.toDoubleOrNull() ?: Double.NaN))
			continue
		}
		val word = Identifier.sticky(source, i)
		if (word != null) {
			tokens += Token.Name(word.value.uppercase())
			i += word.value.length
			continue
		}
		val op = Operators.firstOrNull { source.startsWith(it, i) } ?: throw failure()
		if (op == "(") depth++
		if (op == ")") depth--
		tokens += Token.Op(op)
		i += op.length
	}
	return tokens
}

private class Parser(private val tokens: List<Token>) {
	private var at = 0

	private fun op(vararg ops: String): String? = (tokens.getOrNull(at) as? Token.Op)?.v?.takeIf { it in ops }

	private fun expect(op: String) {
		if (op(op) == null) throw failure()
		at++
	}

	private inline fun binary(next: () -> Node, vararg ops: String): Node {
		var node = next()
		while (true) {
			val op = op(*ops) ?: return node
			at++
			node = Node.Binary(op, node, next())
		}
	}

	fun parse(): Node = comparison().also { if (at < tokens.size) throw failure() }

	private fun comparison(): Node = binary(::concat, "=", "<>", "<", ">", "<=", ">=")
	private fun concat(): Node = binary(::sum, "&")
	private fun sum(): Node = binary(::product, "+", "-")
	private fun product(): Node = binary(::power, "*", "/")
	private fun power(): Node = binary(::unary, "^")

	private fun unary(): Node {
		val op = op("-", "+") ?: return postfix()
		at++
		val node = unary()
		return if (op == "-") Node.Negative(node) else node
	}

	private fun postfix(): Node {
		var node = primary()
		while (op("%") != null) {
			at++
			node = Node.Percent(node)
		}
		return node
	}

	private fun primary(): Node {
		val token = tokens.getOrNull(at) ?: throw failure()
		at++
		return when (token) {
			is Token.Leaf -> token.node
			is Token.Op -> {
				if (token.v != "(") throw failure()
				comparison().also { expect(")") }
			}
			is Token.Name -> when {
				op("(") != null -> {
					at++
					val args = mutableListOf<Node>()
					if (op(")") == null) while (true) {
						args += if (op(";", ",", ")") != null) Node.Value("") else comparison()
						if (op(";", ",") != null) at++ else break
					}
					expect(")")
					Node.Call(token.v, args)
				}
				token.v == "TRUE" || token.v == "VERDADERO" -> Node.Value(true)
				token.v == "FALSE" || token.v == "FALSO" -> Node.Value(false)
				else -> Node.Value(CellError("#NAME?"))
			}
		}
	}
}

// ---------- Evaluation ----------

private class Matrix(val rows: List<List<Any?>>)

private fun toNumber(v: Any?): Any = when (v) {
	is CellError -> v
	null, "" -> 0.0
	is Double -> v
	is Boolean -> if (v) 1.0 else 0.0
	else -> parseNumber(v as String) ?: CellError("#VALUE!")
}

/** Rounds halves towards positive infinity, as JavaScript does. */
private fun jsRound(v: Double) = if (v.isFinite()) floor(v + 0.5) else v

private fun toText(v: Any?): Any = when (v) {
	is CellError -> v
	null -> ""
	is Boolean -> if (v) "VERDADERO" else "FALSO"
	is Double -> plainNumber(jsRound(v * 1e10) / 1e10)
	else -> v
}

private fun plainNumber(v: Double): String {
	if (v == 0.0) return "0"
	val text = BigDecimal(v.toString()).stripTrailingZeros()
	if (kotlin.math.abs(v) < 1e21) return text.toPlainString()
	val digits = text.unscaledValue().abs().toString()
	val exponent = digits.length - 1 - text.scale()
	return (if (v < 0) "-" else "") + digits[0] + (if (digits.length > 1) "." + digits.drop(1) else "") + "e+$exponent"
}

private fun toBool(v: Any?): Any = when (v) {
	is CellError -> v
	is String -> when (v.uppercase()) {
		"VERDADERO", "TRUE" -> true
		"FALSO", "FALSE", "" -> false
		else -> CellError("#VALUE!")
	}
	is Double -> v != 0.0
	else -> v == true
}

private val Accents = Regex("[\\u0300-\\u036f]")

/** Text without accents or capitals, for comparing and searching. */
fun foldText(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Accents, "").lowercase()

private val collator = ThreadLocal<java.text.Collator>()

private fun collate(a: String, b: String): Int {
	if (a == b) return 0
	val order = collator.get()
		?: java.text.Collator.getInstance(java.util.Locale.forLanguageTag("es-ES")).also(collator::set)
	return order.compare(a, b)
}

private fun compare(first: Any?, second: Any?): Int {
	fun blankLike(other: Any?): Any = when (other) {
		is String -> ""
		is Boolean -> false
		else -> 0.0
	}
	fun kind(v: Any) = when (v) {
		is Double -> 1
		is String -> 2
		else -> 3
	}
	val a = first ?: blankLike(second)
	val b = second ?: blankLike(first)
	return when {
		kind(a) != kind(b) -> kind(a) - kind(b)
		a is String -> collate(foldText(a), foldText(b as String))
		a is Double -> a.compareTo(b as Double)
		a is Boolean && b is Boolean -> a.compareTo(b)
		else -> 0
	}
}

private fun holds(op: String, c: Int) = when (op) {
	"=" -> c == 0
	"<>" -> c != 0
	"<" -> c < 0
	">" -> c > 0
	"<=" -> c <= 0
	else -> c >= 0
}

private val Criterion = Regex("(<=|>=|<>|<|>|=)?(.*)", RegexOption.DOT_MATCHES_ALL)

private fun criterion(test: Any?): (Any?) -> Boolean {
	if (test !is String) return { v -> v != null && v !is CellError && compare(v, test) == 0 }
	val match = Criterion.matchEntire(test)!!
	val op = match.groupValues[1].ifEmpty { "=" }
	val target: Any = parseNumber(match.groupValues[2]) ?: match.groupValues[2]
	return { v ->
		when {
			v is CellError -> false
			target is Double && v !is Double -> op == "<>"
			op == "=" && target == "" -> v == null || v == ""
			op == "<>" && target == "" -> v != null && v != ""
			target is String && v !is String -> op == "<>"
			else -> holds(op, compare(v, target))
		}
	}
}

private val Aliases = mapOf(
	"SUMA" to "SUM", "PROMEDIO" to "AVERAGE", "CONTAR" to "COUNT", "CONTARA" to "COUNTA", "SI" to "IF",
	"REDONDEAR" to "ROUND", "SUMAR.SI" to "SUMIF", "CONTAR.SI" to "COUNTIF", "Y" to "AND", "O" to "OR",
	"NO" to "NOT", "SI.ERROR" to "IFERROR", "CONCATENAR" to "CONCAT", "CONCATENATE" to "CONCAT",
	"PROMEDIO.SI" to "AVERAGEIF", "HOY" to "TODAY",
)

/** The functions offered while writing a formula. */
val sheetFunctions = listOf(
	"SUMA", "PROMEDIO", "MIN", "MAX", "CONTAR", "CONTARA", "SI", "SI.ERROR", "SUMAR.SI", "CONTAR.SI",
	"PROMEDIO.SI", "REDONDEAR", "ABS", "Y", "O", "NO", "CONCATENAR", "HOY",
)

/** Values of one version of a [sheet], each worked out the first time it is asked for. */
class SheetEvaluator(private val sheet: Sheet) {
	private val cache = HashMap<String, Any?>()
	private val pending = HashSet<String>()

	fun display(col: Int, row: Int): String =
		displayValue(value(col, row), sheet.columns.getOrNull(col)?.format ?: ColumnFormat.AUTO)

	fun value(key: String): Any? = parseKey(key)?.let { (col, row) -> value(col, row) } ?: run {
		if (parseKey(key) == null) CellError("#REF!") else null
	}

	fun value(col: Int, row: Int): Any? {
		if (col < 0 || row < 0 || col >= sheet.columns.size || row >= sheet.rows) return CellError("#REF!")
		val key = cellKey(col, row)
		if (cache.containsKey(key)) return cache[key]
		val raw = sheet.cells[key].orEmpty()
		if (!raw.startsWith("=") || raw.length < 2)
			return literalValue(raw, sheet.columns[col].format).also { cache[key] = it }
		if (!pending.add(key)) return CellError("#CIRC!")
		val result = try {
			val out = evaluate(Parser(tokenize(raw.substring(1), sheet.rows)).parse())
			val single = if (out is Matrix) out.rows.firstOrNull()?.firstOrNull() else out
			if (single is Double && !single.isFinite()) CellError("#NUM!") else single
		} catch (e: FormulaFailure) {
			e.error
		} catch (_: StackOverflowError) {
			CellError("#ERROR!")
		} finally {
			pending.remove(key)
		}
		cache[key] = result
		return result
	}

	private fun scalar(node: Node): Any? {
		val v = evaluate(node)
		if (v !is Matrix) return v
		return if (v.rows.size == 1 && v.rows[0].size == 1) v.rows[0][0] else CellError("#VALUE!")
	}

	private fun flat(args: List<Node>): List<Any?> = args.flatMap { arg ->
		val v = evaluate(arg)
		if (v is Matrix) v.rows.flatten() else listOf(v)
	}

	/** Every number in [args], or the first error found. */
	private fun numbers(args: List<Node>): List<Double> {
		val out = mutableListOf<Double>()
		for (arg in args) {
			val v = evaluate(arg)
			if (v is Matrix) for (item in v.rows.flatten()) {
				if (item is CellError) throw FormulaFailure(item)
				if (item is Double) out += item
			}
			else out += number(v)
		}
		return out
	}

	private fun number(v: Any?): Double = toNumber(v).let { it as? Double ?: throw FormulaFailure(it as CellError) }
	private fun bool(v: Any?): Boolean = toBool(v).let { it as? Boolean ?: throw FormulaFailure(it as CellError) }
	private fun text(v: Any?): String = toText(v).let { it as? String ?: throw FormulaFailure(it as CellError) }

	private fun call(name: String, args: List<Node>): Any? {
		fun arity(min: Int, max: Int = min) {
			if (args.size !in min..max) throw failure("#N/A")
		}
		val function = Aliases[name] ?: name
		return when (function) {
			"SUM" -> numbers(args).fold(0.0, Double::plus)
			"AVERAGE" -> numbers(args).let { n ->
				if (n.isEmpty()) CellError("#DIV/0!") else n.fold(0.0, Double::plus) / n.size
			}
			"MIN" -> numbers(args).minOrNull() ?: 0.0
			"MAX" -> numbers(args).maxOrNull() ?: 0.0
			"COUNT" -> flat(args).count { it is Double }.toDouble()
			"COUNTA" -> flat(args).count { it != null && it != "" }.toDouble()
			"IF" -> {
				arity(2, 3)
				if (bool(scalar(args[0]))) evaluate(args[1]) else if (args.size > 2) evaluate(args[2]) else false
			}
			"IFERROR" -> {
				arity(2)
				scalar(args[0]).let { if (it is CellError) evaluate(args[1]) else it }
			}
			"ROUND" -> {
				arity(1, 2)
				val x = number(scalar(args[0]))
				val factor = 10.0.pow(truncate(if (args.size > 1) number(scalar(args[1])) else 0.0))
				jsRound((x + sign(x) * Math.ulp(1.0)) * factor) / factor
			}
			"ABS" -> {
				arity(1)
				kotlin.math.abs(number(scalar(args[0])))
			}
			"AND" -> flat(args).filter { it != null }.map(::bool).all { it }
			"OR" -> flat(args).filter { it != null }.map(::bool).any { it }
			"NOT" -> {
				arity(1)
				!bool(scalar(args[0]))
			}
			"CONCAT" -> flat(args).joinToString("", transform = ::text)
			"TODAY" -> {
				arity(0)
				java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())
			}
			"SUMIF", "COUNTIF", "AVERAGEIF" -> {
				arity(2, if (function == "COUNTIF") 2 else 3)
				val range = evaluate(args[0])
				val test = scalar(args[1])
				if (test is CellError) return test
				val matches = criterion(test)
				val source = (range as? Matrix)?.rows ?: listOf(listOf(range))
				val target = if (args.size > 2) evaluate(args[2]) else range
				val values = (target as? Matrix)?.rows ?: listOf(listOf(target))
				var total = 0.0
				var count = 0
				source.forEachIndexed { r, line ->
					line.forEachIndexed { c, v ->
						if (matches(v)) {
							count++
							(values.getOrNull(r)?.getOrNull(c) as? Double)?.let { total += it }
						}
					}
				}
				when {
					function == "COUNTIF" -> count.toDouble()
					function == "SUMIF" -> total
					count > 0 -> total / count
					else -> CellError("#DIV/0!")
				}
			}
			else -> CellError("#NAME?")
		}
	}

	private fun arithmetic(op: String, a: Any?, b: Any?): Any = when (op) {
		"&" -> text(a) + text(b)
		"=", "<>", "<", ">", "<=", ">=" -> when {
			a is CellError -> a
			b is CellError -> b
			else -> holds(op, compare(a, b))
		}
		else -> {
			val x = number(a)
			val y = number(b)
			when (op) {
				"+" -> x + y
				"-" -> x - y
				"*" -> x * y
				"/" -> if (y == 0.0) CellError("#DIV/0!") else x / y
				else -> x.pow(y)
			}
		}
	}

	private fun evaluate(node: Node): Any? = try {
		when (node) {
			is Node.Value -> node.v
			is Node.Ref -> value(node.col, node.row)
			is Node.Range -> Matrix(
				(node.r1..minOf(node.r2, sheet.rows - 1)).map { r ->
					(node.c1..minOf(node.c2, sheet.columns.size - 1)).map { c ->
						if (sheet.cells[cellKey(c, r)].isNullOrEmpty()) null else value(c, r)
					}
				}
			)
			is Node.Call -> call(node.name, node.args)
			is Node.Negative -> -number(scalar(node.a))
			is Node.Percent -> number(scalar(node.a)) / 100
			is Node.Binary -> arithmetic(node.op, scalar(node.a), scalar(node.b))
		}
	} catch (e: FormulaFailure) {
		e.error
	}
}

// ---------- Display ----------

/** Spanish figures: comma for decimals and a point for thousands from five digits on. */
private fun spanish(value: Double, minimum: Int, maximum: Int): String {
	val rounded = BigDecimal(value.toString()).setScale(maximum, RoundingMode.HALF_UP)
	val (whole, fraction) = rounded.abs().toPlainString().split('.').let { it[0] to it.getOrElse(1) { "" } }
	val decimals = fraction.trimEnd('0').padEnd(minimum, '0')
	val grouped = if (whole.length < 5) whole else whole.reversed().chunked(3).joinToString(".").reversed()
	val sign = if (value < 0 || (value == 0.0 && 1 / value < 0)) "-" else ""
	return sign + grouped + if (decimals.isEmpty()) "" else ",$decimals"
}

fun formatNumber(value: Double, format: ColumnFormat = ColumnFormat.AUTO): String = when (format) {
	ColumnFormat.CURRENCY -> spanish(value, 2, 2) + " €"
	ColumnFormat.PERCENT -> spanish(value * 100, 0, 2) + " %"
	ColumnFormat.NUMBER -> spanish(value, 0, 2)
	else -> spanish(jsRound(value * 1e8) / 1e8, 0, 8)
}

private val IsoDate = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

fun displayValue(value: Any?, format: ColumnFormat = ColumnFormat.AUTO): String = when (value) {
	null -> ""
	is CellError -> value.code
	is Boolean -> if (value) "VERDADERO" else "FALSO"
	is Double -> formatNumber(value, format)
	else -> {
		val text = value as String
		val iso = if (format == ColumnFormat.DATE) IsoDate.matchEntire(text) else null
		iso?.destructured?.let { (year, month, day) -> "$day/$month/$year" } ?: text
	}
}

// ---------- Reference rewriting ----------

private data class Reference(val col: Int, val row: Int, val colFixed: Boolean, val rowFixed: Boolean) {
	fun write(withRow: Boolean = true) =
		(if (colFixed) "$" else "") + columnName(col) +
			if (withRow) (if (rowFixed) "$" else "") + (row + 1) else ""
}

private interface ReferenceMapper {
	fun cell(ref: Reference): Reference?
	fun range(start: Reference, end: Reference): Pair<Reference, Reference>?
	fun columns(start: Reference, end: Reference): Pair<Reference, Reference>?
}

private val ReferenceShape = Regex("(\\$?)([A-Za-z]{1,2})(\\$?)(\\d{0,4})")

private fun readReference(text: String): Reference {
	val (colFixed, col, rowFixed, row) = ReferenceShape.matchEntire(text)!!.destructured
	return Reference(columnIndex(col), (row.toIntOrNull() ?: 1) - 1, colFixed.isNotEmpty(), rowFixed.isNotEmpty())
}

private fun mapReferences(formula: String, mapper: ReferenceMapper): String {
	if (!formula.startsWith("=")) return formula
	val out = StringBuilder("=")
	var i = 1
	while (i < formula.length) {
		if (formula[i] == '"') {
			val end = formula.indexOf('"', i + 1)
			val stop = if (end < 0) formula.length else end + 1
			out.append(formula, i, stop)
			i = stop
			continue
		}
		if (!wordBefore(formula, i)) {
			val cells = CellRange.sticky(formula, i)
			val columns = if (cells == null) ColumnRange.sticky(formula, i) else null
			val pair = cells ?: columns
			if (pair != null) {
				val (a, b) = pair.value.split(':').map(::readReference)
				val mapped = if (cells != null) mapper.range(a, b) else mapper.columns(a, b)
				val rows = cells != null
				out.append(mapped?.let { (x, y) -> "${x.write(rows)}:${y.write(rows)}" } ?: "#REF!")
				i += pair.value.length
				continue
			}
			val cell = CellRef.sticky(formula, i)
			if (cell != null) {
				out.append(mapper.cell(readReference(cell.value))?.write() ?: "#REF!")
				i += cell.value.length
				continue
			}
		}
		val word = Identifier.sticky(formula, i)
		if (word != null) {
			out.append(word.value)
			i += word.value.length
			continue
		}
		out.append(formula[i++])
	}
	return out.toString()
}

/** Moves relative references the way spreadsheets do when a formula is copied. */
fun translateFormula(formula: String, rows: Int, columns: Int): String {
	fun move(ref: Reference): Reference? {
		val next = ref.copy(
			row = if (ref.rowFixed) ref.row else ref.row + rows,
			col = if (ref.colFixed) ref.col else ref.col + columns,
		)
		return next.takeIf { it.row in 0 until SheetLimits.ROWS && it.col in 0 until SheetLimits.COLUMNS }
	}
	fun both(a: Reference, b: Reference): Pair<Reference, Reference>? = (move(a) ?: return null) to (move(b) ?: return null)
	return mapReferences(formula, object : ReferenceMapper {
		override fun cell(ref: Reference) = move(ref)
		override fun range(start: Reference, end: Reference) = both(start, end)
		override fun columns(start: Reference, end: Reference) =
			both(start.copy(rowFixed = true), end.copy(rowFixed = true))
	})
}

enum class SheetAxis { ROW, COLUMN }

/** Rewrites references after inserting ([count] > 0) or deleting ([count] < 0) rows or columns. */
fun shiftFormula(formula: String, axis: SheetAxis, at: Int, count: Int): String {
	val removed = maxOf(0, -count)
	fun position(ref: Reference) = if (axis == SheetAxis.ROW) ref.row else ref.col
	fun move(ref: Reference, to: Int) = if (axis == SheetAxis.ROW) ref.copy(row = to) else ref.copy(col = to)
	fun span(a: Reference, b: Reference): Pair<Reference, Reference>? {
		val (p, q) = position(a) to position(b)
		if (count > 0)
			return (if (p >= at) move(a, p + count) else a) to (if (q >= at) move(b, q + count) else b)
		val start = if (p < at) p else if (p < at + removed) at else p - removed
		val end = if (q < at) q else if (q < at + removed) at - 1 else q - removed
		return if (end < start) null else move(a, start) to move(b, end)
	}
	return mapReferences(formula, object : ReferenceMapper {
		override fun cell(ref: Reference): Reference? {
			val p = position(ref)
			return when {
				count > 0 -> if (p >= at) move(ref, p + count) else ref
				p < at -> ref
				p < at + removed -> null
				else -> move(ref, p - removed)
			}
		}
		override fun range(start: Reference, end: Reference) = span(start, end)
		override fun columns(start: Reference, end: Reference) =
			if (axis == SheetAxis.ROW) start to end else span(start, end)
	})
}

fun shiftCells(cells: Map<String, String>, axis: SheetAxis, at: Int, count: Int): Map<String, String> {
	val out = LinkedHashMap<String, String>(cells.size)
	for ((key, raw) in cells) {
		var (col, row) = parseKey(key) ?: continue
		val position = if (axis == SheetAxis.ROW) row else col
		if (count < 0 && position >= at && position < at - count) continue
		if (position >= at) if (axis == SheetAxis.ROW) row += count else col += count
		out[cellKey(col, row)] = shiftFormula(raw, axis, at, count)
	}
	return out
}

// ---------- Files ----------

fun toDelimited(rows: List<List<String>>, delimiter: Char = '\t'): String =
	rows.joinToString(if (delimiter == '\t') "\n" else "\r\n") { line ->
		line.joinToString(delimiter.toString()) { cell ->
			if (cell.any { it == '"' || it == '\n' || it == '\r' || it == delimiter })
				"\"" + cell.replace("\"", "\"\"") + "\""
			else cell
		}
	}

fun parseDelimited(text: String): List<List<String>> {
	val clean = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').removeSuffix("\n")
	val sample = clean.substringBefore('\n')
	val separator = when {
		'\t' in sample -> '\t'
		';' in sample && sample.count { it == ';' } >= sample.count { it == ',' } -> ';'
		',' in sample -> ','
		else -> '\t'
	}
	val rows = mutableListOf<List<String>>()
	var line = mutableListOf<String>()
	val field = StringBuilder()
	var quoted = false
	var i = 0
	while (i < clean.length) {
		val char = clean[i]
		if (quoted) when {
			char == '"' && clean.getOrNull(i + 1) == '"' -> {
				field.append('"')
				i++
			}
			char == '"' -> quoted = false
			else -> field.append(char)
		}
		else when {
			char == '"' && field.isEmpty() -> quoted = true
			char == separator || char == '\n' -> {
				line += field.toString()
				field.clear()
				if (char == '\n') {
					rows += line
					line = mutableListOf()
				}
			}
			else -> field.append(char)
		}
		i++
	}
	line += field.toString()
	rows += line
	return rows
}

/** A sheet with the contents of a CSV or TSV file. */
fun importSheet(name: String, text: String): Sheet {
	val rows = parseDelimited(text)
	val width = rows.maxOf { it.size }.coerceIn(1, SheetLimits.COLUMNS)
	val height = (rows.size + 10).coerceIn(20, SheetLimits.ROWS)
	val cells = LinkedHashMap<String, String>()
	rows.take(height).forEachIndexed { r, line ->
		line.take(width).forEachIndexed { c, value ->
			if (value.isNotBlank()) cells[cellKey(c, r)] = value.take(SheetLimits.CELL_LENGTH)
		}
	}
	require(cells.size <= SheetLimits.CELLS) { "El archivo supera el máximo de ${SheetLimits.CELLS} celdas." }
	return Sheet(name.trim().take(SheetLimits.NAME).ifBlank { "Hoja importada" }, height, true, List(width) { SheetColumn() }, cells)
}

/** The used part of the sheet as a CSV that spreadsheets in Spanish open directly. */
fun Sheet.toCsv(): String {
	val used = cells.keys.mapNotNull(::parseKey)
	val lastRow = used.maxOfOrNull { it.second } ?: return "\uFEFF"
	val lastColumn = used.maxOf { it.first }
	val values = SheetEvaluator(this)
	return "\uFEFF" + toDelimited(
		(0..lastRow).map { r ->
			(0..lastColumn).map { c ->
				when (val value = values.value(c, r)) {
					is Double -> plainNumber(jsRound(value * 1e8) / 1e8).replace('.', ',')
					else -> displayValue(value, columns[c].format)
				}
			}
		},
		';',
	)
}

// ---------- Templates ----------

enum class SheetTemplate(val label: String, val description: String) {
	DEBTS("Deudas", "Quién debe qué, lo pagado y lo pendiente."),
	EXPENSES("Gastos", "Gastos por fecha y totales por categoría."),
	BLANK("En blanco", "Una tabla vacía con 10 columnas."),
}

fun SheetTemplate.sheet(name: String): Sheet {
	fun column(format: ColumnFormat = ColumnFormat.AUTO, width: Int = 120) = SheetColumn(width, format)
	return when (this) {
		SheetTemplate.DEBTS -> Sheet(
			name, 40, true,
			listOf(
				column(ColumnFormat.TEXT, 140), column(ColumnFormat.TEXT, 180), column(ColumnFormat.DATE, 110),
				column(ColumnFormat.CURRENCY), column(ColumnFormat.CURRENCY), column(ColumnFormat.CURRENCY),
				column(ColumnFormat.TEXT, 110), column(width = 40), column(ColumnFormat.TEXT, 140),
				column(ColumnFormat.CURRENCY),
			),
			buildMap {
				listOf("Persona", "Concepto", "Fecha", "Importe", "Pagado", "Pendiente", "Estado")
					.forEachIndexed { c, title -> put(cellKey(c, 0), title) }
				put("I1", "Resumen")
				put("I2", "Total prestado")
				put("J2", "=SUMA(D:D)")
				put("I3", "Total pagado")
				put("J3", "=SUMA(E:E)")
				put("I4", "Pendiente")
				put("J4", "=J2-J3")
				for (r in 2..40) {
					put("F$r", "=SI(D$r=\"\";\"\";D$r-E$r)")
					put("G$r", "=SI(D$r=\"\";\"\";SI(F$r<=0;\"Saldada\";\"Pendiente\"))")
				}
			},
		)
		SheetTemplate.EXPENSES -> Sheet(
			name, 60, true,
			listOf(
				column(ColumnFormat.DATE, 110), column(ColumnFormat.TEXT, 200), column(ColumnFormat.TEXT, 130),
				column(ColumnFormat.CURRENCY), column(ColumnFormat.TEXT, 140), column(width = 40),
				column(ColumnFormat.TEXT, 130), column(ColumnFormat.CURRENCY),
			),
			buildMap {
				listOf("Fecha", "Concepto", "Categoría", "Importe", "Método de pago")
					.forEachIndexed { c, title -> put(cellKey(c, 0), title) }
				put("G1", "Categoría")
				put("H1", "Total")
				val categories = listOf("Comida", "Casa", "Transporte", "Ocio", "Otros")
				categories.forEachIndexed { i, category ->
					put("G${i + 2}", category)
					put("H${i + 2}", "=SUMAR.SI(C:C;G${i + 2};D:D)")
				}
				put("G${categories.size + 2}", "Total")
				put("H${categories.size + 2}", "=SUMA(D:D)")
			},
		)
		SheetTemplate.BLANK -> Sheet(name, 50, true, List(10) { column() })
	}
}
