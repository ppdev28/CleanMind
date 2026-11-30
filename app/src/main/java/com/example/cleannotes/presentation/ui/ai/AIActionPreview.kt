package com.example.cleannotes.presentation.ui.ai

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.ActionProposal
import com.example.cleannotes.ai.domain.ProposalStatus
import com.example.cleannotes.model.MAX_TAG_CHARS
import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockEdit
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.normalizedTags
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.appSurface
import java.text.DateFormat
import java.util.Calendar

internal fun formatDue(at: Long): String =
	DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(at)

private val repeatLabels =
	mapOf("day" to "cada día", "week" to "cada semana", "month" to "cada mes")

private fun excerpt(block: Block): String {
	val text =
		when (val content = block.content) {
			is BlockContent.Text -> content.text
			is BlockContent.Link -> content.title.ifBlank { content.url }
			is BlockContent.NoteReference -> content.title
			is BlockContent.Image -> return "una imagen"
			BlockContent.Divider -> return "un separador"
		}.replace('\n', ' ')
	if (text.isBlank()) return "un bloque vacío"
	return "«${text.take(EXCERPT_CHARS)}${if (text.length > EXCERPT_CHARS) "…" else ""}»"
}

private fun describe(edit: BlockEdit): String {
	val target = edit.target?.let(::excerpt)
	val place =
		edit.after?.let { "después de ${excerpt(it)}" }
			?: if (edit.atStart) "al principio" else "al final"
	return when (edit.op) {
		BlockEdit.Op.DELETE -> "Eliminar $target"
		BlockEdit.Op.MOVE -> "Mover $target $place"
		BlockEdit.Op.INSERT -> {
			val what =
				when {
					edit.type == BlockType.DIVIDER -> "un separador"
					edit.type == BlockType.CHECKLIST ->
						"${if (edit.checked == true) "☑" else "☐"} ${edit.text}"
					else -> "«${edit.text}»"
				}
			"Añadir $place: $what"
		}
		BlockEdit.Op.UPDATE ->
			listOfNotNull(
					edit.text?.let { "Reescribir $target: «$it»" },
					edit.type?.let { "Convertir $target en ${blockNames.getValue(it)}" },
					edit.checked?.let { "${if (it) "Marcar" else "Desmarcar"} $target" },
					edit.depth?.let { "Cambiar la sangría de $target" },
				)
				.joinToString("\n")
	}
}

private val blockNames =
	mapOf(
		BlockType.PARAGRAPH to "párrafo",
		BlockType.HEADING1 to "encabezado grande",
		BlockType.HEADING2 to "encabezado mediano",
		BlockType.HEADING3 to "encabezado pequeño",
		BlockType.BULLET to "viñeta",
		BlockType.NUMBERED to "lista numerada",
		BlockType.CHECKLIST to "casilla",
		BlockType.TOGGLE to "desplegable",
		BlockType.QUOTE to "cita",
		BlockType.CALLOUT to "destacado",
		BlockType.CODE to "código",
		BlockType.DIVIDER to "separador",
		BlockType.IMAGE to "imagen",
		BlockType.LINK to "enlace",
		BlockType.NOTE_REFERENCE to "referencia",
	)

private fun tagList(tags: List<String>) = tags.joinToString(" ") { "#$it" }

private fun count(notes: Int) = if (notes == 1) "1 nota" else "$notes notas"

