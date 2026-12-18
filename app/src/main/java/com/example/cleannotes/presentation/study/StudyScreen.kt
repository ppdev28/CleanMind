package com.example.cleannotes.presentation.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.ActionRow
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.GroupDivider
import com.example.cleannotes.presentation.ui.design.GroupEmpty
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.PillAction
import com.example.cleannotes.study.StudyNotebook
import com.example.cleannotes.study.StudyStatus
import com.example.cleannotes.study.StudyTopic

/** Most lists in a notebook stop here, as the web does. */
private const val StudyLimit = 100

/** From this font scale the status segments switch to a list. */
private const val LargeText = 1.3f

/**
 * Notebooks, then a notebook's syllabus, then one topic with its notes. Each level has a header
 * with the way back and its own menu, the main action first, and rows that read as one sentence.
 */
@Composable
fun StudyScreen(
	viewModel: StudyViewModel,
	bottomSpace: Dp,
	active: Boolean,
	onOpenNote: (Int) -> Unit,
	onCreateNote: (String) -> Unit,
	onAISettings: () -> Unit,
) {
	val state by viewModel.state.collectAsStateWithLifecycle()
	val notebook = state.notebook
	val topic = state.topic
	var dialog by remember { mutableStateOf<StudyDialog?>(null) }
	LaunchedEffect(state.revision) { dialog = null }
	DisposableEffect(viewModel) { onDispose { viewModel.cancelGeneration() } }
	BackHandler(enabled = active && !state.ai.open && dialog == null && state.notebookId != null) {
		if (!state.busy) {
			if (state.topicId != null) viewModel.selectTopic(null) else viewModel.selectNotebook(null)
		}
	}
	fun show(value: StudyDialog) {
		viewModel.clearError()
		dialog = value
	}

	if (state.loading) {
		Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
		return
	}
	if (state.loadFailed) {
		Column(Modifier.padding(20.dp)) {
			Text(state.error.orEmpty())
			TextButton(onClick = viewModel::retry) { Text("Reintentar") }
		}
		return
	}

	val enabled = active && !state.busy
	key(state.notebookId, state.topicId) {
		LazyColumn(
			modifier = Modifier.fillMaxSize(),
			contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomSpace),
		) {
			if (dialog == null && !state.ai.open) state.error?.let { error ->
				item(key = "error") {
					Text(error, Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.error)
				}
			}
			when {
				topic != null && notebook != null -> {
					item(key = "header") {
						StudyHeader(topic.title, notebook.name, "Volver a ${notebook.name}", "Acciones del tema", enabled,
							onBack = { viewModel.selectTopic(null) }) { close ->
							DropdownMenuItem(text = { Text("Renombrar tema") },
								onClick = { close(); show(StudyDialog.Topic(topic.id, topic.title)) })
							DropdownMenuItem(text = { Text("Eliminar tema") },
								onClick = { close(); show(StudyDialog.Delete(topic.id, topic.title, isTopic = true)) })
						}
					}
					item(key = "status") {
						StatusChoice(topic.status, enabled, Modifier.padding(top = 16.dp)) {
							viewModel.setStatus(topic.id, it)
						}
					}
					item(key = "notes-header") {
						SectionTitle("Apuntes", topic.notes.size, Modifier.padding(top = 28.dp))
					}
					item(key = "notes-actions") {
						val room = enabled && topic.notes.size < StudyLimit
						ActionRow(Modifier.padding(top = 12.dp)) {
							PillAction("Nuevo apunte", MindIcons.Add, { onCreateNote(topic.id) }, enabled = room, primary = true)
							PillAction("Vincular nota", MindIcons.Link, { show(StudyDialog.Link(topic.id)) }, enabled = room)
						}
					}
					item(key = "notes") {
						DesignGroup(Modifier.padding(top = 12.dp)) {
							if (topic.notes.isEmpty()) GroupEmpty("Este tema aún no tiene apuntes.")
							topic.notes.forEachIndexed { index, link ->
								if (index > 0) GroupDivider()
								val note = link.resolve(state.notes)
								NoteLinkRow(note?.title, enabled,
									onOpen = { onOpenNote(link.noteId) },
									onUnlink = { viewModel.unlinkNote(topic.id, link) })
							}
						}
					}
					// Once this topic is done, the next one is a tap away.
					val next = notebook.nextTopic
					if (topic.status == StudyStatus.REVIEWED && next != null) item(key = "next") {
						NextTopicCard(next, enabled, Modifier.padding(top = 28.dp)) { viewModel.selectTopic(next.id) }
					}
				}
				notebook != null -> {
					item(key = "header") {
						StudyHeader(notebook.name, notebook.objective.ifBlank { null }, "Volver a Cuadernos", "Acciones del cuaderno", enabled,
							onBack = { viewModel.selectNotebook(null) }) { close ->
							DropdownMenuItem(text = { Text("Editar cuaderno") }, onClick = {
								close()
								show(StudyDialog.Notebook(notebook.id, notebook.name, notebook.objective))
							})
							DropdownMenuItem(text = { Text("Eliminar cuaderno") }, onClick = {
								close()
								show(StudyDialog.Delete(notebook.id, notebook.name, isTopic = false))
							})
						}
					}
					if (notebook.topics.isNotEmpty()) item(key = "progress") {
						NotebookProgress(notebook, Modifier.padding(top = 16.dp))
					}
					notebook.nextTopic?.let { next ->
						item(key = "next") {
							NextTopicCard(next, enabled, Modifier.padding(top = 16.dp)) { viewModel.selectTopic(next.id) }
						}
					}
					item(key = "topics-header") {
						SectionTitle("Temario", notebook.topics.size, Modifier.padding(top = 28.dp))
					}
					item(key = "topics-actions") {
						val room = enabled && notebook.topics.size < StudyLimit
						ActionRow(Modifier.padding(top = 12.dp)) {
							PillAction("Nuevo tema", MindIcons.Add, { show(StudyDialog.Topic()) }, enabled = room, primary = true)
							PillAction("Con IA", AIIcons.Spark, { viewModel.openAI(notebook.id) }, enabled = room,
								description = "Añadir temas con IA")
						}
					}
					item(key = "topics") {
						DesignGroup(Modifier.padding(top = 12.dp)) {
							if (notebook.topics.isEmpty()) GroupEmpty("Añade el primer tema del cuaderno.")
							notebook.topics.forEachIndexed { index, item ->
								if (index > 0) GroupDivider()
								TopicRow(
									item, enabled,
									canMoveUp = index > 0,
									canMoveDown = index < notebook.topics.lastIndex,
									onOpen = { viewModel.selectTopic(item.id) },
									onMove = { step -> viewModel.moveTopic(item.id, step) },
									onRename = { show(StudyDialog.Topic(item.id, item.title)) },
									onDelete = { show(StudyDialog.Delete(item.id, item.title, isTopic = true)) },
								)
							}
						}
					}
				}
				else -> {
					item(key = "actions") {
						val room = enabled && state.notebooks.size < StudyLimit
						ActionRow(Modifier.padding(top = 12.dp)) {
							PillAction("Nuevo cuaderno", MindIcons.Add, { show(StudyDialog.Notebook()) },
								enabled = room, primary = true)
							PillAction("Con IA", AIIcons.Spark, { viewModel.openAI(null) }, enabled = room,
								description = "Crear cuaderno con IA")
						}
					}
					item(key = "notebooks-header") {
						SectionTitle("Cuadernos", state.notebooks.size, Modifier.padding(top = 28.dp))
					}
					item(key = "notebooks") {
						DesignGroup(Modifier.padding(top = 12.dp)) {
							if (state.notebooks.isEmpty()) GroupEmpty("Crea un cuaderno para organizar temas y apuntes.")
							state.notebooks.forEachIndexed { index, book ->
								if (index > 0) GroupDivider()
								NotebookRow(book, enabled) { viewModel.selectNotebook(book.id) }
							}
						}
					}
				}
			}
		}
	}
	if (active) {
		dialog?.let { request ->
			StudyEditDialog(request, state, viewModel) {
				dialog = null
				viewModel.clearError()
			}
		}
		if (state.ai.open) StudyAIDialog(state, viewModel, onAISettings)
	}
}

