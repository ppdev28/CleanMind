package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.blocks.MarkKind
import com.example.cleannotes.model.blocks.normalizedUrl
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditorController
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockRequest
import com.example.cleannotes.presentation.ui.edit_note.blocks.SlashCommand
import com.example.cleannotes.presentation.ui.edit_note.blocks.SlashCommands

internal fun blockIcon(type: BlockType) =
	when (type) {
		BlockType.PARAGRAPH -> MindIcons.TextFields
		BlockType.HEADING1 -> MindIcons.FormatH1
		BlockType.HEADING2 -> MindIcons.FormatH2
		BlockType.HEADING3 -> MindIcons.FormatH3
		BlockType.BULLET -> MindIcons.FormatListBulleted
		BlockType.NUMBERED -> MindIcons.FormatListNumbered
		BlockType.CHECKLIST -> MindIcons.Checklist
		BlockType.TOGGLE -> MindIcons.Toggle
		BlockType.QUOTE -> MindIcons.FormatQuote
		BlockType.CALLOUT -> MindIcons.Callout
		BlockType.CODE -> MindIcons.Code
		BlockType.DIVIDER -> MindIcons.HorizontalRule
		BlockType.IMAGE -> MindIcons.Image
		BlockType.LINK -> MindIcons.Link
		BlockType.NOTE_REFERENCE -> MindIcons.AlternateEmail
	}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorSheet(
	title: String,
	onDismiss: () -> Unit,
	content: @Composable ColumnScope.() -> Unit,
) {
	AppBottomSheet(onDismissRequest = onDismiss) {
		Column(
			Modifier.fillMaxWidth()
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 24.dp)
				.padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text(title, style = MaterialTheme.typography.titleLarge)
			content()
		}
	}
}

/** Blocks as icons with names, in as many columns as the screen allows. */
@Composable
internal fun BlockGridSheet(
	title: String,
	commands: List<SlashCommand> = SlashCommands.all,
	onChoose: (BlockType) -> Unit,
	onDismiss: () -> Unit,
) {
	EditorSheet(title, onDismiss) {
		FlowRow(
			Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
			maxItemsInEachRow = 6,
		) {
			commands.forEach { command ->
				Surface(
					onClick = { onChoose(command.type) },
					modifier = Modifier.weight(1f).widthIn(min = 96.dp),
					shape = RoundedCornerShape(12.dp),
					color = MaterialTheme.colorScheme.surfaceContainer,
				) {
					Column(
						Modifier.heightIn(min = 76.dp).padding(8.dp),
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement =
							Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
					) {
						Icon(blockIcon(command.type), null)
						Text(
							command.label,
							style = MaterialTheme.typography.labelMedium,
							textAlign = TextAlign.Center,
						)
					}
				}
			}
			// Fills the last row so tiles keep the same width.
			repeat(2) { Spacer(Modifier.weight(1f).widthIn(min = 96.dp)) }
		}
	}
}