/** The headline and the exact effect of a change, so confirming never hides anything. */
internal fun describe(proposal: ActionProposal): Pair<String, List<String>> {
	val target = proposal.targetTitle?.let { "«$it»" } ?: "el elemento"
	return when (val action = proposal.action) {
		is AIAction.CreateNote ->
			"Nueva nota: ${action.title}" to
				listOfNotNull(action.text.takeIf { it.isNotBlank() }) +
					action.checklist.map { "☐ $it" } +
					listOfNotNull(
						action.folder?.let { "Carpeta: $it" },
						action.tags.takeIf { it.isNotEmpty() }?.let(::tagList),
					)
		is AIAction.CreateTask ->
			"Nueva tarea: ${action.title}" to
				listOfNotNull(
					action.details.takeIf { it.isNotBlank() },
					action.dueAt?.let {
						listOfNotNull("Aviso: ${formatDue(it)}", repeatLabels[action.repeat])
							.joinToString(" · ")
					} ?: "Sin fecha ni aviso",
				)
		is AIAction.UpdateNote ->
			"Cambiar $target" to
				listOfNotNull(
					action.title?.let { "Título nuevo: $it" },
					action.subtitle?.let { "Subtítulo nuevo: $it" },
					action.appendText?.let { "Añadir al final:\n$it" },
					action.tags?.let {
						if (it.isEmpty()) "Quitar todas las etiquetas" else "Etiquetas: ${tagList(it)}"
					},
					action.icon?.let { if (it.isEmpty()) "Quitar el icono" else "Icono: $it" },
				)
		is AIAction.UpdateTask ->
			"Cambiar $target" to
				listOfNotNull(
					action.title?.let { "Título nuevo: $it" },
					action.details?.let {
						if (it.isEmpty()) "Borrar el detalle" else "Detalle nuevo: $it"
					},
					action.dueAt?.let { "Avisar: ${formatDue(it)}" },
					action.repeat?.let { "Repetición: ${repeatLabels[it] ?: "ninguna"}" },
					"Quitar el aviso".takeIf { action.clearDue },
				)
		is AIAction.CompleteTask ->
			(if (action.reopen) "Reabrir $target" else "Completar $target") to emptyList()
		is AIAction.EditContent -> "Editar el contenido de $target" to action.edits.map(::describe)
		is AIAction.DeleteItem ->
			"Eliminar ${if (action.isTask) "la tarea" else "la nota"} $target" to
				listOf("Se borra para siempre.")
		is AIAction.CreateFolder -> "Nueva carpeta: ${action.name}" to emptyList()
		is AIAction.RenameFolder ->
			"Renombrar la carpeta «${action.folder}»" to listOf("Nombre nuevo: ${action.newName}")
		is AIAction.DeleteFolder ->
			"Eliminar la carpeta «${action.folder}»" to
				listOf(
					if (action.notes == 0) "Está vacía."
					else "No se borran notas: ${count(action.notes)} sin carpeta."
				)
		is AIAction.RenameTag ->
			if (action.newName == null)
				"Eliminar la etiqueta #${action.tag}" to
					listOf("Se quita de ${count(action.noteIds.size)}.")
			else
				"Renombrar la etiqueta #${action.tag}" to
					listOf("Nueva: #${action.newName}, en ${count(action.noteIds.size)}.")
		is AIAction.AddSubtasks -> "Añadir pasos a $target" to action.steps.map { "☐ $it" }
		is AIAction.MoveToFolder ->
			"Mover $target" to
				listOf(action.folder?.let { "A la carpeta $it" } ?: "Fuera de su carpeta")
		is AIAction.SetPinned ->
			(if (action.pinned) "Fijar $target" else "Desfijar $target") to emptyList()
	}
}

private val AIAction.editable
	get() =
		when (this) {
			is AIAction.CompleteTask,
			is AIAction.SetPinned,
			is AIAction.EditContent,
			is AIAction.DeleteItem,
			is AIAction.DeleteFolder -> false
			else -> true
		}

