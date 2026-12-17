package com.example.cleannotes.presentation.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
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

private val CardShape = RoundedCornerShape(16.dp)
private const val RecentNotes = 4
private val Tabular = TextStyle(fontFeatureSettings = "tnum")

/** What the summary strip and the task list show for one day. */
internal data class HomeDay(
	val tasks: List<Note>,
	val done: Int,
	val newNotes: Int,
	val linkedNotes: Int,
	val recent: List<Note>,
)

/**
 * Tasks due on the day of [now], ordered by time. "Linked" notes share a folder with one of
 * those tasks, which is the link the task cards show.
 */
internal fun homeDay(notes: List<Note>, tasks: List<Note>, now: Long): HomeDay {
	val today = DateUtils.dayKey(now)
	val due = tasks
		.filter { task -> task.document.reminder?.at?.let { DateUtils.dayKey(it) == today } == true }
		.sortedWith(compareBy<Note> { it.document.reminder?.at }.thenBy { it.id })
	val folders = due.mapNotNull { it.folderId }.toSet()
	return HomeDay(
		tasks = due,
		done = due.count { it.document.reminderCompleted },
		newNotes = notes.count { DateUtils.dayKey(it.creationTimestamp()) == today },
		linkedNotes = notes.count { it.folderId != null && it.folderId in folders },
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

@Composable
private fun todayLabel(now: Long): String {
	val locale = LocalConfiguration.current.locales[0]
	return remember(now, locale) {
		// Spanish abbreviations come with a trailing dot on some Android versions.
		SimpleDateFormat("EEEE, d MMM yyyy", locale).format(Date(now)).replace(".", "")
	}
}

/** Today's tasks and the latest notes, with a summary of both on top. */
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
	val shownTasks = if (pendingOnly) day.tasks.filterNot { it.document.reminderCompleted } else day.tasks
	val selecting = selectedIds.isNotEmpty()
	LazyColumn(
		contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomSpace),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		item(key = "date") { DateRow(todayLabel(now), onCreate, enabled = !selecting, onUpload, uploading) }
		item(key = "summary") {
			SummaryStrip(day, notes.size, Modifier.padding(top = 8.dp, bottom = 16.dp))
		}
		item(key = "tasks-header") {
			TasksHeader(
				pending = day.tasks.size - day.done,
				pendingOnly = pendingOnly,
				onFilter = { pendingOnly = it },
			)
		}
		items(shownTasks, key = { "task-${it.id}" }) { task ->
			TaskCard(
				task,
				link = task.folderId?.let(folderNames::get) ?: task.document.tags.firstOrNull()?.let { "#$it" },
				linkIsFolder = task.folderId?.let(folderNames::get) != null,
				selecting = selecting,
				selected = task.id in selectedIds,
				onToggle = { if (selecting) onSelect(task) else onToggleTask(task) },
				onOpen = { onOpen(task) },
				onSelect = { onSelect(task) },
				modifier = Modifier.animateItem(),
			)
		}
		if (shownTasks.isEmpty()) item(key = "tasks-empty") {
			Text(
				if (day.tasks.isEmpty()) "No tienes tareas para hoy." else "Todo hecho por hoy.",
				Modifier.padding(vertical = 12.dp),
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
		item(key = "notes-header") {
			NotesHeader(notes.size, onSeeAll, Modifier.padding(top = 20.dp))
		}
		day.recent.chunked(2).forEachIndexed { index, pair ->
			item(key = "notes-row-$index") {
				Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
					horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					pair.forEach { note ->
						RecentNoteCard(
							note,
							selecting = selecting,
							selected = note.id in selectedIds,
							onOpen = { onOpen(note) },
							onSelect = { onSelect(note) },
							modifier = Modifier.weight(1f).fillMaxHeight(),
						)
					}
					if (pair.size == 1) Spacer(Modifier.weight(1f))
				}
			}
		}
		if (notes.isEmpty()) item(key = "notes-empty") {
			Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				Text("Todavía no hay notas.", style = MaterialTheme.typography.bodyMedium)
				PillButton("Crear una nota", onCreate)
			}
		}
	}
}