@Composable
private fun ActionRow(
	label: String,
	icon: ImageVector,
	destructive: Boolean = false,
	onClick: () -> Unit,
) {
	val color =
		if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
	Row(
		Modifier.fillMaxWidth()
			.clip(RoundedCornerShape(12.dp))
			.clickable(role = Role.Button, onClick = onClick)
			.heightIn(min = 48.dp)
			.padding(horizontal = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Icon(icon, null, tint = color)
		Text(label, style = MaterialTheme.typography.bodyMedium, color = color)
	}
}

/** Everything that can be done with one block. */
@Composable
internal fun BlockActionsSheet(
	controller: BlockEditorController,
	onConvert: () -> Unit,
	onCopy: () -> Unit,
	onDelete: () -> Unit,
	onOpenLink: (String) -> Unit,
	onOpenNote: (noteId: Int, createdAt: Long) -> Unit,
	onAssistant: (() -> Unit)?,
	onDismiss: () -> Unit,
) {
	val block = controller.blocks.firstOrNull { it.id == controller.anchorId } ?: return
	fun run(action: () -> Unit) {
		onDismiss()
		action()
	}
	EditorSheet("Bloque · ${SlashCommands.label(block.type)}", onDismiss) {
		Column {
			when (val content = block.content) {
				is BlockContent.Link -> {
					ActionRow("Abrir enlace", MindIcons.OpenInNew) {
						run { onOpenLink(content.url) }
					}
					ActionRow("Editar enlace", MindIcons.Link) {
						run { controller.onRequest(BlockRequest.LINK) }
					}
				}
				is BlockContent.NoteReference ->
					ActionRow("Abrir nota", MindIcons.OpenInNew) {
						run { onOpenNote(content.noteId, content.noteCreatedAt) }
					}
				else -> Unit
			}
			if (onAssistant != null && block.type.textual)
				ActionRow("Acciones de IA", AIIcons.Spark) { run(onAssistant) }
			ActionRow("Insertar arriba", MindIcons.ArrowUpward) { run(controller::insertAbove) }
			ActionRow("Insertar debajo", MindIcons.ArrowDownward) { run(controller::insertBelow) }
			ActionRow("Subir", MindIcons.ExpandLess) { run { controller.move(up = true) } }
			ActionRow("Bajar", MindIcons.ExpandMore) { run { controller.move(up = false) } }
			ActionRow("Aumentar nivel", MindIcons.FormatIndentIncrease) { run(controller::indent) }
			ActionRow("Reducir nivel", MindIcons.FormatIndentDecrease) { run(controller::outdent) }
			if (block.type != BlockType.IMAGE)
				ActionRow("Convertir en…", MindIcons.SwapHoriz) { run(onConvert) }
			ActionRow("Duplicar", MindIcons.Duplicate) { run(controller::duplicate) }
			ActionRow("Copiar", MindIcons.ContentCopy) { run(onCopy) }
			ActionRow("Seleccionar varios", MindIcons.SelectAll) {
				run { controller.startSelection(block.id) }
			}
			ActionRow("Eliminar bloque", MindIcons.Delete, destructive = true) { run(onDelete) }
		}
	}
}

/** Inline styles, alignment and the spacing of the whole note. */
@Composable
internal fun FormatSheet(
	controller: BlockEditorController,
	enabled: Boolean,
	onDismiss: () -> Unit,
) {
	val block = controller.blocks.firstOrNull { it.id == controller.anchorId }
	val document: NoteDocument = controller.document
	EditorSheet("Formato de texto", onDismiss) {
		Text("Tipo de bloque", style = MaterialTheme.typography.labelLarge)
		FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			SlashCommands.all
				.filter { it.type.textual || it.type == BlockType.DIVIDER }
				.forEach { command ->
					FilterChip(
						selected = block?.type == command.type,
						enabled = enabled,
						onClick = {
							controller.convert(command.type)
							onDismiss()
						},
						label = { Text(command.label) },
					)
				}
		}
		Text("Estilo", style = MaterialTheme.typography.labelLarge)
		Text(
			"Se aplica a la selección o al bloque actual.",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
		FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			listOf(
					"Negrita" to MarkKind.BOLD,
					"Cursiva" to MarkKind.ITALIC,
					"Subrayado" to MarkKind.UNDERLINE,
					"Tachado" to MarkKind.STRIKE,
					"Resaltado" to MarkKind.HIGHLIGHT,
					"Código en línea" to MarkKind.CODE,
				)
				.forEach { (label, kind) ->
					FilterChip(
						selected = kind in controller.activeKinds,
						enabled = enabled,
						onClick = { controller.format(kind) },
						label = { Text(label) },
					)
				}
			AssistChip(
				onClick = {
					onDismiss()
					controller.onRequest(BlockRequest.LINK)
				},
				label = { Text("Enlace") },
				enabled = enabled,
			)
			AssistChip(
				onClick = { controller.clearFormat() },
				label = { Text("Borrar formato") },
				enabled = enabled,
			)
		}
		Text("Alineación y nivel", style = MaterialTheme.typography.labelLarge)
		Row(Modifier.horizontalScroll(rememberScrollState())) {
			listOf(
					Triple(MindIcons.FormatAlignLeft, "Alinear a la izquierda", 0),
					Triple(MindIcons.FormatAlignCenter, "Centrar", 2),
					Triple(MindIcons.FormatAlignRight, "Alinear a la derecha", 1),
				)
				.forEach { (icon, label, value) ->
					IconToggleButton(
						checked = block?.properties?.align == value,
						enabled = enabled && block?.type?.textual == true,
						onCheckedChange = { controller.align(value) },
					) {
						Icon(icon, label)
					}
				}
			IconButton(onClick = { controller.indent() }, enabled = enabled) {
				Icon(MindIcons.FormatIndentIncrease, "Aumentar nivel")
			}
			IconButton(onClick = { controller.outdent() }, enabled = enabled) {
				Icon(MindIcons.FormatIndentDecrease, "Reducir nivel")
			}
		}
		SpacingOptions("Interlineado", listOf(1f, 1.3f, 1.5f, 2f), document.lineSpacing) { value ->
			controller.update { it.copy(lineSpacing = value) }
		}
		SpacingOptions("Espacio entre bloques", listOf(0, 8, 16, 24), document.paragraphSpacing) {
			value ->
			controller.update { it.copy(paragraphSpacing = value) }
		}
		SpacingOptions(
			"Espacio extra entre líneas",
			listOf(0, 4, 8, 16),
			document.extraLineSpacing,
		) { value ->
			controller.update { it.copy(extraLineSpacing = value) }
		}
	}
}