@Composable
fun AIActionPreview(
	proposal: ActionProposal,
	enabled: Boolean,
	onToggle: () -> Unit,
	onEdit: () -> Unit,
	onDiscard: () -> Unit,
	onOpen: (Int) -> Unit,
) {
	val (title, lines) = remember(proposal) { describe(proposal) }
	val shape = RoundedCornerShape(16.dp)
	val done = proposal.status == ProposalStatus.DONE
	Surface(
		modifier =
			Modifier.fillMaxWidth().appSurface(shape, selected = proposal.open && proposal.selected),
		shape = shape,
		color = Color.Transparent,
	) {
		Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
			Row(
				Modifier.fillMaxWidth()
					.then(
						if (proposal.open)
							Modifier.toggleable(
								proposal.selected,
								enabled = enabled,
								role = Role.Checkbox,
								onValueChange = { onToggle() },
							)
						else Modifier
					)
					.heightIn(min = 48.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(12.dp),
			) {
				when (proposal.status) {
					ProposalStatus.DONE -> Icon(MindIcons.CheckCircle, "Aplicado")
					ProposalStatus.EXECUTING ->
						CircularProgressIndicator(
							Modifier.size(24.dp).semantics { contentDescription = "Aplicando" },
							strokeWidth = 2.dp,
						)
					else -> Checkbox(proposal.selected, null, enabled = enabled)
				}
				Text(
					title,
					Modifier.weight(1f),
					style = MaterialTheme.typography.titleSmall,
					color =
						if (proposal.action.destructive) MaterialTheme.colorScheme.error
						else Color.Unspecified,
				)
			}
			Column(
				Modifier.padding(start = 36.dp),
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				// Nothing that would be lost stays hidden behind a count.
				val shown =
					if (proposal.action is AIAction.EditContent) lines else lines.take(MAX_LINES)
				shown.forEach {
					Text(
						it,
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = 6,
					)
				}
				if (lines.size > shown.size)
					Text(
						"y ${lines.size - MAX_LINES} más (pulsa Editar para verlos)",
						style = MaterialTheme.typography.bodySmall,
					)
				proposal.warning?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
				proposal.error?.let {
					Text(
						it,
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.error,
					)
				}
				val result = proposal.resultNoteId
				if (done && result != null)
					TextButton(
						onClick = { onOpen(result) },
						contentPadding = PaddingValues(0.dp),
					) {
						Text("Hecho · Abrir")
					}
				else if (done) Text("Hecho", style = MaterialTheme.typography.labelLarge)
			}
			if (proposal.open)
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
					if (proposal.action.editable)
						TextButton(
							onClick = onEdit,
							enabled = enabled,
							modifier = Modifier.semantics { contentDescription = "Editar $title" },
						) {
							Text("Editar")
						}
					TextButton(
						onClick = onDiscard,
						enabled = enabled,
						modifier = Modifier.semantics { contentDescription = "Descartar $title" },
					) {
						Text("Descartar")
					}
				}
		}
	}
}

private const val MAX_LINES = 8
private const val EXCERPT_CHARS = 60

/** The second confirmation, which names everything that is about to be lost. */
@Composable
fun AIDestructiveDialog(
	proposals: List<ActionProposal>,
	onConfirm: () -> Unit,
	onDismiss: () -> Unit,
) {
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("¿Confirmar la eliminación?") },
		text = {
			Column(
				Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				proposals.forEach { proposal ->
					val (title, lines) = describe(proposal)
					Text(title, style = MaterialTheme.typography.titleSmall)
					// Of an edit, only the blocks that disappear are repeated here.
					val action = proposal.action
					val lost =
						if (action is AIAction.EditContent)
							action.edits.filter { it.op == BlockEdit.Op.DELETE }.map(::describe)
						else lines
					lost.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
				}
				Text("No se puede deshacer.", style = MaterialTheme.typography.bodyMedium)
			}
		},
		confirmButton = {
			TextButton(onClick = onConfirm) {
				Text("Eliminar", color = MaterialTheme.colorScheme.error)
			}
		},
		dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
	)
}

@Composable
fun AIProposalActions(
	proposals: List<ActionProposal>,
	enabled: Boolean,
	onConfirmAll: () -> Unit,
	onConfirmSelected: () -> Unit,
	onDiscardAll: () -> Unit,
) {
	val open = proposals.count { it.open }
	val selected = proposals.count { it.open && it.selected }
	FlowRow(
		Modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		TextButton(onClick = onDiscardAll, enabled = enabled) { Text("Descartar") }
		if (open > 1)
			OutlinedButton(onClick = onConfirmAll, enabled = enabled) { Text("Confirmar todo") }
		Button(onClick = onConfirmSelected, enabled = enabled && selected > 0) {
			Text(if (open > 1) "Confirmar selección ($selected)" else "Confirmar")
		}
	}
}

