package com.example.cleannotes.presentation.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.ui.components.ListEndSpace
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.theme.InkMuted
import com.example.cleannotes.presentation.ui.theme.MauveBadge
import com.example.cleannotes.presentation.ui.theme.MauveBadgeInk
import com.example.cleannotes.presentation.ui.theme.MauveBadgeLight
import com.example.cleannotes.presentation.ui.theme.MauveBadgeLightInk
import com.example.cleannotes.presentation.ui.theme.ObsidianMuted
import com.example.cleannotes.presentation.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CardShape = RoundedCornerShape(16.dp)
private const val RecentNotes = 4
private val Tabular = TextStyle(fontFeatureSettings = "tnum")

/** What the home screen shows for one day: its tasks, in time order, and the latest notes. */
internal data class HomeDay(
	val tasks: List<Note>,
	val done: Int,
	val recent: List<Note>,
)

/** Tasks due on the day of [now], ordered by time, and the most recently edited notes. */
internal fun homeDay(notes: List<Note>, tasks: List<Note>, now: Long): HomeDay {
	val today = DateUtils.dayKey(now)
	val due = tasks
		.filter { task -> task.document.reminder?.at?.let { DateUtils.dayKey(it) == today } == true }
		.sortedWith(compareBy<Note> { it.document.reminder?.at }.thenBy { it.id })
	return HomeDay(
		tasks = due,
		done = due.count { it.document.reminderCompleted },
		recent = notes.sortedWith(compareByDescending<Note> { it.timestamp }.thenByDescending { it.id })
			.take(RecentNotes),
	)
}

private class HomeTones(val badge: Color, val badgeInk: Color, val muted: Color)

@Composable
private fun homeTones(): HomeTones {
	val colors = MaterialTheme.colorScheme
	return if (colors.background.luminance() < 0.5f)
		HomeTones(MauveBadge, MauveBadgeInk, ObsidianMuted)
	else HomeTones(MauveBadgeLight, MauveBadgeLightInk, InkMuted)
}

/** The app speaks Spanish, so the date does too, whatever language the phone uses. */
private val Spanish: Locale = Locale.forLanguageTag("es-ES")

internal fun todayLabel(now: Long): String =
	SimpleDateFormat("EEEE, d 'de' MMMM", Spanish).format(Date(now))
		.replaceFirstChar { it.titlecase(Spanish) }

/**
 * Today at a glance: the date, the two things to do from here (write, or send files to the
 * web), the day's tasks and the latest notes. Each fact appears once.
 */
