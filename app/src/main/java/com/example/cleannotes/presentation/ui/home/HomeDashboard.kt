package com.example.cleannotes.presentation.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.ui.components.ListEndSpace
import com.example.cleannotes.presentation.ui.components.SyncIndicator
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.GroupDivider
import com.example.cleannotes.presentation.ui.design.GroupEmpty
import com.example.cleannotes.presentation.ui.design.LinkChip
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons
import com.example.cleannotes.presentation.ui.theme.AccentBlue
import com.example.cleannotes.presentation.ui.theme.CarbonAccent
import com.example.cleannotes.presentation.ui.theme.CarbonHairline
import com.example.cleannotes.presentation.ui.theme.labelTones
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.sync.SyncPhase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val RecentNotes = 8
private val Tabular = TextStyle(fontFeatureSettings = "tnum")
private val DarkQuickBarFill = Color(0xFF101319)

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

/** The app speaks Spanish, so the date does too, whatever language the phone uses. */
private val Spanish: Locale = Locale.forLanguageTag("es-ES")

internal fun todayLabel(now: Long): String =
	SimpleDateFormat("EEEE, d 'de' MMMM", Spanish).format(Date(now))
		.replaceFirstChar { it.titlecase(Spanish) }

/**
 * Clean document-style header for Inicio: bold title with today's date underneath,
 * and direct icon actions for sync, AI assistant (when enabled), and settings.
 */
@Composable
fun HomeTopBar(
	onSettings: () -> Unit,
	sync: SyncIndicator? = null,
	onSync: () -> Unit = {},
	onAssistant: (() -> Unit)? = null,
	enabled: Boolean = true,
	update: String? = null,
	now: Long = remember { System.currentTimeMillis() },
) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	val linked = sync?.takeIf { it.visible }
	val syncing = linked?.phase == SyncPhase.SYNCING
	val syncProblem = linked?.needsAttention == true
	val syncLabel = stringResource(if (linked != null) R.string.home_sync_action else R.string.home_sync_settings)
	val assistantLabel = stringResource(R.string.home_assistant_action)
	val settingsLabel = stringResource(R.string.settings)

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.background(colors.surface)
			.padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(
			modifier = Modifier.weight(1f),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Text(
				text = stringResource(R.string.notebook),
				modifier = Modifier.semantics { heading() },
				style = MaterialTheme.typography.headlineLarge,
				fontWeight = FontWeight.Bold,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				text = todayLabel(now),
				style = MaterialTheme.typography.bodyMedium,
				color = tones.muted,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
		Row(verticalAlignment = Alignment.CenterVertically) {
			IconButton(
				onClick = { if (linked != null) onSync() else onSettings() },
				enabled = enabled && !syncing,
				modifier = Modifier.size(48.dp).semantics {
					contentDescription = syncLabel
					linked?.message?.let { stateDescription = it }
				},
			) {
				Box(contentAlignment = Alignment.Center) {
					when {
						syncing -> CircularProgressIndicator(
							Modifier.size(20.dp),
							color = colors.onSurfaceVariant,
							strokeWidth = 2.dp,
						)
						linked?.phase == SyncPhase.OFFLINE -> Icon(
							MindIcons.CloudOff,
							null,
							Modifier.size(23.dp),
							tint = colors.onSurfaceVariant,
						)
						linked?.phase == SyncPhase.ATTENTION -> Icon(
							MindIcons.ErrorOutline,
							null,
							Modifier.size(23.dp),
							tint = colors.error,
						)
						else -> Icon(
							RoundedIcons.CloudDone,
							null,
							Modifier.size(24.dp),
							tint = if (linked != null) colors.onSurfaceVariant else tones.muted.copy(alpha = 0.72f),
						)
					}
					if (syncProblem) {
						Box(
							Modifier
								.align(Alignment.TopEnd)
								.size(8.dp)
								.background(colors.surface, CircleShape)
								.padding(1.5.dp)
								.background(colors.error, CircleShape)
						)
					}
				}
			}
			onAssistant?.let { openAssistant ->
				IconButton(
					onClick = openAssistant,
					enabled = enabled,
					modifier = Modifier.size(48.dp).semantics { contentDescription = assistantLabel },
				) {
					Icon(
						RoundedIcons.SparklesOutline,
						null,
						Modifier.size(23.dp),
						tint = colors.onSurfaceVariant,
					)
				}
			}
			IconButton(
				onClick = onSettings,
				enabled = enabled,
				modifier = Modifier.size(48.dp).semantics {
					contentDescription = settingsLabel
					update?.let { stateDescription = "Versión $it disponible" }
				},
			) {
				Box(contentAlignment = Alignment.Center) {
					Icon(
						MindIcons.Settings,
						null,
						Modifier.size(23.dp),
						tint = colors.onSurfaceVariant,
					)
					if (update != null) {
						Box(
							Modifier
								.align(Alignment.TopEnd)
								.size(9.dp)
								.background(colors.surface, CircleShape)
								.padding(1.5.dp)
								.background(colors.tertiary, CircleShape)
						)
					}
				}
			}
		}
	}
}