/** Edits the proposed values; nothing is stored until the proposal is confirmed. */
@Composable
fun AIEditProposalDialog(action: AIAction, onSave: (AIAction) -> Unit, onDismiss: () -> Unit) {
	AIProposalEditor(action, onSave, onDismiss) { fields, save, cancel ->
		AlertDialog(
			onDismissRequest = onDismiss,
			title = { Text("Editar propuesta") },
			text = fields,
			confirmButton = save,
			dismissButton = cancel,
		)
	}
}

/** The form itself, independent of the window that frames it. */
@Composable
internal fun AIProposalEditor(
	action: AIAction,
	onSave: (AIAction) -> Unit,
	onDismiss: () -> Unit,
	frame:
		@Composable
		(
			fields: @Composable () -> Unit,
			save: @Composable () -> Unit,
			cancel: @Composable () -> Unit,
		) -> Unit,
) {
	var draft by remember(action) { mutableStateOf(action) }
	var list by
		remember(action) {
			mutableStateOf(
				when (action) {
					is AIAction.CreateNote -> action.checklist.joinToString("\n")
					is AIAction.AddSubtasks -> action.steps.joinToString("\n")
					is AIAction.UpdateNote -> action.tags.orEmpty().joinToString("\n")
					else -> ""
				}
			)
		}

	fun items() = list.lines().map { it.trim() }.filter { it.isNotEmpty() }

	val current = draft
	val valid =
		when (current) {
			is AIAction.CreateNote -> current.title.isNotBlank()
			is AIAction.CreateTask -> current.title.isNotBlank()
			is AIAction.UpdateNote ->
				current.title?.isBlank() != true &&
					current != AIAction.UpdateNote(current.targetId)
			is AIAction.UpdateTask ->
				current.title?.isBlank() != true &&
					current != AIAction.UpdateTask(current.targetId)
			is AIAction.AddSubtasks -> items().isNotEmpty()
			is AIAction.CreateFolder -> current.name.isNotBlank()
			is AIAction.RenameFolder -> current.newName.isNotBlank()
			is AIAction.RenameTag -> current.newName?.isBlank() != true
			else -> true
		}
	frame(
		{
			Column(
				Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				when (current) {
					is AIAction.CreateNote -> {
						Field("Título", current.title) { draft = current.copy(title = it) }
						Field("Texto", current.text, 2) { draft = current.copy(text = it) }
						Field("Casillas, una por línea", list, 2) { list = it }
						Field("Carpeta (opcional)", current.folder.orEmpty()) {
							draft = current.copy(folder = it.take(40).ifBlank { null })
						}
					}
					is AIAction.CreateTask -> {
						Field("Título", current.title) { draft = current.copy(title = it) }
						Field("Detalle", current.details, 2) { draft = current.copy(details = it) }
						DueField(current.dueAt, removable = current.dueAt != null) { due ->
							draft =
								current.copy(
									dueAt = due,
									repeat = if (due == null) "none" else current.repeat,
								)
						}
					}
					is AIAction.UpdateNote -> {
						current.title?.let { value ->
							Field("Título", value) { draft = current.copy(title = it) }
						}
						current.subtitle?.let { value ->
							Field("Subtítulo", value) { draft = current.copy(subtitle = it) }
						}
						current.appendText?.let { value ->
							Field("Texto que se añade", value, 3) {
								draft = current.copy(appendText = it)
							}
						}
						current.tags?.let {
							Field("Etiquetas, una por línea", list, 2) { list = it }
						}
						current.icon?.let { value ->
							Field("Icono", value) { draft = current.copy(icon = it.take(8)) }
						}
					}
					is AIAction.UpdateTask -> {
						current.title?.let { value ->
							Field("Título", value) { draft = current.copy(title = it) }
						}
						current.details?.let { value ->
							Field("Detalle", value, 2) { draft = current.copy(details = it) }
						}
						DueField(current.dueAt, removable = current.dueAt != null) { due ->
							draft = current.copy(dueAt = due, clearDue = false)
						}
					}
					is AIAction.AddSubtasks -> Field("Pasos, uno por línea", list, 4) { list = it }
					is AIAction.MoveToFolder ->
						Field("Carpeta (vacío: sin carpeta)", current.folder.orEmpty()) {
							draft = current.copy(folder = it.take(40).ifBlank { null })
						}
					is AIAction.CreateFolder ->
						Field("Nombre", current.name) { draft = current.copy(name = it.take(40)) }
					is AIAction.RenameFolder ->
						Field("Nombre nuevo", current.newName) {
							draft = current.copy(newName = it.take(40))
						}
					is AIAction.RenameTag ->
						current.newName?.let { value ->
							Field("Etiqueta nueva", value) {
								draft = current.copy(newName = it.take(MAX_TAG_CHARS))
							}
						} ?: Text("Se eliminará la etiqueta.")
					is AIAction.CompleteTask,
					is AIAction.SetPinned,
					is AIAction.EditContent,
					is AIAction.DeleteItem,
					is AIAction.DeleteFolder -> Unit
				}
			}
		},
		{
			TextButton(
				enabled = valid,
				onClick = {
					onSave(
						when (val value = draft) {
							is AIAction.CreateNote -> value.copy(checklist = items())
							is AIAction.AddSubtasks -> value.copy(steps = items())
							is AIAction.UpdateNote ->
								value.copy(tags = value.tags?.let { normalizedTags(items()) })
							else -> value
						}
					)
				},
			) {
				Text("Guardar cambios")
			}
		},
		{ TextButton(onClick = onDismiss) { Text("Cancelar") } },
	)
}