@Composable
fun HomeDashboard(
	notes: List<Note>,
	tasks: List<Note>,
	folderNames: Map<Int, String>,
	onOpen: (Note) -> Unit,
	onSelect: (Note) -> Unit,
	onCreate: () -> Unit,
	onToggleTask: (Note) -> Unit,
	onSeeAll: () -> Unit,
	selectedIds: Set<Int> = emptySet(),
	bottomSpace: Dp = ListEndSpace,
	now: Long = remember { System.currentTimeMillis() },
	/** Sends files to Documentos on the web; absent while the phone is not linked. */
	onUpload: (() -> Unit)? = null,
	uploading: Boolean = false,
) {
	val day = remember(notes, tasks, now) { homeDay(notes, tasks, now) }
	var pendingOnly by rememberSaveable { mutableStateOf(false) }
	// With nothing done yet there is nothing to hide, so the filter only applies once it can.
	val hiding = pendingOnly && day.done > 0
	val shownTasks = if (hiding) day.tasks.filterNot { it.document.reminderCompleted } else day.tasks
	val selecting = selectedIds.isNotEmpty()
	LazyColumn(
		contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = bottomSpace),
	) {
		item(key = "today") {
			Text(
				todayLabel(now),
				Modifier.semantics { heading() },
				style = MaterialTheme.typography.headlineSmall,
				fontWeight = FontWeight.SemiBold,
			)
		}
		item(key = "actions") {
			QuickActions(onCreate, enabled = !selecting, onUpload, uploading,
				Modifier.padding(top = 16.dp, bottom = 28.dp))
		}
		item(key = "tasks-header") {
			TasksHeader(day, hiding, onFilter = { pendingOnly = it })
		}
		item(key = "tasks") {
			Group(Modifier.padding(top = 12.dp)) {
				if (shownTasks.isEmpty()) Text(
					if (day.tasks.isEmpty()) "No tienes tareas para hoy." else "Todo hecho por hoy.",
					Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				shownTasks.forEachIndexed { index, task ->
					if (index > 0) RowDivider()
					val folder = task.folderId?.let(folderNames::get)
					TaskRow(
						task,
						link = folder ?: task.document.tags.firstOrNull()?.let { "#$it" },
						linkIsFolder = folder != null,
						selecting = selecting,
						selected = task.id in selectedIds,
						onToggle = { if (selecting) onSelect(task) else onToggleTask(task) },
						onOpen = { onOpen(task) },
						onSelect = { onSelect(task) },
					)
				}
			}
		}
		item(key = "notes-header") {
			NotesHeader(notes.size, onSeeAll, Modifier.padding(top = 28.dp))
		}
		item(key = "notes") {
			Group(Modifier.padding(top = 4.dp)) {
				if (notes.isEmpty()) Text(
					"Todavía no hay notas.",
					Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				day.recent.forEachIndexed { index, note ->
					if (index > 0) RowDivider()
					RecentNoteRow(
						note,
						selecting = selecting,
						selected = note.id in selectedIds,
						onOpen = { onOpen(note) },
						onSelect = { onSelect(note) },
					)
				}
			}
		}
	}
}

/** Writing comes first and takes the room; sending files to the web sits beside it. */
@Composable
private fun QuickActions(
	onCreate: () -> Unit,
	enabled: Boolean,
	onUpload: (() -> Unit)?,
	uploading: Boolean,
	modifier: Modifier,
) {
	val colors = MaterialTheme.colorScheme
	ActionRow(modifier) {
		ActionButton(
			"Nueva nota", MindIcons.Add, onCreate, enabled,
			container = colors.onSurface, content = colors.surface,
		)
		if (onUpload != null) ActionButton(
			if (uploading) "Subiendo…" else "Subir",
			MindIcons.Upload, onUpload, enabled && !uploading,
			container = colors.surfaceContainer, content = colors.onSurface,
			border = BorderStroke(1.dp, colors.surfaceVariant),
			description = if (uploading) "Subiendo archivos a Documentos" else "Subir archivos a Documentos",
			busy = uploading,
		)
	}
}

/**
 * The first button takes whatever the others leave on the line. When large text leaves no room
 * for every label in full, the buttons stack, each the full width.
 */
@Composable
private fun ActionRow(modifier: Modifier, content: @Composable () -> Unit) {
	Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
		val gap = 8.dp.roundToPx()
		val width = constraints.maxWidth
		val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
		val rest = natural.drop(1).sum() + gap * (measurables.size - 1)
		val fits = natural.first() + rest <= width
		val placeables =
			if (fits) measurables.mapIndexed { index, item ->
				val w = if (index == 0) width - rest else natural[index]
				item.measure(Constraints.fixedWidth(w))
			}
			else measurables.map { it.measure(Constraints.fixedWidth(width)) }
		val height =
			if (fits) placeables.maxOf { it.height }
			else placeables.sumOf { it.height } + gap * (placeables.size - 1)
		layout(width, height) {
			var x = 0
			var y = 0
			placeables.forEach {
				it.placeRelative(x, if (fits) (height - it.height) / 2 else y)
				if (fits) x += it.width + gap else y += it.height + gap
			}
		}
	}
}