/**
 * Floating bottom pill on Inicio combining search, Mind Unload quick capture, and voice dictation.
 */
@Composable
fun HomeQuickBar(
	onSearch: () -> Unit,
	onUnload: () -> Unit,
	onVoice: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	val dark = colors.background.luminance() < 0.5f
	val fillColor = if (dark) DarkQuickBarFill else colors.surfaceContainerLowest
	val borderStroke = if (dark) {
		BorderStroke(
			1.dp,
			Brush.horizontalGradient(
				listOf(
					CarbonAccent.copy(alpha = 0.48f),
					CarbonHairline.copy(alpha = 0.95f),
					CarbonAccent.copy(alpha = 0.34f),
				)
			),
		)
	} else {
		BorderStroke(1.dp, colors.outlineVariant)
	}
	val glowModifier = if (dark) {
		Modifier.drawBehind {
			val radius = size.height / 2f
			drawRoundRect(
				color = CarbonAccent.copy(alpha = 0.08f),
				topLeft = Offset(-4.dp.toPx(), -3.dp.toPx()),
				size = Size(size.width + 8.dp.toPx(), size.height + 6.dp.toPx()),
				cornerRadius = CornerRadius(radius + 4.dp.toPx(), radius + 4.dp.toPx()),
			)
			drawRoundRect(
				color = CarbonAccent.copy(alpha = 0.13f),
				topLeft = Offset(-1.5.dp.toPx(), -1.5.dp.toPx()),
				size = Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()),
				cornerRadius = CornerRadius(radius + 1.5.dp.toPx(), radius + 1.5.dp.toPx()),
			)
		}
	} else Modifier

	val placeholder = stringResource(R.string.home_search_or_unload)
	val searchLabel = stringResource(R.string.search)
	val voiceLabel = stringResource(R.string.unload_voice_capture)

	Surface(
		modifier = modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp)
			.then(glowModifier),
		shape = CircleShape,
		color = fillColor,
		contentColor = colors.onSurface,
		border = borderStroke,
		shadowElevation = if (dark) 8.dp else 4.dp,
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(min = 54.dp)
				.padding(horizontal = 2.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			IconButton(
				onClick = onSearch,
				enabled = enabled,
				modifier = Modifier.size(48.dp).semantics { contentDescription = searchLabel },
			) {
				Icon(
					MindIcons.Search,
					null,
					Modifier.size(21.dp),
					tint = tones.muted,
				)
			}
			Row(
				modifier = Modifier
					.weight(1f)
					.heightIn(min = 48.dp)
					.clip(CircleShape)
					.clickable(enabled = enabled, role = Role.Button, onClick = onUnload)
					.padding(end = 2.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Icon(
					RoundedIcons.Brain,
					null,
					Modifier.size(21.dp),
					tint = if (dark) colors.tertiary else AccentBlue,
				)
				Text(
					text = placeholder,
					style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
					color = tones.muted,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
			IconButton(
				onClick = onVoice,
				enabled = enabled,
				modifier = Modifier.size(48.dp).semantics { contentDescription = voiceLabel },
			) {
				Icon(
					MindIcons.Mic,
					null,
					Modifier.size(21.dp),
					tint = colors.onSurfaceVariant,
				)
			}
		}
	}
}

/**
 * Today at a glance: today's tasks with quick add, and the latest notes in a clean grouped card.
 */
@Composable
fun HomeDashboard(
	notes: List<Note>,
	tasks: List<Note>,
	folderNames: Map<Int, String>,
	onOpen: (Note) -> Unit,
	onSelect: (Note) -> Unit,
	onToggleTask: (Note) -> Unit,
	onSeeAll: () -> Unit,
	onCreateTask: () -> Unit = {},
	onCreateNote: () -> Unit = {},
	selectedIds: Set<Int> = emptySet(),
	bottomSpace: Dp = ListEndSpace,
	now: Long = remember { System.currentTimeMillis() },
	notice: (@Composable () -> Unit)? = null,
) {
	val day = remember(notes, tasks, now) { homeDay(notes, tasks, now) }
	var pendingOnly by rememberSaveable { mutableStateOf(false) }
	// With nothing done yet there is nothing to hide, so the filter only applies once it can.
	val hiding = pendingOnly && day.done > 0
	val shownTasks = if (hiding) day.tasks.filterNot { it.document.reminderCompleted } else day.tasks
	val selecting = selectedIds.isNotEmpty()
	LazyColumn(
		contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomSpace),
	) {
		notice?.let { item(key = "notice") { it() } }
		item(key = "tasks-header") {
			TasksHeader(day, hiding, onFilter = { pendingOnly = it })
		}
		item(key = "tasks") {
			DesignGroup(Modifier.padding(top = 12.dp)) {
				if (day.tasks.isEmpty()) {
					EmptyTasksRow(onCreateTask = onCreateTask, enabled = !selecting)
				} else {
					if (shownTasks.isEmpty()) {
						GroupEmpty("Todo hecho por hoy.")
					}
					shownTasks.forEachIndexed { index, task ->
						if (index > 0) GroupDivider()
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
					GroupDivider()
					AddTaskFooterRow(onCreateTask = onCreateTask, enabled = !selecting)
				}
			}
		}
		item(key = "notes-header") {
			NotesHeader(notes.size, onSeeAll, Modifier.padding(top = 24.dp))
		}
		item(key = "notes") {
			DesignGroup(Modifier.padding(top = 6.dp)) {
				if (notes.isEmpty()) {
					EmptyNotesRow(onCreateNote = onCreateNote, enabled = !selecting)
				}
				day.recent.forEachIndexed { index, note ->
					if (index > 0) GroupDivider()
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

@Composable
private fun TaskRatioPill(done: Int, total: Int) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	val description = if (total == 1) "$done de 1 tarea hecha" else "$done de $total tareas hechas"
	Surface(shape = CircleShape, color = colors.surfaceContainer) {
		Text(
			text = "$done/$total",
			modifier = Modifier
				.clearAndSetSemantics { contentDescription = description }
				.padding(horizontal = 10.dp, vertical = 3.dp),
			style = MaterialTheme.typography.labelMedium.merge(Tabular),
			fontWeight = FontWeight.Medium,
			color = tones.muted,
			softWrap = false,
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
		color = MaterialTheme.colorScheme.onSurface,
	)
}

/** The section title with its compact done/total pill, optional filter, and progress line. */
@Composable
private fun TasksHeader(day: HomeDay, hiding: Boolean, onFilter: (Boolean) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val total = day.tasks.size
	Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
		HeaderRow {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				SectionTitle("Tareas de hoy")
				if (day.done > 0) FilterPill("Ocultar hechas", hiding) { onFilter(!hiding) }
			}
			TaskRatioPill(day.done, total)
		}
		if (total > 0) LinearProgressIndicator(
			progress = { day.done.toFloat() / total },
			modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {},
			color = colors.tertiary,
			trackColor = colors.surfaceVariant,
			strokeCap = StrokeCap.Round,
			gapSize = 0.dp,
			drawStopIndicator = {},
		)
	}
}

@Composable
private fun EmptyTasksRow(onCreateTask: () -> Unit, enabled: Boolean) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.heightIn(min = 60.dp)
			.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Icon(MindIcons.Event, null, Modifier.size(20.dp), tint = tones.muted)
		Text(
			text = "No tienes tareas para hoy.",
			modifier = Modifier.weight(1f),
			style = MaterialTheme.typography.bodyMedium,
			color = tones.muted,
		)
		TextButton(
			onClick = onCreateTask,
			enabled = enabled,
			contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
			colors = ButtonDefaults.textButtonColors(contentColor = colors.tertiary),
		) {
			Icon(MindIcons.Add, null, Modifier.size(18.dp))
			Spacer(Modifier.width(4.dp))
			Text(
				stringResource(R.string.home_add_task),
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.SemiBold,
				softWrap = false,
			)
		}
	}
}

@Composable
private fun AddTaskFooterRow(onCreateTask: () -> Unit, enabled: Boolean) {
	val colors = MaterialTheme.colorScheme
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clickable(enabled = enabled, role = Role.Button, onClick = onCreateTask)
			.heightIn(min = 48.dp)
			.padding(horizontal = 16.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Icon(MindIcons.Add, null, Modifier.size(18.dp), tint = colors.tertiary)
		Text(
			text = stringResource(R.string.home_add_task),
			style = MaterialTheme.typography.labelLarge,
			fontWeight = FontWeight.SemiBold,
			color = colors.tertiary,
		)
	}
}

@Composable
private fun EmptyNotesRow(onCreateNote: () -> Unit, enabled: Boolean) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.heightIn(min = 60.dp)
			.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Icon(RoundedIcons.Note, null, Modifier.size(20.dp), tint = tones.muted)
		Text(
			text = "Todavía no hay notas.",
			modifier = Modifier.weight(1f),
			style = MaterialTheme.typography.bodyMedium,
			color = tones.muted,
		)
		TextButton(
			onClick = onCreateNote,
			enabled = enabled,
			contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
			colors = ButtonDefaults.textButtonColors(contentColor = colors.tertiary),
		) {
			Icon(MindIcons.Add, null, Modifier.size(18.dp))
			Spacer(Modifier.width(4.dp))
			Text(
				stringResource(R.string.create),
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.SemiBold,
				softWrap = false,
			)
		}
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
	val tones = labelTones()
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
			link?.let { LinkChip(it, if (linkIsFolder) RoundedIcons.Folder else MindIcons.Label) }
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
private fun NotesHeader(count: Int, onSeeAll: () -> Unit, modifier: Modifier) {
	HeaderRow(modifier) {
		SectionTitle("Notas recientes")
		if (count > 0) TextButton(
			onClick = onSeeAll,
			contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
			colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
		) {
			Text("Ver todas", style = MaterialTheme.typography.labelLarge, softWrap = false)
			Icon(MindIcons.Arrow, null, Modifier.padding(start = 2.dp).size(16.dp))
		}
	}
}

/** Single-line note row inside the grouped card: document icon, optional pin dot, title, and date. */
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
	val tones = labelTones()
	val title = note.title.ifBlank { "Sin título" }
	val date = DateUtils.recent(note.timestamp)
	Row(
		Modifier.fillMaxWidth()
			.background(if (selected) colors.surfaceContainerHigh else Color.Transparent)
			.combinedClickable(
				onClick = { if (selecting) onSelect() else onOpen() },
				onLongClick = onSelect,
				onLongClickLabel = if (selecting) "Alternar selección" else "Seleccionar nota",
			)
			.semantics { if (selecting) this.selected = selected }
			.heightIn(min = 54.dp)
			.padding(horizontal = 16.dp, vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Icon(
			RoundedIcons.Note,
			null,
			Modifier.size(20.dp),
			tint = tones.muted,
		)
		Row(
			Modifier.weight(1f),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			if (note.document.pinned) {
				Box(
					Modifier
						.size(7.dp)
						.clip(CircleShape)
						.background(colors.tertiary)
				)
			}
			Text(
				title,
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = FontWeight.Normal,
				fontStyle = if (note.title.isBlank()) FontStyle.Italic else FontStyle.Normal,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
		if (selected) Icon(MindIcons.CheckCircle, null, Modifier.size(20.dp), tint = colors.tertiary)
		else Text(
			date,
			style = MaterialTheme.typography.labelMedium.merge(Tabular),
			color = tones.muted,
			softWrap = false,
		)
	}
}