@Composable
private fun <T> SpacingOptions(label: String, values: List<T>, selected: T, onSelect: (T) -> Unit) {
	Text(label, style = MaterialTheme.typography.labelLarge)
	Row(
		Modifier.horizontalScroll(rememberScrollState()),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		values.forEach { value ->
			FilterChip(
				selected = value == selected,
				onClick = { onSelect(value) },
				label = { Text(value.toString()) },
			)
		}
	}
}

@Composable
internal fun ImageSheet(
	media: EditorMedia,
	onAttach: () -> Unit,
	onPaste: () -> Unit,
	onDismiss: () -> Unit,
) {
	EditorSheet("Imágenes y archivos", onDismiss) {
		Column {
			ActionRow("Elegir imagen", MindIcons.Image) {
				onDismiss()
				media.chooseImage()
			}
			ActionRow("Hacer foto", MindIcons.Add) {
				onDismiss()
				media.takePhoto()
			}
			ActionRow("Pegar imagen", MindIcons.ContentCopy) {
				onDismiss()
				onPaste()
			}
			ActionRow("Adjuntar archivo", MindIcons.AttachFile) {
				onDismiss()
				onAttach()
			}
		}
	}
}

@Composable
internal fun LinkSheet(
	url: String,
	label: String,
	existing: Boolean,
	onSave: (url: String, label: String) -> Unit,
	onOpen: (String) -> Unit,
	onRemove: () -> Unit,
	onDismiss: () -> Unit,
) {
	var address by rememberSaveable { mutableStateOf(url) }
	var text by rememberSaveable { mutableStateOf(label) }
	val valid = normalizedUrl(address)
	EditorSheet(if (existing) "Editar enlace" else "Añadir enlace", onDismiss) {
		OutlinedTextField(
			address,
			{ address = it },
			Modifier.fillMaxWidth(),
			label = { Text("Dirección") },
			placeholder = { Text("https://…") },
			singleLine = true,
			isError = address.isNotBlank() && valid == null,
			supportingText =
				if (address.isNotBlank() && valid == null) {
					{ Text("Usa una dirección web o de correo.") }
				} else null,
			keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
		)
		OutlinedTextField(
			text,
			{ text = it },
			Modifier.fillMaxWidth(),
			label = { Text("Texto (opcional)") },
			singleLine = true,
		)
		Button(
			onClick = { onSave(valid!!, text.trim()) },
			enabled = valid != null,
			modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
			shape = RoundedCornerShape(16.dp),
		) {
			Text("Guardar enlace")
		}
		if (existing)
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				TextButton(onClick = { onOpen(url) }) { Text("Abrir") }
				TextButton(onClick = onRemove) { Text("Quitar enlace") }
			}
	}
}

@Composable
internal fun NotePickerSheet(
	controller: BlockEditorController,
	onPick: (NoteTarget) -> Unit,
	onDismiss: () -> Unit,
) {
	var query by rememberSaveable { mutableStateOf("") }
	val matches = controller.notes(query)
	EditorSheet("Referenciar una nota", onDismiss) {
		OutlinedTextField(
			query,
			{ query = it },
			Modifier.fillMaxWidth(),
			label = { Text("Buscar nota") },
			singleLine = true,
		)
		if (matches.isEmpty())
			Text(
				"No hay notas que coincidan.",
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		Column {
			// A sheet is for picking, not browsing: typing narrows a long collection.
			matches.take(40).forEach { note ->
				ActionRow(note.title, MindIcons.Notes) { onPick(note) }
			}
		}
	}
}

@Composable
internal fun FolderSheet(context: EditorContext, onFolder: (Int?) -> Unit, onDismiss: () -> Unit) {
	EditorSheet("Mover a carpeta", onDismiss) {
		Column {
			(listOf(null) + context.folders).forEach { folder ->
				ActionRow(
					folder?.name ?: "Sin carpeta",
					if (folder?.id == context.folderId) MindIcons.Check else MindIcons.FolderOpen,
				) {
					onFolder(folder?.id)
					onDismiss()
				}
			}
		}
		if (context.folders.isEmpty())
			Text(
				"Crea carpetas desde la pestaña Notas.",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
	}
}
