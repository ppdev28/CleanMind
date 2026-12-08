package com.example.cleannotes.presentation.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.matches
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.study.uniqueStudyTopics
import com.example.cleannotes.study.StudyNoteLink

internal sealed interface StudyDialog {
	data class Notebook(val id: String? = null, val name: String = "", val objective: String = "") : StudyDialog
	data class Topic(val id: String? = null, val title: String = "") : StudyDialog
	data class Delete(val id: String, val name: String, val isTopic: Boolean) : StudyDialog
	data class Link(val topicId: String) : StudyDialog
}

@Composable
internal fun StudyEditDialog(
	request: StudyDialog,
	state: StudyUiState,
	viewModel: StudyViewModel,
	onDismiss: () -> Unit,
) {
	val dismiss = { if (!state.busy) onDismiss() }
	key(request) {
		when (request) {
			is StudyDialog.Notebook -> {
				var name by rememberSaveable { mutableStateOf(request.name) }
				var objective by rememberSaveable { mutableStateOf(request.objective) }
				StudyForm(
					title = if (request.id == null) "Nuevo cuaderno" else "Editar cuaderno",
					state, dismiss, enabled = name.isNotBlank(),
					onSave = { viewModel.saveNotebook(request.id, name, objective) },
				) {
					StudyField(name, { name = it }, "Nombre del cuaderno", limit = 120, enabled = !state.busy)
					StudyField(objective, { objective = it }, "Objetivo (opcional)", limit = 2_000, lines = 3,
						enabled = !state.busy)
				}
			}
			is StudyDialog.Topic -> {
				var title by rememberSaveable { mutableStateOf(request.title) }
				StudyForm(
					title = if (request.id == null) "Nuevo tema" else "Renombrar tema",
					state, dismiss, enabled = title.isNotBlank(),
					onSave = { viewModel.saveTopic(request.id, title) },
				) {
					StudyField(title, { title = it }, "Título del tema", limit = 180, enabled = !state.busy)
				}
			}
			is StudyDialog.Delete -> StudyForm(
				title = if (request.isTopic) "Eliminar tema" else "Eliminar cuaderno",
				state, dismiss, enabled = true, action = "Eliminar",
				onSave = {
					if (request.isTopic) viewModel.deleteTopic(request.id) else viewModel.deleteNotebook(request.id)
				},
			) {
				Text("¿Eliminar «${request.name}»? Los apuntes seguirán en la biblioteca.")
			}
			is StudyDialog.Link -> {
				var query by rememberSaveable { mutableStateOf("") }
				val linked = state.topic?.notes.orEmpty().toSet()
				val matches = remember(state.notes, linked, query) {
					val terms = query.trim().split(Regex("\\s+"))
					state.notes.filter { note ->
						note.id != null && !note.isReminder &&
							StudyNoteLink(note.id, note.creationTimestamp()) !in linked &&
							terms.all(note::matches)
					}
				}
				AlertDialog(
					onDismissRequest = dismiss,
					title = { Text("Vincular nota") },
					text = {
						Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
							OutlinedTextField(
								query, { query = it }, label = { Text("Buscar nota") },
								enabled = !state.busy, singleLine = true, modifier = Modifier.fillMaxWidth(),
							)
							if (matches.isEmpty()) Text("No hay notas disponibles para esta búsqueda.")
							else LazyColumn(
								modifier = Modifier.heightIn(max = 260.dp).weight(1f, fill = false),
								verticalArrangement = Arrangement.spacedBy(6.dp),
							) {
								items(matches, key = { requireNotNull(it.id) }) { note ->
									DesignRow(note.title, MindIcons.StickyNote2) {
										viewModel.linkNote(request.topicId, requireNotNull(note.id))
									}
								}
							}
							StudyError(state.error)
						}
					},
					confirmButton = { TextButton(onClick = dismiss, enabled = !state.busy) { Text("Cancelar") } },
				)
			}
		}
	}
}