@Composable
private fun Field(label: String, value: String, minLines: Int = 1, onChange: (String) -> Unit) {
	OutlinedTextField(
		value,
		onChange,
		label = { Text(label) },
		modifier = Modifier.fillMaxWidth(),
		minLines = minLines,
		maxLines = 8,
	)
}

@Composable
private fun DueField(dueAt: Long?, removable: Boolean, onChange: (Long?) -> Unit) {
	val context = LocalContext.current
	val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
	val dialogContext =
		remember(context, dark) {
			ContextThemeWrapper(
				context,
				if (dark) R.style.Theme_CleanMind_Dialog_Dark
				else R.style.Theme_CleanMind_Dialog_Light,
			)
		}
	Column {
		Text(
			dueAt?.let { "Aviso: ${formatDue(it)}" } ?: "Sin cambios de fecha",
			style = MaterialTheme.typography.bodyMedium,
		)
		Row {
			TextButton(
				onClick = {
					val calendar =
						Calendar.getInstance().apply {
							if (dueAt != null) timeInMillis = dueAt
							else {
								add(Calendar.DAY_OF_YEAR, 1)
								set(Calendar.HOUR_OF_DAY, 9)
								set(Calendar.MINUTE, 0)
							}
							set(Calendar.SECOND, 0)
							set(Calendar.MILLISECOND, 0)
						}
					DatePickerDialog(
							dialogContext,
							{ _, year, month, day ->
								calendar.set(year, month, day)
								TimePickerDialog(
										dialogContext,
										{ _, hour, minute ->
											calendar.set(Calendar.HOUR_OF_DAY, hour)
											calendar.set(Calendar.MINUTE, minute)
											onChange(calendar.timeInMillis)
										},
										calendar.get(Calendar.HOUR_OF_DAY),
										calendar.get(Calendar.MINUTE),
										android.text.format.DateFormat.is24HourFormat(context),
									)
									.show()
							},
							calendar.get(Calendar.YEAR),
							calendar.get(Calendar.MONTH),
							calendar.get(Calendar.DAY_OF_MONTH),
						)
						.show()
				}
			) {
				Text("Elegir fecha")
			}
			if (removable) TextButton(onClick = { onChange(null) }) { Text("Quitar fecha") }
		}
	}
}
