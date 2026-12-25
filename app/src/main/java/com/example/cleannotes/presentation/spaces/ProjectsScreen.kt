package com.example.cleannotes.presentation.spaces

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.ui.theme.labelTones
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.workspace.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun BoardColor.tint(): Color {
	val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
	return when (this) {
		BoardColor.SLATE -> if (dark) Color(0xFF9AA1AC) else Color(0xFF6B6F78)
		BoardColor.BLUE -> if (dark) Color(0xFF6EA8FE) else Color(0xFF2E6CC4)
		BoardColor.PURPLE -> if (dark) Color(0xFFB9AEEB) else Color(0xFF6A5BB0)
		BoardColor.GREEN -> if (dark) Color(0xFF86CFA5) else Color(0xFF2F7D53)
		BoardColor.ORANGE -> if (dark) Color(0xFFF0B27A) else Color(0xFFB0611A)
	}
}

private val BoardColor.label: String
	get() = when (this) {
		BoardColor.SLATE -> "Gris"
		BoardColor.BLUE -> "Azul"
		BoardColor.PURPLE -> "Morado"
		BoardColor.GREEN -> "Verde"
		BoardColor.ORANGE -> "Naranja"
	}

@Composable
private fun ColorDot(color: BoardColor, modifier: Modifier = Modifier) =
	Box(modifier.size(10.dp).background(color.tint(), CircleShape))

/** "Hoy", "Mañana" or the date, for a `yyyy-MM-dd` day. */
internal fun dueLabel(day: String, now: Long = System.currentTimeMillis()): String {
	val at = dayMillis(day) ?: return day
	val tomorrow = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
	val sameYear = day.take(4) == DateUtils.dayKey(now).take(4)
	return when (day) {
		DateUtils.dayKey(now) -> "Hoy"
		DateUtils.dayKey(tomorrow) -> "Mañana"
		else -> SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.forLanguageTag("es-ES")).format(Date(at))
	}
}

@Composable
fun ProjectsScreen(state: SpacesState, bottomSpace: Dp, actions: SpaceActions, onNew: () -> Unit) {
	val projects = state.workspace.liveProjects
	val today = remember { DateUtils.dayKey(System.currentTimeMillis()) }
	var editing by rememberSaveable { mutableStateOf<String?>(null) }
	var deleting by rememberSaveable { mutableStateOf<String?>(null) }
	LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomSpace)) {
		if (projects.isEmpty()) item(key = "empty") {
			EmptySpace(Space.PROJECTS, "Sin proyectos", "Un tablero con columnas para saber qué está pendiente, en curso o hecho.",
				"Nuevo proyecto", MindIcons.Add, onNew)
		}
		else item(key = "projects") {
			DesignGroup {
				projects.forEachIndexed { index, (id, project, _, _, _, updatedAt) ->
					if (index > 0) GroupDivider()
					val total = project.cards.size
					val done = project.doneCount
					SpaceRow(
						project.name,
						listOfNotNull(
							if (total == 0) "Sin tareas" else "$done de $total hechas",
							nextDue(project)?.let { "${if (it < today) "venció" else "vence"} ${dueLabel(it).replaceFirstChar(Char::lowercase)}" },
							isoMillis(updatedAt)?.let(DateUtils::recent),
						).joinToString(" · "),
						onClick = { actions.openProject(id) },
						leading = { SpaceIcon(Space.PROJECTS) },
						below = if (total == 0) null else ({
							LinearProgressIndicator(
								progress = { done.toFloat() / total },
								modifier = Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clearAndSetSemantics {},
								color = MaterialTheme.colorScheme.tertiary,
								trackColor = MaterialTheme.colorScheme.surfaceVariant,
								strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
							)
						}),
						trailing = {
							SpaceMenu("Acciones de ${project.name}") { close ->
								MenuItem("Editar nombre", MindIcons.EditNote) { close(); editing = id }
								MenuItem("Eliminar", MindIcons.Delete) { close(); deleting = id }
							}
						},
					)
				}
			}
		}
	}
	editing?.let(state.workspace::project)?.let { ProjectDialog(it.value, { editing = null }) { change -> actions.updateProject(it.id, change) } }
	deleting?.let(state.workspace::project)?.let { DeleteProject(it.value, { deleting = null }) { actions.deleteProject(it.id) } }
}

