package com.example.cleannotes.presentation.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.study.StudyStatus

@OptIn(ExperimentalLayoutApi::class)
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
			contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomSpace),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			if (dialog == null && !state.ai.open) state.error?.let { error ->
				item { Text(error, color = MaterialTheme.colorScheme.error) }
			}
			when {
				topic != null && notebook != null -> {
					item {
						TextButton(onClick = { viewModel.selectTopic(null) }, enabled = enabled) {
							Icon(MindIcons.ArrowBack, null, Modifier.size(18.dp))
							Spacer(Modifier.width(8.dp))
							Text(notebook.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
						}
						StudyHeading(topic.title)
					}
					item {
						FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							StudyStatusButton(topic.status, enabled) { viewModel.setStatus(topic.id, it) }
							TextButton(onClick = { show(StudyDialog.Topic(topic.id, topic.title)) }, enabled = enabled) {
								Text("Renombrar tema")
							}
						}
					}
					item {
						StudyHeading("Apuntes")
						FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							Button(onClick = { onCreateNote(topic.id) }, enabled = enabled && topic.notes.size < 100) {
								Text("Nuevo apunte")
							}
							OutlinedButton(
								onClick = { show(StudyDialog.Link(topic.id)) },
								enabled = enabled && topic.notes.size < 100,
							) { Text("Vincular nota") }
						}
					}
					items(topic.notes, key = { "${it.noteId}:${it.createdAt}" }) { link ->
						val note = link.resolve(state.notes)
						Row(verticalAlignment = Alignment.CenterVertically) {
							Box(Modifier.weight(1f)) {
								if (note == null)
									Text("Nota no disponible", color = MaterialTheme.colorScheme.onSurfaceVariant)
								else DesignRow(note.title, MindIcons.StickyNote2) { onOpenNote(link.noteId) }
							}
							DesignIconButton(MindIcons.Close,
								"Desvincular ${note?.title ?: "nota no disponible"}", enabled) {
								viewModel.unlinkNote(topic.id, link)
							}
						}
					}
					if (topic.notes.isEmpty()) item { Text("Este tema aún no tiene apuntes.") }
				}
				notebook != null -> {
					item {
						TextButton(onClick = { viewModel.selectNotebook(null) }, enabled = enabled) {
							Icon(MindIcons.ArrowBack, null, Modifier.size(18.dp))
							Spacer(Modifier.width(8.dp))
							Text("Cuadernos")
						}
						Row(verticalAlignment = Alignment.CenterVertically) {
							Box(Modifier.weight(1f)) { StudyHeading(notebook.name) }
							StudyMenu("Acciones del cuaderno", enabled) { close ->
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
						if (notebook.objective.isNotEmpty())
							Text(notebook.objective, color = MaterialTheme.colorScheme.onSurfaceVariant)
					}
					item {
						Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
							Text("${notebook.reviewedCount} de ${notebook.topics.size} temas repasados")
							LinearProgressIndicator(
								progress = {
									notebook.reviewedCount.toFloat() / notebook.topics.size.coerceAtLeast(1)
								},
								modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Progreso del cuaderno" },
							)
							notebook.nextTopic?.let { next ->
								OutlinedButton(onClick = { viewModel.selectTopic(next.id) }, enabled = enabled) {
									Text("Siguiente tema · ${next.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
								}
							}
						}
					}
					item {
						StudyHeading("Temario")
						FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							Button(onClick = { show(StudyDialog.Topic()) }, enabled = enabled && notebook.topics.size < 100) {
								Text("Nuevo tema")
							}
							StudyAIButton("Añadir temas con IA", enabled && notebook.topics.size < 100) {
								viewModel.openAI(notebook.id)
							}
						}
					}
					if (notebook.topics.isEmpty()) item { Text("Añade el primer tema del cuaderno.") }
					items(notebook.topics.size, key = { notebook.topics[it].id }) { index ->
						val item = notebook.topics[index]
						Row(verticalAlignment = Alignment.CenterVertically) {
							Box(Modifier.weight(1f)) {
								DesignRow(item.title, MindIcons.Notes, item.status.label) { viewModel.selectTopic(item.id) }
							}
							StudyMenu("Acciones de ${item.title}", enabled) { close ->
								DropdownMenuItem(text = { Text("Subir tema") }, enabled = index > 0,
									onClick = { close(); viewModel.moveTopic(item.id, -1) })
								DropdownMenuItem(text = { Text("Bajar tema") }, enabled = index < notebook.topics.lastIndex,
									onClick = { close(); viewModel.moveTopic(item.id, 1) })
								DropdownMenuItem(text = { Text("Renombrar tema") },
									onClick = { close(); show(StudyDialog.Topic(item.id, item.title)) })
								DropdownMenuItem(text = { Text("Eliminar tema") },
									onClick = { close(); show(StudyDialog.Delete(item.id, item.title, isTopic = true)) })
							}
						}
					}
				}
				else -> {
					item {
						FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							Button(onClick = { show(StudyDialog.Notebook()) },
								enabled = enabled && state.notebooks.size < 100) { Text("Nuevo cuaderno") }
							StudyAIButton("Crear cuaderno con IA", enabled && state.notebooks.size < 100) {
								viewModel.openAI(null)
							}
						}
					}
					if (state.notebooks.isEmpty()) item { Text("Crea un cuaderno para organizar temas y apuntes.") }
					items(state.notebooks, key = { it.id }) { book ->
						DesignRow(
							book.name, MindIcons.School,
							listOf(book.objective, "${book.reviewedCount} de ${book.topics.size} temas repasados")
								.filter(String::isNotBlank).joinToString("\n"),
						) { viewModel.selectNotebook(book.id) }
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

@Composable
private fun StudyHeading(title: String) {
	Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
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

@Composable
private fun StudyStatusButton(status: StudyStatus, enabled: Boolean, onChange: (StudyStatus) -> Unit) {
	var expanded by remember { mutableStateOf(false) }
	Box {
		OutlinedButton(
			onClick = { expanded = true }, enabled = enabled,
			modifier = Modifier.semantics { contentDescription = "Estado del tema" },
		) {
			Text(status.label)
			Icon(MindIcons.ExpandMore, null, Modifier.size(18.dp))
		}
		DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
			StudyStatus.entries.forEach { choice ->
				DropdownMenuItem(
					text = { Text(choice.label) },
					leadingIcon = if (choice == status) ({ Icon(MindIcons.Check, null) }) else null,
					onClick = { expanded = false; onChange(choice) },
				)
			}
		}
	}
}

@Composable
private fun StudyAIButton(label: String, enabled: Boolean, onClick: () -> Unit) {
	OutlinedButton(onClick, enabled = enabled) {
		Icon(AIIcons.Spark, null, Modifier.size(18.dp))
		Spacer(Modifier.width(8.dp))
		Text(label)
	}
}