@Composable
private fun StudyForm(
	title: String,
	state: StudyUiState,
	onDismiss: () -> Unit,
	enabled: Boolean,
	action: String = "Guardar",
	onSave: () -> Unit,
	content: @Composable ColumnScope.() -> Unit,
) {
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				content()
				StudyError(state.error)
			}
		},
		confirmButton = {
			TextButton(onClick = onSave, enabled = enabled && !state.busy) {
				Text(if (state.busy) "Guardando…" else action)
			}
		},
		dismissButton = { TextButton(onClick = onDismiss, enabled = !state.busy) { Text("Cancelar") } },
	)
}

@Composable
internal fun StudyAIDialog(state: StudyUiState, viewModel: StudyViewModel, onSettings: () -> Unit) {
	val ai = state.ai
	val creating = ai.notebookId == null
	val notebook = state.notebooks.firstOrNull { it.id == ai.notebookId }
	val topics = uniqueStudyTopics(ai.topics.lines(), notebook?.topics?.map { it.title }.orEmpty())
	val limit = minOf(30, 100 - (notebook?.topics?.size ?: 0))
	val enabled = !ai.generating && !state.busy
	val canSave = topics.size in 1..limit && topics.none { it.length > 180 } &&
		(if (creating) ai.name.isNotBlank() else notebook != null)
	AlertDialog(
		onDismissRequest = viewModel::closeAI,
		title = { Text(if (creating) "Crear cuaderno con IA" else "Añadir temas con IA") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				StudyField(ai.prompt, { value -> viewModel.updateAI { it.copy(prompt = value) } },
					"¿Qué quieres estudiar?", limit = 4_000, lines = 3, enabled = enabled)
				Text(
					if (creating) "Gemini recibe tu petición."
					else "Gemini recibe tu petición, el nombre, el objetivo y los títulos del temario.",
					style = MaterialTheme.typography.bodySmall,
				)
				if (ai.generating) {
					LinearProgressIndicator(Modifier.fillMaxWidth())
					TextButton(onClick = viewModel::cancelGeneration) { Text("Cancelar generación") }
				} else if (ai.ready || ai.error != null) {
					OutlinedButton(viewModel::generate, enabled = enabled && ai.prompt.isNotBlank()) {
						Text("Volver a generar")
					}
				}
				StudyError(ai.error?.message)
				if (ai.error?.needsSettings == true) {
					TextButton(onClick = onSettings) { Text("Ajustes de IA") }
				}
				if (ai.ready) {
					Text("Temario propuesto", style = MaterialTheme.typography.titleMedium)
					if (creating) {
						StudyField(ai.name, { value -> viewModel.updateAI { it.copy(name = value) } },
							"Nombre del cuaderno", limit = 120, enabled = enabled)
						StudyField(ai.objective, { value -> viewModel.updateAI { it.copy(objective = value) } },
							"Objetivo (opcional)", limit = 2_000, lines = 2, enabled = enabled)
					}
					StudyField(ai.topics, { value -> viewModel.updateAI { it.copy(topics = value) } },
						"Temas (uno por línea)", limit = 6_000, lines = 5, enabled = enabled)
					Text("${topics.size} ${if (topics.size == 1) "tema nuevo" else "temas nuevos"}",
						style = MaterialTheme.typography.bodySmall)
					if (topics.size > limit) StudyError("Puedes añadir hasta $limit temas.")
					if (topics.any { it.length > 180 }) StudyError("Cada título admite hasta 180 caracteres.")
				}
				StudyError(state.error)
			}
		},
		confirmButton = {
			if (ai.ready) {
				TextButton(viewModel::saveAI, enabled = enabled && canSave) {
					Text(if (creating) "Crear cuaderno" else "Añadir temas")
				}
			} else if (ai.error == null) {
				TextButton(viewModel::generate, enabled = enabled && ai.prompt.isNotBlank()) {
					Text("Generar temario")
				}
			}
		},
		dismissButton = { TextButton(viewModel::closeAI, enabled = !state.busy) { Text("Cancelar") } },
	)
}

@Composable
private fun StudyField(
	value: String,
	onChange: (String) -> Unit,
	label: String,
	limit: Int,
	lines: Int = 1,
	enabled: Boolean,
) {
	OutlinedTextField(
		value = value, onValueChange = { onChange(it.take(limit)) },
		label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
		singleLine = lines == 1, minLines = lines, maxLines = lines + if (lines == 1) 0 else 2,
		enabled = enabled,
	)
}

@Composable
private fun StudyError(message: String?) {
	message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