@Composable
private fun DateRow(
	date: String,
	onCreate: () -> Unit,
	enabled: Boolean,
	onUpload: (() -> Unit)?,
	uploading: Boolean,
) {
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(date, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
			Text(
				"Tareas de hoy y notas",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
		if (onUpload != null) {
			UploadButton(onUpload, uploading, enabled)
			Spacer(Modifier.width(8.dp))
		}
		PillButton("Nueva nota", onCreate, icon = MindIcons.Add, enabled = enabled)
	}
}

/** A quiet round button beside "Nueva nota" that sends files to Documentos on the web. */
@Composable
private fun UploadButton(onClick: () -> Unit, uploading: Boolean, enabled: Boolean) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		enabled = enabled && !uploading,
		shape = CircleShape,
		color = colors.surfaceContainer,
		contentColor = colors.onSurface,
		border = BorderStroke(1.dp, colors.surfaceVariant),
		modifier = Modifier.size(40.dp).semantics {
			contentDescription = if (uploading) "Subiendo archivos a Documentos" else "Subir archivos a Documentos"
		},
	) {
		Box(contentAlignment = Alignment.Center) {
			if (uploading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
			else Icon(MindIcons.Upload, null, Modifier.size(20.dp))
		}
	}
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit, icon: ImageVector? = null, enabled: Boolean = true) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		enabled = enabled,
		shape = CircleShape,
		color = colors.onSurface,
		contentColor = colors.surface,
	) {
		Row(
			Modifier.heightIn(min = 40.dp).padding(start = if (icon != null) 12.dp else 16.dp, end = 16.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			icon?.let { Icon(it, null, Modifier.size(18.dp)) }
			Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
		}
	}
}

@Composable
private fun SummaryCard(modifier: Modifier, content: @Composable () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier,
		shape = CardShape,
		color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
	) {
		Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
	}
}

@Composable
private fun SummaryStrip(day: HomeDay, noteCount: Int, modifier: Modifier) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val total = day.tasks.size
	val progress = if (total == 0) 0f else day.done.toFloat() / total
	Row(modifier.fillMaxWidth().height(IntrinsicSize.Min),
		horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		SummaryCard(Modifier.weight(1f).fillMaxHeight()) {
			Text("Tareas de hoy", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
			Row(verticalAlignment = Alignment.Bottom) {
				Text(
					"${day.done} / $total",
					Modifier.weight(1f),
					style = MaterialTheme.typography.headlineSmall.merge(Tabular),
					fontWeight = FontWeight.SemiBold,
				)
				Text(
					"${(progress * 100).toInt()}%",
					style = MaterialTheme.typography.labelMedium.merge(Tabular),
					color = tones.muted,
				)
			}
			LinearProgressIndicator(
				progress = { progress },
				modifier = Modifier.fillMaxWidth().height(4.dp)
					.semantics { contentDescription = "${day.done} de $total tareas completadas" },
				color = colors.onSurface,
				trackColor = colors.surfaceVariant,
				strokeCap = StrokeCap.Round,
				gapSize = 0.dp,
				drawStopIndicator = {},
			)
		}
		SummaryCard(Modifier.weight(1f).fillMaxHeight()) {
			Text("Notas", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				Text(
					"$noteCount",
					style = MaterialTheme.typography.headlineSmall.merge(Tabular),
					fontWeight = FontWeight.SemiBold,
				)
				if (day.newNotes > 0) CountBadge(if (day.newNotes == 1) "1 nueva" else "${day.newNotes} nuevas")
			}
			Text(
				if (day.linkedNotes == 1) "1 vinculada a hoy" else "${day.linkedNotes} vinculadas a hoy",
				style = MaterialTheme.typography.bodySmall,
				color = tones.muted,
			)
		}
	}
}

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

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
	Text(
		text,
		modifier.semantics { heading() },
		style = MaterialTheme.typography.titleMedium,
		fontWeight = FontWeight.SemiBold,
	)
}

