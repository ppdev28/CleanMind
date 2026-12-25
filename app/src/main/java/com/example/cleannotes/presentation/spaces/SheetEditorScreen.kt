package com.example.cleannotes.presentation.spaces

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.ui.theme.labelTones
import com.example.cleannotes.workspace.*
import kotlin.math.roundToInt

private const val HistoryLimit = 60

/** Steps back while the sheet is still the one left here; changes from the web start it over. */
private class SheetHistory {
	var past by mutableStateOf(listOf<Sheet>())
	var future by mutableStateOf(listOf<Sheet>())
	var expected: Sheet? = null
	/** The last sheet drawn: until another arrives, the change made here is still on its way. */
	var seen: Sheet? = null
}

/** What was copied here, so a formula pasted elsewhere in the sheet moves its references. */
private class CopiedCell(val raw: String, val shown: String, val col: Int, val row: Int)

/**
 * A spreadsheet with its letters, first row and row numbers always in sight. Cells are edited in
 * the bar over the keyboard; a row number, or the button, opens the row as a form.
 */
@Composable
internal fun SheetEditorScreen(
	sheet: Sheet,
	onBack: () -> Unit,
	onChange: ((Sheet) -> Sheet) -> Unit,
	onDelete: () -> Unit,
	onExport: (Uri) -> Unit,
	onMessage: (String) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val context = LocalContext.current
	val focus = LocalFocusManager.current
	val history = remember { SheetHistory() }
	val evaluator = remember(sheet) { SheetEvaluator(sheet) }
	val latest by rememberUpdatedState(sheet)
	var selectedCol by rememberSaveable { mutableIntStateOf(-1) }
	var selectedRow by rememberSaveable { mutableIntStateOf(-1) }
	var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf<TextFieldValue?>(null) }
	var pointed by remember { mutableStateOf<TextRange?>(null) }
	var cellMenu by remember { mutableStateOf(false) }
	var copied by remember { mutableStateOf<CopiedCell?>(null) }
	var formRow by rememberSaveable { mutableStateOf<Int?>(null) }
	var renaming by rememberSaveable { mutableStateOf(false) }
	var deleting by rememberSaveable { mutableStateOf(false) }
	val selected = selectedCol in sheet.columns.indices && selectedRow in 0 until sheet.rows

	SideEffect {
		if (sheet !== history.seen) {
			if (history.expected != null && history.expected != sheet) {
				history.past = emptyList()
				history.future = emptyList()
				history.expected = null
			}
			history.seen = sheet
		}
	}

	fun apply(change: (Sheet) -> Sheet) {
		val next = try {
			change(latest)
		} catch (e: IllegalArgumentException) {
			onMessage(e.message.orEmpty())
			return
		}
		if (next == latest) return
		history.past = (history.past + latest).takeLast(HistoryLimit)
		history.future = emptyList()
		history.expected = next
		onChange(change)
	}
	fun step(back: Boolean) {
		val target = (if (back) history.past else history.future).lastOrNull() ?: return
		if (back) {
			history.past = history.past.dropLast(1)
			history.future += latest
		} else {
			history.future = history.future.dropLast(1)
			history.past += latest
		}
		history.expected = target
		onChange { target }
	}
	fun commit() {
		val text = draft?.text ?: return
		draft = null
		pointed = null
		apply { it.withCell(selectedCol, selectedRow, closeFormula(text)) }
	}
	fun select(col: Int, row: Int) {
		val current = draft
		if (current != null && !(col == selectedCol && row == selectedRow)) {
			// While a formula waits for a value, touching a cell writes its name.
			val again = pointed?.takeIf { it.end == current.selection.end }
			val at = again ?: TextRange(current.selection.min, current.selection.max)
			if (again != null || acceptsReference(current.text, at.min)) {
				val name = cellKey(col, row)
				draft = TextFieldValue(current.text.replaceRange(at.min, at.max, name), TextRange(at.min + name.length))
				pointed = TextRange(at.min, at.min + name.length)
				return
			}
			commit()
		}
		selectedCol = col
		selectedRow = row
	}
	fun leave() {
		commit()
		onBack()
	}
	val latestCommit by rememberUpdatedState(::commit)
	DisposableEffect(Unit) { onDispose { latestCommit() } }
	BackHandler {
		when {
			draft != null -> { draft = null; pointed = null; focus.clearFocus() }
			selected -> { focus.clearFocus(); selectedCol = -1; selectedRow = -1 }
			else -> onBack()
		}
	}
	val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(onExport) }
	val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0

	Scaffold(
		containerColor = colors.surface,
		contentWindowInsets = WindowInsets.safeDrawing,
		topBar = {
			ScreenTopBar(sheet.name, ::leave) {
				DesignIconButton(MindIcons.Undo, "Deshacer", history.past.isNotEmpty()) { draft = null; step(back = true) }
				DesignIconButton(MindIcons.Redo, "Rehacer", history.future.isNotEmpty()) { draft = null; step(back = false) }
				SpaceMenu("Acciones de la hoja") { close ->
					MenuItem("Cambiar nombre", MindIcons.EditNote) { close(); renaming = true }
					MenuItem(if (sheet.headerRow) "No usar la fila 1 como cabecera" else "Usar la fila 1 como cabecera", MindIcons.Table) {
						close(); commit(); apply { it.copy(headerRow = !it.headerRow) }
					}
					MenuItem("Añadir columna", MindIcons.Add, sheet.columns.size < SheetLimits.COLUMNS) {
						close(); commit(); apply { it.insertColumn(it.columns.size) }
					}
					MenuItem("Exportar CSV", MindIcons.FileDownload) { close(); commit(); exporter.launch("${sheet.name}.csv") }
					MenuItem("Eliminar hoja", MindIcons.Delete) { close(); deleting = true }
				}
			}
		},
		floatingActionButton = {
			if (!keyboard && draft == null && sheet.nextFormRow() < SheetLimits.ROWS) ExtendedFloatingActionButton(
				text = { Text("Añadir fila") }, icon = { Icon(MindIcons.Add, "Añadir fila") },
				onClick = { commit(); formRow = latest.nextFormRow() },
				containerColor = colors.tertiary, contentColor = colors.onTertiary, shape = RoundedCornerShape(16.dp),
			)
		},
		bottomBar = {
			if (selected) FormulaBar(
				cell = cellKey(selectedCol, selectedRow),
				value = draft ?: sheet.raw(selectedCol, selectedRow).let { TextFieldValue(it, TextRange(it.length)) },
				editing = draft != null,
				onValue = {
					if (it.text != draft?.text) pointed = null
					draft = it.copy(text = it.text.replace('\n', ' '))
				},
				onCancel = { draft = null; pointed = null },
				onCommit = { commit(); focus.clearFocus() },
				onNext = { commit(); if (selectedRow + 1 < sheet.rows) selectedRow++ },
				menuOpen = cellMenu,
				onMenu = { cellMenu = it },
			) { close ->
				val raw = sheet.raw(selectedCol, selectedRow)
				val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
				MenuItem("Copiar", MindIcons.ContentCopy, raw.isNotEmpty()) {
					close()
					val shown = evaluator.display(selectedCol, selectedRow)
					copied = CopiedCell(raw, shown, selectedCol, selectedRow)
					clipboard.setPrimaryClip(ClipData.newPlainText(sheet.name, shown))
				}
				MenuItem("Pegar", MindIcons.InsertDriveFile) {
					close()
					draft = null
					val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
					val own = copied?.takeIf { it.shown == text }
					val (col, row) = selectedCol to selectedRow
					if (text.isNotEmpty()) apply {
						if (own != null) it.withCell(col, row, translateFormula(own.raw, row - own.row, col - own.col)) else it.paste(col, row, text)
					}
				}
				MenuItem("Rellenar la columna hacia abajo", MindIcons.ArrowDownward, raw.isNotEmpty() && selectedRow + 1 < sheet.rows) {
					close()
					val (col, row) = selectedCol to selectedRow
					// As far as the table goes: next to rows with something typed in them.
					val last = maxOf(latest.nextFormRow() - 1, row + 1)
					apply { now -> now.withCells((row + 1..last).associate { (col to it) to translateFormula(raw, it - row, 0) }) }
				}
				MenuItem("Vaciar", MindIcons.Delete, raw.isNotEmpty()) {
					close(); draft = null; val (col, row) = selectedCol to selectedRow; apply { it.withCell(col, row, "") }
				}
			}
		},
	) { padding ->
		SheetGrid(
			sheet, evaluator, if (selected) selectedCol to selectedRow else null,
			Modifier.padding(padding).consumeWindowInsets(padding),
			onSelect = ::select,
			onCellMenu = { col, row -> commit(); selectedCol = col; selectedRow = row; cellMenu = true },
			onRowForm = { commit(); formRow = it },
			onChange = { change -> commit(); apply(change) },
		)
	}
	formRow?.let { row ->
		RowForm(
			sheet, row,
			onDismiss = { formRow = null },
			onSave = { values, another ->
				val next = runCatching { latest.withFormRow(row, values).nextFormRow() }.getOrNull()
				apply { it.withFormRow(row, values) }
				formRow = next.takeIf { another }
			},
			onDelete = { formRow = null; apply { it.deleteRow(row) } },
		)
	}
	if (renaming) RenameSheet(sheet, { renaming = false }) { apply(it) }
	if (deleting) DeleteSheet(sheet, { deleting = false }, onDelete)
}