private fun nextDue(project: Project) =
	project.cards.filter { it.dueDate.isNotEmpty() && !project.isDone(it) }.minOfOrNull { it.dueDate }

@Composable
private fun ProjectDialog(project: Project, onDismiss: () -> Unit, onChange: ((Project) -> Project) -> Unit) =
	NameDialog("Editar proyecto", "Nombre", project.name, ProjectLimits.NAME, secondLabel = "Descripción (opcional)",
		secondInitial = project.description, secondLimit = ProjectLimits.DESCRIPTION, onDismiss = onDismiss) { name, description ->
		onDismiss()
		onChange { it.copy(name = name, description = description) }
	}

@Composable
private fun DeleteProject(project: Project, onDismiss: () -> Unit, onConfirm: () -> Unit) = ConfirmDelete(
	"Eliminar proyecto",
	"«${project.name}» y sus ${count(project.cards.size, "tarea", "tareas")} se eliminarán también en la web. Las notas vinculadas se conservan.",
	onDismiss, onConfirm,
)

private val CardSaver = Saver<BoardCard?, String>(
	{ card -> card?.let(WorkspaceJson::encodeToString).orEmpty() },
	{ text -> text.takeIf { it.isNotEmpty() }?.let { WorkspaceJson.decodeFromString<BoardCard>(it) } },
)