@Composable
private fun TasksHeader(pending: Int, pendingOnly: Boolean, onFilter: (Boolean) -> Unit) {
	Row(
		Modifier.fillMaxWidth().padding(bottom = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		SectionTitle("Tareas de hoy")
		CountBadge("$pending", if (pending == 1) "1 pendiente" else "$pending pendientes")
		Spacer(Modifier.weight(1f))
		Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
			FilterPill("Todas", !pendingOnly) { onFilter(false) }
			FilterPill("Pendientes", pendingOnly) { onFilter(true) }
		}
	}
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Box(
		Modifier.clip(CircleShape)
			.selectable(selected, role = Role.Tab, onClick = onClick)
			.background(if (selected) colors.onSurface else Color.Transparent, CircleShape)
			.border(1.dp, if (selected) colors.onSurface else colors.surfaceVariant, CircleShape)
			.heightIn(min = 32.dp)
			.padding(horizontal = 12.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(
			label,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) colors.surface else colors.onSurfaceVariant,
		)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskCard(
	task: Note,
	link: String?,
	linkIsFolder: Boolean,
	selecting: Boolean,
	selected: Boolean,
	onToggle: () -> Unit,
	onOpen: () -> Unit,
	onSelect: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val done = task.document.reminderCompleted
	val title = task.title.ifBlank { "Sin título" }
	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = CardShape,
		color = if (selected) colors.surfaceContainerLow else colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.surfaceVariant),
	) {
		Row(
			Modifier.combinedClickable(
				onClick = { if (selecting) onSelect() else onOpen() },
				onLongClick = onSelect,
				onLongClickLabel = "Seleccionar tarea",
			)
				.semantics { if (selecting) this.selected = selected }
				.heightIn(min = 64.dp)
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
					Modifier.padding(start = 8.dp),
					style = MaterialTheme.typography.labelLarge.merge(Tabular),
					color = tones.muted,
				)
			}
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
	Row(
		modifier.fillMaxWidth(),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		SectionTitle("Notas recientes")
		CountBadge("$count", if (count == 1) "1 nota" else "$count notas")
		Spacer(Modifier.weight(1f))
		TextButton(
			onClick = onSeeAll,
			colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
		) {
			Text("Ver todas", style = MaterialTheme.typography.labelLarge)
			Icon(MindIcons.Arrow, null, Modifier.padding(start = 4.dp).size(16.dp))
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentNoteCard(
	note: Note,
	selecting: Boolean,
	selected: Boolean,
	onOpen: () -> Unit,
	onSelect: () -> Unit,
	modifier: Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val tones = homeTones()
	val title = note.title.ifBlank { "Sin título" }
	val edited = note.timestamp
	val date = when {
		DateUtils.isToday(edited) -> "Hoy, ${DateUtils.getTime(edited)}"
		DateUtils.isYesterday(edited) -> "Ayer"
		else -> DateUtils.shortDate(edited)
	}
	Surface(
		modifier = modifier,
		shape = CardShape,
		color = if (selected) colors.surfaceContainerLow else colors.surfaceContainer,
		border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.surfaceVariant),
	) {
		Column(
			Modifier.combinedClickable(
				onClick = { if (selecting) onSelect() else onOpen() },
				onLongClick = onSelect,
				onLongClickLabel = if (selecting) "Alternar selección" else "Seleccionar nota",
			)
				.semantics { if (selecting) this.selected = selected }
				.padding(14.dp),
			verticalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Row(verticalAlignment = Alignment.Top) {
				Text(
					title,
					Modifier.weight(1f),
					style = MaterialTheme.typography.titleSmall,
					fontStyle = if (note.title.isBlank()) FontStyle.Italic else FontStyle.Normal,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
				Spacer(Modifier.width(6.dp))
				Icon(MindIcons.OpenInNew, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
			}
			// Only the note's own summary: the body stays private on the home screen.
			Text(
				note.document.subtitle.ifBlank { "Sin resumen" },
				style = MaterialTheme.typography.bodySmall,
				color = colors.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Spacer(Modifier.weight(1f, fill = false))
			Text(date, style = MaterialTheme.typography.labelSmall.merge(Tabular), color = tones.muted)
		}
	}
}