/** Like a top app bar inside the tab: the way back, the title and the level's own menu. */
@Composable
private fun StudyHeader(
	title: String,
	subtitle: String?,
	backLabel: String,
	menuLabel: String,
	enabled: Boolean,
	onBack: () -> Unit,
	menu: @Composable (close: () -> Unit) -> Unit,
) {
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
		// The arrow's 48 dp target reaches into the margin so its glyph lines up with the text.
		Box(Modifier.offset(x = (-12).dp)) {
			DesignIconButton(MindIcons.ArrowBack, backLabel, enabled, onBack)
		}
		Column(
			Modifier.weight(1f).padding(top = 6.dp).offset(x = (-8).dp),
			verticalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Text(
				title,
				Modifier.semantics { heading() },
				style = MaterialTheme.typography.headlineSmall,
				fontWeight = FontWeight.SemiBold,
			)
			subtitle?.let {
				Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
		}
		Box(Modifier.offset(x = 12.dp)) {
			StudyMenu(menuLabel, enabled, menu)
		}
	}
}

@Composable
private fun SectionTitle(text: String, count: Int, modifier: Modifier = Modifier) {
	Row(
		modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
		if (count > 0) Text(
			"$count",
			style = MaterialTheme.typography.labelLarge,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
	}
}

/** How far the notebook has got, as words and as a bar that TalkBack reads once. */
@Composable
private fun NotebookProgress(notebook: StudyNotebook, modifier: Modifier = Modifier) {
	val total = notebook.topics.size
	val label = "${notebook.reviewedCount} de $total temas repasados"
	Column(
		modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Progreso del cuaderno: $label" },
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
		ProgressLine(notebook.reviewedCount.toFloat() / total)
	}
}

@Composable
private fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
	val colors = MaterialTheme.colorScheme
	LinearProgressIndicator(
		progress = { progress },
		modifier = modifier.fillMaxWidth().height(4.dp),
		color = colors.onSurface,
		trackColor = colors.surfaceVariant,
		strokeCap = StrokeCap.Round,
		gapSize = 0.dp,
		drawStopIndicator = {},
	)
}