/**
 * One column at a time on a phone, swiping or tapping between them; several side by side where
 * there is room. [onChange] receives the change to make, so it lands on the latest version.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectBoardScreen(
	project: Project,
	state: SpacesState,
	initialCard: String?,
	onBack: () -> Unit,
	onChange: ((Project) -> Project) -> Unit,
	onDelete: () -> Unit,
	onOpenNote: (Int) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val scope = rememberCoroutineScope()
	val opened = remember { initialCard?.let { id -> project.cards.firstOrNull { it.id == id } } }
	val pager = rememberPagerState(
		initialPage = opened?.let { card -> project.columns.indexOfFirst { it.id == card.columnId } }?.coerceAtLeast(0) ?: 0,
	) { project.columns.size }
	var card by rememberSaveable(stateSaver = CardSaver) { mutableStateOf(opened) }
	var editing by rememberSaveable { mutableStateOf(false) }
	var managing by rememberSaveable { mutableStateOf(false) }
	var deleting by rememberSaveable { mutableStateOf(false) }
	val current = project.columns.getOrNull(pager.currentPage) ?: project.columns.first()
	Scaffold(
		containerColor = colors.surface,
		contentWindowInsets = WindowInsets.safeDrawing,
		topBar = {
			ScreenTopBar(project.name, onBack) {
				DesignIconButton(MindIcons.Tune, "Columnas del tablero") { managing = true }
				SpaceMenu("Acciones del proyecto") { close ->
					MenuItem("Nombre y descripción", MindIcons.EditNote) { close(); editing = true }
					MenuItem("Eliminar proyecto", MindIcons.Delete) { close(); deleting = true }
				}
			}
		},
		floatingActionButton = {
			if (project.cards.size < ProjectLimits.CARDS) ExtendedFloatingActionButton(
				text = { Text("Añadir tarea") }, icon = { Icon(MindIcons.Add, "Añadir tarea") },
				onClick = { card = BoardCard(newId(), current.id, "") },
				containerColor = colors.tertiary, contentColor = colors.onTertiary, shape = RoundedCornerShape(16.dp),
			)
		},
	) { padding ->
		Column(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
			val chips = rememberScrollState()
			LaunchedEffect(pager.currentPage, chips.maxValue) {
				if (project.columns.size > 1) chips.animateScrollTo(chips.maxValue * pager.currentPage / (project.columns.size - 1))
			}
			Row(
				Modifier.fillMaxWidth().horizontalScroll(chips).padding(horizontal = 20.dp, vertical = 8.dp).selectableGroup(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				project.columns.forEachIndexed { index, column ->
					ChoiceChip(
						"${column.name}  ${project.cardsIn(column.id).size}", index == pager.currentPage,
						leading = { ColorDot(column.color) },
					) { scope.launch { pager.animateScrollToPage(index) } }
				}
			}
			BoxWithConstraints(Modifier.weight(1f)) {
				val wide = maxWidth >= 600.dp
				HorizontalPager(
					pager,
					pageSize = if (wide) PageSize.Fixed(320.dp) else PageSize.Fill,
					contentPadding = PaddingValues(horizontal = 12.dp),
					key = { project.columns.getOrNull(it)?.id ?: it },
					verticalAlignment = Alignment.Top,
				) { page ->
					val column = project.columns.getOrNull(page) ?: return@HorizontalPager
					val cards = project.cardsIn(column.id)
					LazyColumn(
						Modifier.fillMaxSize(),
						contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						if (wide) item(key = "title") { SectionHeading(column.name, count = cards.size) }
						if (cards.isEmpty()) item(key = "empty") {
							Text("Nada en «${column.name}».", Modifier.padding(horizontal = 8.dp, vertical = 24.dp),
								color = colors.onSurfaceVariant)
						}
						itemsIndexed(cards, key = { _, item -> item.id }) { index, item ->
							CardTile(
								project, column, item, state.note(item.noteId), index > 0, index < cards.lastIndex,
								Modifier.animateItem(), onOpen = { card = item }, onChange,
							)
						}
					}
				}
			}
		}
	}
	card?.let { draft ->
		CardSheet(
			project, draft, isNew = project.cards.none { it.id == draft.id }, state,
			onDraft = { card = it },
			onSave = { saved -> onChange { it.moveCard(saved.id, saved.columnId).withCard(saved) } },
			onDelete = { card = null; onChange { it.withoutCard(draft.id) } },
			onDismiss = { card = null },
			onOpenNote = onOpenNote,
		)
	}
	if (editing) ProjectDialog(project, { editing = false }, onChange)
	if (deleting) DeleteProject(project, { deleting = false }, onDelete)
	if (managing) ColumnsSheet(project, onChange) { managing = false }
}

@Composable
private fun CardTile(
	project: Project, column: BoardColumn, card: BoardCard, note: Note?, canRise: Boolean, canFall: Boolean,
	modifier: Modifier, onOpen: () -> Unit, onChange: ((Project) -> Project) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val done = column.completed
	val overdue = !done && card.dueDate.isNotEmpty() && card.dueDate < DateUtils.dayKey(System.currentTimeMillis())
	Surface(
		modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
	) {
		Row(Modifier.clickable(onClickLabel = "Editar tarea", onClick = onOpen).padding(start = 4.dp, top = 4.dp, bottom = 8.dp)) {
			// Without a column for what is done there is nowhere to tick it off to.
			if (project.columns.any { it.completed != done }) Checkbox(
				done, { onChange { it.toggleDone(card.id) } },
				Modifier.semantics { contentDescription = if (done) "Reabrir ${card.title}" else "Completar ${card.title}" },
				colors = CheckboxDefaults.colors(checkedColor = colors.tertiary, checkmarkColor = colors.onTertiary, uncheckedColor = colors.outline),
			) else Spacer(Modifier.width(12.dp))
			Column(Modifier.weight(1f).padding(top = 13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
				Text(
					card.title, style = MaterialTheme.typography.titleSmall,
					textDecoration = if (done) TextDecoration.LineThrough else null,
					color = if (done) labelTones().muted else colors.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis,
				)
				if (card.description.isNotBlank()) Text(card.description, style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
				if (card.priority != CardPriority.NONE || card.dueDate.isNotEmpty() || note != null) FlowRow(
					Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
				) {
					val tones = labelTones()
					when (card.priority) {
						CardPriority.NONE -> {}
						CardPriority.HIGH -> Tag("Prioridad alta", null, colors.errorContainer, colors.onErrorContainer)
						CardPriority.MEDIUM -> Tag("Prioridad media", null, tones.lilac, tones.onLilac)
						CardPriority.LOW -> Tag("Prioridad baja", null, colors.surfaceContainer, colors.onSurfaceVariant)
					}
					if (card.dueDate.isNotEmpty()) Tag(
						dueLabel(card.dueDate), MindIcons.Event,
						if (overdue) colors.errorContainer else colors.surfaceContainer,
						if (overdue) colors.onErrorContainer else colors.onSurfaceVariant,
						if (overdue) "Venció: ${dueLabel(card.dueDate)}" else "Vence: ${dueLabel(card.dueDate)}",
					)
					if (note != null) Tag(note.title.ifBlank { "Sin título" }, MindIcons.StickyNote2, colors.surfaceContainer, colors.onSurfaceVariant)
				}
			}
			SpaceMenu("Acciones de ${card.title}") { close ->
				project.columns.filter { it.id != column.id }.forEach { target ->
					DropdownMenuItem({ Text("Mover a ${target.name}") }, { close(); onChange { it.moveCard(card.id, target.id) } },
						leadingIcon = { ColorDot(target.color, Modifier.padding(5.dp)) })
				}
				HorizontalDivider()
				MenuItem("Subir", MindIcons.ArrowUpward, canRise) { close(); onChange { it.shiftCard(card.id, -1) } }
				MenuItem("Bajar", MindIcons.ArrowDownward, canFall) { close(); onChange { it.shiftCard(card.id, 1) } }
			}
		}
	}
}

@Composable
private fun Tag(
	text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, container: Color, content: Color, description: String = text,
) {
	Surface(shape = CircleShape, color = container, contentColor = content) {
		Row(
			Modifier.padding(horizontal = 9.dp, vertical = 3.dp).clearAndSetSemantics { contentDescription = description },
			verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			if (icon != null) Icon(icon, null, Modifier.size(14.dp))
			Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
	}
}

/** An existing task saves when the sheet closes; a new one only with its button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardSheet(
	project: Project, card: BoardCard, isNew: Boolean, state: SpacesState,
	onDraft: (BoardCard) -> Unit, onSave: (BoardCard) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit, onOpenNote: (Int) -> Unit,
) {
	val context = LocalContext.current
	var picking by remember { mutableStateOf(false) }
	val requester = remember { FocusRequester() }
	val latest by rememberUpdatedState(card)
	fun store(): Boolean {
		if (latest.title.isBlank()) return false
		onSave(latest.copy(title = latest.title.trim(), description = latest.description.trim()))
		return true
	}
	AppBottomSheet({ if (!isNew) store(); onDismiss() }) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Text(if (isNew) "Nueva tarea" else "Editar tarea", style = MaterialTheme.typography.titleLarge)
			OutlinedTextField(card.title, { onDraft(card.copy(title = it.replace('\n', ' ').clip(ProjectLimits.CARD_TITLE))) },
				label = { Text("Título") }, modifier = Modifier.fillMaxWidth().focusRequester(requester), maxLines = 4,
				keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
			if (isNew) LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
			OutlinedTextField(card.description, { onDraft(card.copy(description = it.clip(ProjectLimits.CARD_DESCRIPTION))) },
				label = { Text("Descripción (opcional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 8,
				keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
			Choices("Columna") {
				project.columns.forEach { column ->
					ChoiceChip(column.name, card.columnId == column.id, role = Role.RadioButton,
						leading = { ColorDot(column.color) }) { onDraft(card.copy(columnId = column.id)) }
				}
			}
			Choices("Prioridad") {
				CardPriority.entries.forEach { priority ->
					ChoiceChip(priority.label, card.priority == priority, role = Role.RadioButton) { onDraft(card.copy(priority = priority)) }
				}
			}
			DesignGroup {
				SpaceRow(
					if (card.dueDate.isEmpty()) "Sin fecha límite" else dueLabel(card.dueDate), "Fecha límite",
					onClick = { pickDay(context, card.dueDate) { onDraft(latest.copy(dueDate = it)) } },
					leading = { DesignIcon(MindIcons.Event) },
					trailing = {
						if (card.dueDate.isNotEmpty()) DesignIconButton(MindIcons.Close, "Quitar fecha límite") { onDraft(card.copy(dueDate = "")) }
					},
				)
				GroupDivider()
				val note = state.note(card.noteId)
				SpaceRow(
					when {
						card.noteId == null -> "Vincular una nota"
						note == null -> "Nota no disponible en el móvil"
						else -> note.title.ifBlank { "Sin título" }
					},
					if (card.noteId == null) "Ábrela luego desde la tarea" else "Nota vinculada",
					onClick = {
						if (card.noteId == null) picking = true
						else note?.id?.let { id -> if (!isNew) store(); onDismiss(); onOpenNote(id) }
					},
					leading = { DesignIcon(MindIcons.StickyNote2) },
					trailing = {
						if (card.noteId != null) DesignIconButton(MindIcons.Close, "Desvincular nota") {
							onDraft(card.copy(noteId = null, noteBlockId = null))
						}
					},
				)
			}
			Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
				if (!isNew) TextButton(onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
					Text("Eliminar")
				}
				Spacer(Modifier.weight(1f))
				PillAction(if (isNew) "Añadir" else "Listo", MindIcons.Check, { if (store()) onDismiss() },
					enabled = card.title.isNotBlank(), primary = true)
			}
		}
	}
	if (picking) NotePicker(
		state.notes.filter { !it.isReminder && it.id in state.noteIds },
		"Las notas se pueden vincular cuando el móvil se haya sincronizado con la web.", { picking = false },
	) { note ->
		picking = false
		onDraft(card.copy(noteId = state.noteIds[note.id], noteBlockId = null))
	}
}

@Composable
private fun Choices(label: String, content: @Composable () -> Unit) {
	Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
		FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnsSheet(project: Project, onChange: ((Project) -> Project) -> Unit, onDismiss: () -> Unit) {
	fun change(id: String, transform: (BoardColumn) -> BoardColumn) =
		onChange { board -> board.copy(columns = board.columns.map { if (it.id == id) transform(it) else it }) }
	fun move(id: String, step: Int) = onChange { board ->
		val from = board.columns.indexOfFirst { it.id == id }
		if (from < 0 || from + step !in board.columns.indices) board
		else board.copy(columns = board.columns.toMutableList().apply { add(from + step, removeAt(from)) })
	}
	AppBottomSheet(onDismiss) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("Columnas", style = MaterialTheme.typography.titleLarge)
			Text("Lo que llega a una columna terminada cuenta como hecho. Al eliminar una columna, sus tareas pasan a la de al lado.", style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant)
			project.columns.forEachIndexed { index, column ->
				key(column.id) {
					var name by rememberSaveable { mutableStateOf(column.name) }
					Row(verticalAlignment = Alignment.CenterVertically) {
						var choosing by remember { mutableStateOf(false) }
						Box {
							IconButton({ choosing = true }) {
								ColorDot(column.color, Modifier.size(18.dp).semantics { contentDescription = "Color de ${column.name}: ${column.color.label}" })
							}
							DropdownMenu(choosing, { choosing = false }) {
								BoardColor.entries.forEach { color ->
									DropdownMenuItem({ Text(color.label) }, { choosing = false; change(column.id) { it.copy(color = color) } },
										leadingIcon = { ColorDot(color, Modifier.size(16.dp)) })
								}
							}
						}
						OutlinedTextField(
							name,
							{ value ->
								name = value.clip(ProjectLimits.COLUMN_NAME)
								if (name.isNotBlank()) change(column.id) { it.copy(name = name.trim()) }
							},
							Modifier.weight(1f), singleLine = true, isError = name.isBlank(),
							supportingText = if (column.completed) ({ Text("Terminada") }) else null,
							keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
						)
						SpaceMenu("Acciones de la columna ${column.name}") { close ->
							MenuItem(if (column.completed) "No cuenta como hecha" else "Cuenta como hecha", MindIcons.CheckCircle) {
								close(); change(column.id) { it.copy(completed = !it.completed) }
							}
							MenuItem("Mover antes", MindIcons.ArrowUpward, index > 0) { close(); move(column.id, -1) }
							MenuItem("Mover después", MindIcons.ArrowDownward, index < project.columns.lastIndex) { close(); move(column.id, 1) }
							MenuItem("Eliminar columna", MindIcons.Delete, project.columns.size > 1) { close(); onChange { it.withoutColumn(column.id) } }
						}
					}
				}
			}
			ActionRow(Modifier.padding(top = 4.dp)) {
				PillAction("Añadir columna", MindIcons.Add, {
					onChange { board ->
						if (board.columns.size >= ProjectLimits.COLUMNS) board
						else board.copy(columns = board.columns + BoardColumn(newId(), "Nueva columna", BoardColor.ORANGE))
					}
				}, enabled = project.columns.size < ProjectLimits.COLUMNS)
				PillAction("Listo", MindIcons.Check, onDismiss, primary = true)
			}
		}
	}
}