private val DraftSaver = androidx.compose.runtime.saveable.Saver<TextFieldValue?, List<Any>>(
	{ value -> value?.let { listOf(it.text, it.selection.start, it.selection.end) } ?: emptyList() },
	{ saved -> if (saved.isEmpty()) null else TextFieldValue(saved[0] as String, TextRange(saved[1] as Int, saved[2] as Int)) },
)

@Composable
private fun FormulaBar(
	cell: String, value: TextFieldValue, editing: Boolean, onValue: (TextFieldValue) -> Unit,
	onCancel: () -> Unit, onCommit: () -> Unit, onNext: () -> Unit,
	menuOpen: Boolean, onMenu: (Boolean) -> Unit, menu: @Composable (() -> Unit) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Surface(color = colors.surfaceContainerLow, contentColor = colors.onSurface) {
		Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
			HorizontalDivider(color = colors.surfaceVariant)
			if (editing && value.text.startsWith("=")) {
				val word = remember(value) { value.text.take(value.selection.min).takeLastWhile { it.isLetter() || it == '.' } }
				val names = remember(word) { sheetFunctions.filter { it.startsWith(word.uppercase()) } }
				Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					names.forEach { name ->
						SuggestionChip({
							val at = value.selection.min - word.length
							val text = value.text.replaceRange(at, value.selection.max, "$name(")
							onValue(TextFieldValue(text, TextRange(at + name.length + 1)))
						}, { Text(name) })
					}
				}
			}
			Row(Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				Text(cell, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.tertiary)
				BasicTextField(
					value, onValue,
					Modifier.weight(1f).padding(vertical = 12.dp).semantics { contentDescription = "Contenido de $cell" },
					textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
					cursorBrush = SolidColor(colors.tertiary), maxLines = 4,
					keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false, imeAction = ImeAction.Next),
					keyboardActions = KeyboardActions(onNext = { onNext() }),
					decorationBox = { field ->
						Box(contentAlignment = Alignment.CenterStart) {
							if (value.text.isEmpty()) Text("Texto, número o =fórmula", color = labelTones().muted, style = MaterialTheme.typography.bodyLarge)
							field()
						}
					},
				)
				if (editing) Row {
					DesignIconButton(MindIcons.Close, "Descartar cambio", onClick = onCancel)
					DesignIconButton(MindIcons.Check, "Guardar celda", onClick = onCommit)
				}
				else Box {
					DesignIconButton(MindIcons.MoreVert, "Acciones de $cell") { onMenu(true) }
					DropdownMenu(menuOpen, { onMenu(false) }) { menu { onMenu(false) } }
				}
			}
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetGrid(
	sheet: Sheet, evaluator: SheetEvaluator, selected: Pair<Int, Int>?, modifier: Modifier,
	onSelect: (Int, Int) -> Unit, onCellMenu: (Int, Int) -> Unit, onRowForm: (Int) -> Unit, onChange: ((Sheet) -> Sheet) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val density = LocalDensity.current
	val scale = density.fontScale.coerceIn(1f, 1.8f)
	val rowHeight = 44.dp * scale
	val numbers = 44.dp * scale
	val list = rememberLazyListState()
	val first = if (sheet.headerRow) 1 else 0
	BoxWithConstraints(modifier.fillMaxSize()) {
		val viewport = with(density) { (maxWidth - numbers).toPx() }
		// Widths are set for a computer; a phone fits one more column with them a little narrower, with room for a date.
		val narrow = maxWidth < 600.dp
		val lefts = remember(sheet.columns, density, scale, narrow) {
			with(density) { sheet.columns.runningFold(0f) { left, column ->
				val width = if (narrow) maxOf(column.width * 0.8f, minOf(column.width.toFloat(), 100f)) else column.width.toFloat()
				left + (width.dp * scale).toPx()
			}.toFloatArray() }
		}
		val limit = (lefts.last() - viewport).coerceAtLeast(0f)
		var x by rememberSaveable { mutableFloatStateOf(0f) }
		LaunchedEffect(limit) { x = x.coerceAtMost(limit) }
		val currentLimit by rememberUpdatedState(limit)
		val scroll = rememberScrollableState { delta ->
			val before = x
			x = (x - delta).coerceIn(0f, currentLimit)
			before - x
		}
		// Only the columns in sight exist, so a wide sheet scrolls like a narrow one.
		val visible by remember(lefts, viewport) {
			derivedStateOf {
				val from = (0 until lefts.lastIndex).firstOrNull { lefts[it + 1] > x } ?: 0
				val to = (from until lefts.lastIndex).lastOrNull { lefts[it] < x + viewport } ?: from
				from..to
			}
		}
		LaunchedEffect(selected, viewport, maxHeight) {
			val (col, row) = selected ?: return@LaunchedEffect
			if (lefts[col] < x) x = lefts[col]
			else if (lefts[col + 1] > x + viewport) x = minOf(lefts[col], lefts[col + 1] - viewport).coerceIn(0f, currentLimit)
			val index = row - first
			if (index >= 0) {
				val shown = list.layoutInfo.visibleItemsInfo
				if (shown.isNotEmpty() && (index <= shown.first().index || index >= shown.last().index)) list.animateScrollToItem((index - 2).coerceAtLeast(0))
			}
		}
		Column(
			Modifier.scrollable(scroll, Orientation.Horizontal, reverseDirection = false).semantics {
				horizontalScrollAxisRange = ScrollAxisRange({ x }, { limit })
				scrollBy { dx, _ -> x = (x + dx).coerceIn(0f, limit); true }
			},
		) {
			Row(Modifier.height(32.dp * scale).background(colors.surfaceContainer)) {
				Box(Modifier.width(numbers).fillMaxHeight())
				Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
					for (col in visible) key(col) {
						ColumnHeader(sheet, col, selected?.first == col, Modifier.cell(lefts, col, { x }, density), onChange)
					}
				}
			}
			val row: @Composable (Int) -> Unit = { row ->
				SheetRow(sheet, row, rowHeight, numbers, selected?.second == row, onRowForm, onChange) {
					for (col in visible) key(col) {
						SheetCell(
							evaluator, sheet, col, row, selected?.first == col && selected.second == row,
							Modifier.cell(lefts, col, { x }, density), { onSelect(col, row) }, { onCellMenu(col, row) },
						)
					}
				}
			}
			if (sheet.headerRow) row(0)
			LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(bottom = 88.dp)) {
				items(sheet.rows - first, key = { it }) { row(it + first) }
				if (sheet.rows < SheetLimits.ROWS) item(key = "more") {
					TextButton({ onChange { it.insertRows(it.rows, 20) } }, Modifier.padding(8.dp)) { Text("Añadir 20 filas vacías") }
				}
			}
		}
	}
}

