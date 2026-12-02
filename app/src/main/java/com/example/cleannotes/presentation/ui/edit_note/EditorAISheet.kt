package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cleannotes.ai.services.EditorDraft
import com.example.cleannotes.ai.services.EditorLine
import com.example.cleannotes.ai.services.EditorOutput
import com.example.cleannotes.ai.services.EditorRequest
import com.example.cleannotes.ai.services.EditorTask
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.AppBottomSheet

/** Choose what to send and what to do, then review the proposal before anything changes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorAISheet(
	assistant: EditorAssistant,
	targets: Map<AIScope, AITarget>,
	noteId: Int?,
	onApply: (AITarget, List<EditorLine>, AIApply) -> Unit,
	onTitle: (String) -> Unit,
	onTags: (List<String>) -> Unit,
	onSettings: () -> Unit,
	onDismiss: () -> Unit,
) {
	val state by assistant.state.collectAsStateWithLifecycle()
	var scope by remember { mutableStateOf(targets.keys.minOrNull() ?: AIScope.NOTE) }
	var requested by remember { mutableStateOf<Pair<EditorTask, AITarget>?>(null) }
	fun close() {
		assistant.reset()
		onDismiss()
	}
	// Leaving the screen cancels the request: nothing keeps using the note's text.
	DisposableEffect(assistant) { onDispose { assistant.reset() } }
	AppBottomSheet(onDismissRequest = ::close) {
		Column(
			Modifier.fillMaxWidth()
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 24.dp)
				.padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Row(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(AIIcons.Spark, null)
				Text(
					requested?.first?.label ?: "Acciones de IA",
					style = MaterialTheme.typography.titleLarge,
				)
			}
			val request = requested
			val error = state.error
			val draft = state.draft
			when {
				state.running -> {
					Row(
						Modifier.semantics { liveRegion = LiveRegionMode.Polite },
						horizontalArrangement = Arrangement.spacedBy(12.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
						Text(state.activity ?: "Pensando…")
					}
					TextButton(
						onClick = {
							assistant.reset()
							requested = null
						}
					) {
						Text("Cancelar")
					}
				}
				error != null -> {
					Text(
						error.message,
						Modifier.semantics { liveRegion = LiveRegionMode.Polite },
						color = MaterialTheme.colorScheme.error,
					)
					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						Button(onClick = assistant::retry) { Text("Reintentar") }
						if (error.needsSettings)
							TextButton(
								onClick = {
									close()
									onSettings()
								}
							) {
								Text("Abrir ajustes")
							}
						TextButton(
							onClick = {
								assistant.reset()
								requested = null
							}
						) {
							Text("Volver")
						}
					}
				}
				request != null && draft != null ->
					Preview(
						draft,
						request.first,
						request.second.scope,
						onApply = { mode ->
							onApply(request.second, (draft as EditorDraft.Lines).lines, mode)
							close()
						},
						onTitle = {
							onTitle(it)
							close()
						},
						onTags = {
							onTags(it)
							close()
						},
						onDiscard = ::close,
					)
				state.message != null -> {
					Text(state.message.orEmpty())
					Button(onClick = ::close) { Text("Entendido") }
				}
				targets.isEmpty() ->
					Text(
						"Escribe algo en la nota para usar estas acciones.",
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				else -> {
					FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						targets.keys.sorted().forEach { option ->
							FilterChip(
								selected = scope == option,
								onClick = { scope = option },
								label = { Text(option.label) },
							)
						}
					}
					Text(
						"Gemini recibe solo el texto elegido. Nada cambia sin tu confirmación.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Column {
						EditorTask.entries
							// A title and tags describe the whole note.
							.filter { it.output == EditorOutput.LINES || scope == AIScope.NOTE }
							.forEach { task ->
								TextButton(
									onClick = {
										val target = targets.getValue(scope)
										requested = task to target
										assistant.run(EditorRequest(task, target.lines), noteId)
									},
									modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
									shape = RoundedCornerShape(12.dp),
								) {
									Text(
										task.label,
										Modifier.fillMaxWidth(),
										color = MaterialTheme.colorScheme.onSurface,
									)
								}
							}
					}
				}
			}
		}
	}
}

@Composable
private fun Preview(
	draft: EditorDraft,
	task: EditorTask,
	scope: AIScope,
	onApply: (AIApply) -> Unit,
	onTitle: (String) -> Unit,
	onTags: (List<String>) -> Unit,
	onDiscard: () -> Unit,
) {
	Text(
		"Vista previa",
		style = MaterialTheme.typography.labelLarge,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
	)
	Surface(
		shape = RoundedCornerShape(16.dp),
		color = MaterialTheme.colorScheme.surfaceContainer,
	) {
		SelectionContainer {
			Column(
				Modifier.fillMaxWidth().padding(16.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
			) {
				when (draft) {
					is EditorDraft.Lines -> {
						var number = 0
						draft.lines.forEach { line ->
							number = if (line.type == "numbered") number + 1 else 0
							val prefix =
								when (line.type) {
									"bullet",
									"toggle" -> "• "
									"numbered" -> "$number. "
									"checklist" -> if (line.checked) "☑ " else "☐ "
									"quote" -> "│ "
									else -> ""
								}
							Text(
								prefix + line.text,
								Modifier.padding(start = (line.level * 16).dp),
								style =
									if (line.type.startsWith("heading"))
										MaterialTheme.typography.titleMedium
									else MaterialTheme.typography.bodyMedium,
								textDecoration =
									if (line.checked) TextDecoration.LineThrough else null,
							)
						}
					}
					is EditorDraft.Title ->
						Text(draft.value, style = MaterialTheme.typography.titleMedium)
					is EditorDraft.Tags -> Text(draft.values.joinToString("  ") { "#$it" })
				}
			}
		}
	}
	val primary = Modifier.fillMaxWidth().heightIn(min = 48.dp)
	when (draft) {
		is EditorDraft.Lines -> {
			val replace =
				when (scope) {
					AIScope.SELECTION -> "Reemplazar selección"
					AIScope.BLOCK -> "Reemplazar bloque"
					AIScope.NOTE -> "Reemplazar el texto de la nota"
				}
			// The safe choice comes first when the result is not a rewrite.
			val choices =
				if (task.rewrites)
					listOf(
						replace to AIApply.REPLACE,
						"Insertar debajo" to AIApply.INSERT_BELOW,
						"Añadir como nuevos bloques" to AIApply.APPEND,
					)
				else
					listOf(
						"Insertar debajo" to AIApply.INSERT_BELOW,
						"Añadir como nuevos bloques" to AIApply.APPEND,
						replace to AIApply.REPLACE,
					)
			Button(
				onClick = { onApply(choices.first().second) },
				modifier = primary,
				shape = RoundedCornerShape(16.dp),
			) {
				Text(choices.first().first)
			}
			choices.drop(1).forEach { (label, mode) ->
				OutlinedButton(
					onClick = { onApply(mode) },
					modifier = primary,
					shape = RoundedCornerShape(16.dp),
				) {
					Text(label)
				}
			}
			Text(
				"Al reemplazar, el formato del texto anterior se pierde; los enlaces y las " +
					"referencias que sigan escritos se conservan. Puedes deshacerlo.",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
		is EditorDraft.Title ->
			Button(onClick = { onTitle(draft.value) }, modifier = primary) {
				Text("Usar como título")
			}
		is EditorDraft.Tags ->
			Button(onClick = { onTags(draft.values) }, modifier = primary) {
				Text("Añadir etiquetas")
			}
	}
	TextButton(onClick = onDiscard, modifier = primary) { Text("Descartar") }
}