/** The topic to pick up next, one tap from the notebook or from the topic just finished. */
@Composable
private fun NextTopicCard(topic: StudyTopic, enabled: Boolean, modifier: Modifier = Modifier, onOpen: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onOpen,
		enabled = enabled,
		modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {
			contentDescription = "Siguiente tema: ${topic.title}, ${topic.status.label.lowercase()}"
		},
		shape = RoundedCornerShape(16.dp),
		color = colors.onSurface,
		contentColor = colors.surface,
	) {
		Row(
			Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp).clearAndSetSemantics {},
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text("Siguiente tema", style = MaterialTheme.typography.labelMedium)
				Text(
					topic.title,
					style = MaterialTheme.typography.titleMedium,
					fontWeight = FontWeight.SemiBold,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
			}
			Icon(MindIcons.Arrow, null, Modifier.size(20.dp))
		}
	}
}

@Composable
private fun NotebookRow(book: StudyNotebook, enabled: Boolean, onOpen: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	val total = book.topics.size
	Column(
		Modifier.fillMaxWidth()
			.clickable(enabled = enabled, onClickLabel = "Abrir cuaderno", onClick = onOpen)
			.heightIn(min = 64.dp)
			.padding(horizontal = 16.dp, vertical = 14.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Text(book.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
		if (book.objective.isNotBlank()) Text(
			book.objective,
			style = MaterialTheme.typography.bodySmall,
			color = colors.onSurfaceVariant,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
		)
		Text(
			if (total == 0) "Sin temas" else "${book.reviewedCount} de $total temas repasados",
			Modifier.padding(top = 2.dp),
			style = MaterialTheme.typography.labelMedium,
			color = colors.onSurfaceVariant,
		)
		if (total > 0) ProgressLine(book.reviewedCount.toFloat() / total, Modifier.clearAndSetSemantics {})
	}
}

/**
 * One topic: its status as a mark and in words, how many notes it holds, and its menu. TalkBack
 * offers the same moves, renaming and deleting as custom actions on the row.
 */
@Composable
private fun TopicRow(
	topic: StudyTopic,
	enabled: Boolean,
	canMoveUp: Boolean,
	canMoveDown: Boolean,
	onOpen: () -> Unit,
	onMove: (Int) -> Unit,
	onRename: () -> Unit,
	onDelete: () -> Unit,
) {
	val notes = topic.notes.size
	val detail = listOf(
		topic.status.label,
		when (notes) { 0 -> "sin apuntes"; 1 -> "1 apunte"; else -> "$notes apuntes" },
	).joinToString(" · ")
	Row(
		Modifier.fillMaxWidth()
			.clickable(enabled = enabled, onClickLabel = "Abrir tema", onClick = onOpen)
			.semantics {
				if (enabled) customActions = buildList {
					if (canMoveUp) add(CustomAccessibilityAction("Subir tema") { onMove(-1); true })
					if (canMoveDown) add(CustomAccessibilityAction("Bajar tema") { onMove(1); true })
					add(CustomAccessibilityAction("Renombrar tema") { onRename(); true })
					add(CustomAccessibilityAction("Eliminar tema") { onDelete(); true })
				}
			}
			.heightIn(min = 64.dp)
			.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(14.dp),
	) {
		StatusMark(topic.status)
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(topic.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
			Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
		}
		StudyMenu("Acciones de ${topic.title}", enabled) { close ->
			DropdownMenuItem(text = { Text("Subir tema") }, enabled = canMoveUp, onClick = { close(); onMove(-1) })
			DropdownMenuItem(text = { Text("Bajar tema") }, enabled = canMoveDown, onClick = { close(); onMove(1) })
			DropdownMenuItem(text = { Text("Renombrar tema") }, onClick = { close(); onRename() })
			DropdownMenuItem(text = { Text("Eliminar tema") }, onClick = { close(); onDelete() })
		}
	}
}

/** An empty ring, a half-filled one, or a filled one with a check. The words say the same. */
@Composable
private fun StatusMark(status: StudyStatus) {
	val ink = MaterialTheme.colorScheme.onSurface
	val paper = MaterialTheme.colorScheme.surface
	Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
		Canvas(Modifier.size(20.dp)) {
			val stroke = 1.75.dp.toPx()
			val inset = stroke / 2
			when (status) {
				StudyStatus.PENDING -> drawCircle(ink.copy(alpha = 0.55f), radius = size.minDimension / 2 - inset, style = Stroke(stroke))
				StudyStatus.STUDYING -> {
					drawCircle(ink, radius = size.minDimension / 2 - inset, style = Stroke(stroke))
					drawArc(ink, 90f, 180f, useCenter = true,
						topLeft = Offset(inset, inset), size = Size(size.width - stroke, size.height - stroke))
				}
				StudyStatus.REVIEWED -> drawCircle(ink)
			}
		}
		if (status == StudyStatus.REVIEWED) Icon(MindIcons.Check, null, Modifier.size(14.dp), tint = paper)
	}
}

/**
 * The three states side by side: one tap to change, and the current one always visible. With
 * large text three segments cannot hold the words, so they become a list of radio buttons.
 */
@Composable
private fun StatusChoice(status: StudyStatus, enabled: Boolean, modifier: Modifier, onChange: (StudyStatus) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val choose = { choice: StudyStatus -> if (choice != status) onChange(choice) }
	Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("Estado", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge,
			color = colors.onSurfaceVariant)
		if (LocalDensity.current.fontScale >= LargeText) DesignGroup(Modifier.selectableGroup()) {
			StudyStatus.entries.forEachIndexed { index, choice ->
				if (index > 0) GroupDivider()
				Row(
					Modifier.fillMaxWidth()
						.selectable(choice == status, enabled = enabled, role = Role.RadioButton) { choose(choice) }
						.heightIn(min = 56.dp)
						.padding(horizontal = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					RadioButton(choice == status, onClick = null, enabled = enabled,
						colors = RadioButtonDefaults.colors(selectedColor = colors.onSurface))
					Text(choice.label, style = MaterialTheme.typography.bodyLarge)
				}
			}
		}
		else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
			StudyStatus.entries.forEachIndexed { index, choice ->
				SegmentedButton(
					selected = choice == status,
					onClick = { choose(choice) },
					shape = SegmentedButtonDefaults.itemShape(index, StudyStatus.entries.size),
					enabled = enabled,
					modifier = Modifier.heightIn(min = 48.dp),
					colors = SegmentedButtonDefaults.colors(
						activeContainerColor = colors.onSurface,
						activeContentColor = colors.surface,
						activeBorderColor = colors.onSurface,
						inactiveContainerColor = colors.surfaceContainerLowest,
						inactiveContentColor = colors.onSurface,
						inactiveBorderColor = colors.surfaceVariant,
					),
					icon = {},
					// Narrow phones still fit the three words.
					contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
				) {
					Text(choice.label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
				}
			}
		}
	}
}

@Composable
private fun NoteLinkRow(title: String?, enabled: Boolean, onOpen: () -> Unit, onUnlink: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Row(
		Modifier.fillMaxWidth()
			.clickable(enabled = enabled && title != null, onClickLabel = "Abrir apunte", onClick = onOpen)
			.heightIn(min = 56.dp)
			.padding(start = 16.dp, end = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(14.dp),
	) {
		Icon(MindIcons.StickyNote2, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
		Text(
			title?.ifBlank { "Sin título" } ?: "Nota no disponible",
			Modifier.weight(1f),
			style = MaterialTheme.typography.bodyLarge,
			color = if (title == null) colors.onSurfaceVariant else colors.onSurface,
			fontStyle = if (title.isNullOrBlank()) FontStyle.Italic else FontStyle.Normal,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
		)
		DesignIconButton(MindIcons.Close, "Desvincular ${title ?: "nota no disponible"}", enabled, onUnlink)
	}
}

@Composable
private fun StudyMenu(label: String, enabled: Boolean, items: @Composable (() -> Unit) -> Unit) {
	var expanded by remember { mutableStateOf(false) }
	Box {
		DesignIconButton(MindIcons.MoreVert, label, enabled) { expanded = true }
		DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
			items { expanded = false }
		}
	}
}