/** Reads the scroll only when placing, so moving sideways does not recompose the cells. */
private fun Modifier.cell(lefts: FloatArray, col: Int, x: () -> Float, density: androidx.compose.ui.unit.Density): Modifier =
	offset { IntOffset((lefts[col] - x()).roundToInt(), 0) }
		.wrapContentWidth(Alignment.Start, unbounded = true)
		.width(with(density) { (lefts[col + 1] - lefts[col]).toDp() })
		.fillMaxHeight()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetRow(
	sheet: Sheet, row: Int, height: Dp, numbers: Dp, selected: Boolean, onForm: (Int) -> Unit, onChange: ((Sheet) -> Sheet) -> Unit,
	cells: @Composable () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val header = sheet.headerRow && row == 0
	var menu by remember { mutableStateOf(false) }
	Row(Modifier.fillMaxWidth().height(height).background(if (header) colors.surfaceContainerLow else colors.surface)) {
		Box(
			Modifier.width(numbers).fillMaxHeight().background(if (selected) colors.tertiaryContainer else colors.surfaceContainer)
				.combinedClickable(
					onClickLabel = if (header) "Acciones de la fila" else "Editar como formulario",
					onLongClickLabel = "Acciones de la fila", onLongClick = { menu = true },
					onClick = { if (header) menu = true else onForm(row) },
				)
				.semantics { contentDescription = "Fila ${row + 1}" },
			contentAlignment = Alignment.Center,
		) {
			Text("${row + 1}", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium,
				color = if (selected) colors.tertiary else colors.onSurfaceVariant)
			DropdownMenu(menu, { menu = false }) {
				val room = sheet.rows < SheetLimits.ROWS
				if (!header) MenuItem("Editar como formulario", MindIcons.EditNote) { menu = false; onForm(row) }
				MenuItem("Insertar fila encima", MindIcons.ArrowUpward, room) { menu = false; onChange { it.insertRows(row) } }
				MenuItem("Insertar fila debajo", MindIcons.ArrowDownward, room) { menu = false; onChange { it.insertRows(row + 1) } }
				MenuItem("Eliminar fila", MindIcons.Delete, sheet.rows > 1) { menu = false; onChange { it.deleteRow(row) } }
			}
		}
		Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) { cells() }
	}
}