@Composable
private fun ActionButton(
	label: String,
	icon: ImageVector,
	onClick: () -> Unit,
	enabled: Boolean,
	container: Color,
	content: Color,
	modifier: Modifier = Modifier,
	border: BorderStroke? = null,
	description: String? = null,
	busy: Boolean = false,
) {
	Surface(
		onClick = onClick,
		enabled = enabled,
		shape = CircleShape,
		color = container,
		contentColor = content,
		border = border,
		modifier = modifier.then(
			if (description != null) Modifier.clearAndSetSemantics {
				contentDescription = description
				role = Role.Button
			} else Modifier
		),
	) {
		Row(
			Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
		) {
			if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp)
			else Icon(icon, null, Modifier.size(20.dp))
			Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, softWrap = false)
		}
	}
}

/** One rounded block holding a list of rows, so a section reads as a single thing. */
@Composable
private fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = CardShape,
		color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
	) {
		Column { content() }
	}
}

@Composable
private fun RowDivider() =
	HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant)

@Composable
private fun CountBadge(text: String, description: String = text) {
	val tones = homeTones()
	Surface(shape = CircleShape, color = tones.badge, contentColor = tones.badgeInk) {
		Text(
			text,
			Modifier.clearAndSetSemantics { contentDescription = description }
				.padding(horizontal = 8.dp, vertical = 2.dp),
			style = MaterialTheme.typography.labelSmall.merge(Tabular),
			fontWeight = FontWeight.SemiBold,
		)
	}
}

/**
 * A section title on the left and its control on the right; when large text leaves no room
 * for both, the control moves under the title rather than breaking its words.
 */
@Composable
private fun HeaderRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	FlowRow(
		modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalArrangement = Arrangement.spacedBy(4.dp),
		itemVerticalAlignment = Alignment.CenterVertically,
	) {
		content()
	}
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
	Text(
		text,
		modifier.semantics { heading() },
		style = MaterialTheme.typography.titleMedium,
		fontWeight = FontWeight.SemiBold,
	)
}