@Composable
private fun ColumnHeader(sheet: Sheet, col: Int, selected: Boolean, modifier: Modifier, onChange: ((Sheet) -> Sheet) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val name = columnName(col)
	var open by remember { mutableStateOf(false) }
	Box(
		modifier.background(if (selected) colors.tertiaryContainer else colors.surfaceContainer)
			.clickable(onClickLabel = "Formato y acciones") { open = true }
			.semantics { contentDescription = "Columna $name" },
		contentAlignment = Alignment.Center,
	) {
		Text(name, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium,
			color = if (selected) colors.tertiary else colors.onSurfaceVariant)
		DropdownMenu(open, { open = false }) {
			val column = sheet.columns[col]
			val room = sheet.columns.size < SheetLimits.COLUMNS
			Text("Formato de ${sheet.columnTitle(col)}", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
				style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
			ColumnFormat.entries.forEach { format ->
				DropdownMenuItem({ Text(format.label) }, { open = false; onChange { it.withColumn(col) { old -> old.copy(format = format) } } },
					trailingIcon = if (column.format == format) ({ Icon(MindIcons.Check, "Actual", Modifier.size(18.dp)) }) else null)
			}
			HorizontalDivider()
			MenuItem("Más ancha", MindIcons.Add, column.width < 600) { onChange { it.withColumn(col) { old -> old.copy(width = old.width + 40) } } }
			MenuItem("Más estrecha", MindIcons.HorizontalRule, column.width > 40) { onChange { it.withColumn(col) { old -> old.copy(width = old.width - 40) } } }
			HorizontalDivider()
			MenuItem("Insertar a la izquierda", enabled = room) { open = false; onChange { it.insertColumn(col) } }
			MenuItem("Insertar a la derecha", enabled = room) { open = false; onChange { it.insertColumn(col + 1) } }
			MenuItem("Eliminar columna", MindIcons.Delete, sheet.columns.size > 1) { open = false; onChange { it.deleteColumn(col) } }
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetCell(
	evaluator: SheetEvaluator, sheet: Sheet, col: Int, row: Int, selected: Boolean, modifier: Modifier,
	onClick: () -> Unit, onLongClick: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val header = sheet.headerRow && row == 0
	val (value, text) = remember(evaluator, col, row) { evaluator.value(col, row) to evaluator.display(col, row) }
	val line = colors.surfaceVariant
	Box(
		modifier
			.drawBehind {
				val stroke = 1.dp.toPx()
				drawLine(line, Offset(size.width - stroke / 2, 0f), Offset(size.width - stroke / 2, size.height), stroke)
				drawLine(line, Offset(0f, size.height - stroke / 2), Offset(size.width, size.height - stroke / 2), stroke)
			}
			.then(if (selected) Modifier.background(colors.tertiaryContainer).border(2.dp, colors.tertiary) else Modifier)
			.combinedClickable(onLongClickLabel = "Acciones de la celda", onLongClick = onLongClick, onClick = onClick)
			.semantics {
				contentDescription = cellKey(col, row) + ": " + text.ifEmpty { "vacía" }
				this.selected = selected
			}
			.padding(horizontal = 8.dp),
		contentAlignment = if (value is Double) Alignment.CenterEnd else Alignment.CenterStart,
	) {
		Text(
			text, Modifier.clearAndSetSemantics {},
			style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
			fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
			color = if (value is CellError) colors.error else colors.onSurface,
			textAlign = if (value is Double) TextAlign.End else TextAlign.Start,
			maxLines = if (header) 2 else 1, overflow = TextOverflow.Ellipsis,
		)
	}
}

/** A row of the table as a form: one field per headed column, and its formulas already worked out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowForm(
	sheet: Sheet, row: Int, onDismiss: () -> Unit, onSave: (Map<Int, String>, Boolean) -> Unit, onDelete: () -> Unit,
) {
	val context = LocalContext.current
	val focus = LocalFocusManager.current
	val columns = remember(sheet) { sheet.formColumns }
	val inputs = remember(sheet, row) { columns.filter { sheet.formulaFor(it, row) == null } }
	val isNew = remember(sheet, row) { row >= sheet.rows || inputs.all { sheet.raw(it, row).isBlank() } }
	val values = remember(row) { mutableStateMapOf<Int, String>().apply { inputs.forEach { put(it, sheet.raw(it, row)) } } }
	val preview = remember(sheet, row, values.toMap()) {
		runCatching { SheetEvaluator(sheet.withFormRow(row, values.toMap())) }.getOrNull()
	}
	val filled = values.values.any { it.isNotBlank() }
	AppBottomSheet(onDismiss) {
		Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).imePadding()) { Column(
			Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text(if (isNew) "Nueva fila" else "Fila ${row + 1}", style = MaterialTheme.typography.titleLarge)
			columns.forEach { col ->
				val title = sheet.columnTitle(col)
				val format = sheet.columns[col].format
				if (col !in inputs) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 4.dp),
					verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
					Text(preview?.display(col, row).orEmpty().ifEmpty { "—" }, style = MaterialTheme.typography.titleMedium)
				}
				else {
					val value = values[col].orEmpty()
					if (format == ColumnFormat.DATE) Row(verticalAlignment = Alignment.CenterVertically) {
						Box(Modifier.weight(1f)) {
							OutlinedTextField(displayValue(value.ifBlank { null }, format), {}, Modifier.fillMaxWidth().clearAndSetSemantics {},
								readOnly = true, label = { Text(title) }, trailingIcon = { Icon(MindIcons.Event, null) })
							Box(Modifier.matchParentSize().clickable(onClickLabel = "Elegir fecha") {
								focus.clearFocus()
								pickDay(context, value) { values[col] = it }
							}.semantics { contentDescription = "$title: ${displayValue(value.ifBlank { null }, format).ifEmpty { "sin fecha" }}" })
						}
						if (value.isNotEmpty()) DesignIconButton(MindIcons.Close, "Quitar $title") { values[col] = "" }
					}
					else {
						val numeric = format in listOf(ColumnFormat.NUMBER, ColumnFormat.CURRENCY, ColumnFormat.PERCENT)
						OutlinedTextField(
							value, { values[col] = it.clip(SheetLimits.CELL_LENGTH) }, Modifier.fillMaxWidth(), label = { Text(title) },
							singleLine = true,
							suffix = when (format) { ColumnFormat.CURRENCY -> ({ Text("€") }); else -> null },
							keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences,
								keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
								imeAction = if (col == inputs.last()) ImeAction.Done else ImeAction.Next),
						)
						val options = remember(sheet, col) { sheet.suggestions(col) }.filter { it != value && it.startsWith(value, ignoreCase = true) }
						if (options.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							options.forEach { SuggestionChip({ values[col] = it }, { Text(it) }) }
						}
					}
				}
			}
			if (inputs.isEmpty()) Text("Esta fila solo tiene fórmulas. Edítalas tocando sus celdas.")
			}
			// Always in reach, also over the keyboard.
			ActionRow(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
				PillAction("Guardar", MindIcons.Check, { onSave(values.toMap(), false) }, enabled = filled || !isNew, primary = true)
				if (isNew) PillAction("Y otra", MindIcons.Add, { onSave(values.toMap(), true) }, enabled = filled && row + 1 < SheetLimits.ROWS,
					description = "Guardar y añadir otra fila")
				else PillAction("Eliminar", MindIcons.Delete, onDelete, description = "Eliminar fila ${row + 1}")
			}
		}
	}
}