/** The section title with how far the day has got, and a way to hide what is done. */
@Composable
private fun TasksHeader(day: HomeDay, hiding: Boolean, onFilter: (Boolean) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val total = day.tasks.size
	Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
		HeaderRow {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				SectionTitle("Tareas de hoy")
				if (total > 0) Text(
				"${day.done} de $total",
				Modifier.semantics {
					contentDescription = if (total == 1) "${day.done} de 1 tarea hecha" else "${day.done} de $total tareas hechas"
				},
				style = MaterialTheme.typography.labelLarge.merge(Tabular),
				color = tones.muted,
			)
			}
			if (day.done > 0) FilterPill("Ocultar hechas", hiding) { onFilter(!hiding) }
		}
		if (total > 0) LinearProgressIndicator(
			progress = { day.done.toFloat() / total },
			modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {},
			color = colors.onSurface,
			trackColor = colors.surfaceVariant,
			strokeCap = StrokeCap.Round,
			gapSize = 0.dp,
			drawStopIndicator = {},
		)
	}
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Box(
		Modifier.clip(CircleShape)
			.toggleable(selected, role = Role.Switch, onValueChange = { onClick() })
			.background(if (selected) colors.onSurface else Color.Transparent, CircleShape)
			.border(1.dp, if (selected) colors.onSurface else colors.surfaceVariant, CircleShape)
			.heightIn(min = 36.dp)
			.padding(horizontal = 14.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(
			label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) colors.surface else colors.onSurfaceVariant,
			softWrap = false,
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRow(
	task: Note,
	link: String?,
	linkIsFolder: Boolean,
	selecting: Boolean,
	selected: Boolean,
	onToggle: () -> Unit,
	onOpen: () -> Unit,
	onSelect: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val done = task.document.reminderCompleted
	val title = task.title.ifBlank { "Sin título" }
	Row(
		Modifier.fillMaxWidth()
			.background(if (selected) colors.surfaceContainerHigh else Color.Transparent)
			.combinedClickable(
				onClick = { if (selecting) onSelect() else onOpen() },
				onLongClick = onSelect,
				onLongClickLabel = "Seleccionar tarea",
			)
			.semantics { if (selecting) this.selected = selected }
			.heightIn(min = 60.dp)
			.padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Checkbox(
			if (selecting) selected else done,
			{ onToggle() },
			modifier = Modifier.semantics {
				contentDescription = when {
					selecting -> "Seleccionar $title"
					done -> "Marcar como pendiente: $title"
					else -> "Completar $title"
				}
			},
			colors = CheckboxDefaults.colors(
				checkedColor = colors.onSurface,
				checkmarkColor = colors.surface,
				uncheckedColor = colors.outline,
			),
		)
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			Text(
				title,
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = FontWeight.Medium,
				textDecoration = if (done) TextDecoration.LineThrough else null,
				color = if (done) tones.muted else colors.onSurface,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			link?.let { LinkChip(it, if (linkIsFolder) MindIcons.FolderOpen else MindIcons.Label) }
		}
		task.document.reminder?.at?.let { at ->
			Text(
				DateUtils.getTime(at),
				Modifier.padding(start = 12.dp),
				style = MaterialTheme.typography.labelLarge.merge(Tabular),
				color = tones.muted,
			)
		}
	}
}

@Composable
private fun LinkChip(text: String, icon: ImageVector) {
	val colors = MaterialTheme.colorScheme
	Surface(shape = CircleShape, color = colors.surfaceContainer, contentColor = colors.onSurfaceVariant) {
		Row(
			Modifier.padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Icon(icon, null, Modifier.size(14.dp))
			Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
	}
}

@Composable
private fun NotesHeader(count: Int, onSeeAll: () -> Unit, modifier: Modifier) {
	HeaderRow(modifier) {
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			SectionTitle("Notas recientes")
			if (count > 0) CountBadge("$count", if (count == 1) "1 nota" else "$count notas")
		}
		if (count > 0) TextButton(
			onClick = onSeeAll,
			colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
		) {
			Text("Ver todas", style = MaterialTheme.typography.labelLarge, softWrap = false)
			Icon(MindIcons.Arrow, null, Modifier.padding(start = 4.dp).size(16.dp))
		}
	}
}

/** A full-width row, so titles and summaries get the whole line instead of half of it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentNoteRow(
	note: Note,
	selecting: Boolean,
	selected: Boolean,
	onOpen: () -> Unit,
	onSelect: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val title = note.title.ifBlank { "Sin título" }
	val edited = note.timestamp
	val date = when {
		DateUtils.isToday(edited) -> DateUtils.getTime(edited)
		DateUtils.isYesterday(edited) -> "Ayer"
		else -> DateUtils.shortDate(edited)
	}
	Row(
		Modifier.fillMaxWidth()
			.background(if (selected) colors.surfaceContainerHigh else Color.Transparent)
			.combinedClickable(
				onClick = { if (selecting) onSelect() else onOpen() },
				onLongClick = onSelect,
				onLongClickLabel = if (selecting) "Alternar selección" else "Seleccionar nota",
			)
			.semantics { if (selecting) this.selected = selected }
			.heightIn(min = 60.dp)
			.padding(horizontal = 16.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(
				title,
				style = MaterialTheme.typography.titleSmall,
				fontStyle = if (note.title.isBlank()) FontStyle.Italic else FontStyle.Normal,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			// Only the note's own summary: the body stays private on the home screen.
			note.document.subtitle.takeIf { it.isNotBlank() }?.let {
				Text(
					it,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		if (selected) Icon(MindIcons.CheckCircle, null, Modifier.size(20.dp), tint = colors.onSurface)
		else Text(date, style = MaterialTheme.typography.labelMedium.merge(Tabular), color = tones.muted)
	}
}
