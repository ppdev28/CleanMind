package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockGutter
import com.example.cleannotes.presentation.ui.motion.AppMotion
import java.text.DateFormat

private val icons = listOf("🌱", "💡", "✅", "📌", "📚", "🧠", "✨", "🎯", "🛠️", "❤️")
private const val MAX_TAGS = 20
private const val MAX_TAG_CHARS = 30

/** A tag as stored: no leading "#", no surrounding space and no repeats. */
internal fun addTag(tags: List<String>, value: String): List<String> {
	val added =
		value
			.split(',')
			.map { it.trim().trimStart('#').trim().replace(Regex("\\s+"), " ").take(MAX_TAG_CHARS) }
			.filter { it.isNotEmpty() }
	return (tags + added).distinctBy { it.lowercase() }.take(MAX_TAGS)
}

/**
 * The top of the document: icon, title and the few details already set. Everything else stays folded
 * under "Propiedades", so starting to write never requires classifying the note.
 */
@Composable
internal fun NoteHeader(
	title: String,
	document: NoteDocument,
	context: EditorContext,
	enabled: Boolean,
	onTitle: (String) -> Unit,
	/** Enter on the title continues in the body. */
	onNext: () -> Unit,
	onDocument: ((NoteDocument) -> NoteDocument) -> Unit,
	onFolder: (Int?) -> Unit,
	onReminder: () -> Unit,
) {
	var expanded by rememberSaveable { mutableStateOf(false) }
	val folder = context.folders.firstOrNull { it.id == context.folderId }
	val muted = MaterialTheme.colorScheme.onSurfaceVariant
	Column(
		Modifier.fillMaxWidth().padding(horizontal = BlockGutter).padding(bottom = 8.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		if (document.icon.isNotEmpty())
			Text(
				document.icon,
				Modifier.clip(RoundedCornerShape(12.dp))
					.clickable(enabled, "Cambiar icono", Role.Button) { expanded = true }
					.semantics { contentDescription = "Icono ${document.icon}" },
				fontSize = 40.sp,
				lineHeight = 52.sp,
			)
		HeaderField(
			title,
			{ value ->
				if ('\n' in value) {
					onTitle(value.replace("\n", ""))
					onNext()
				} else onTitle(value)
			},
			"Sin título",
			"Título",
			MaterialTheme.typography.headlineLarge.copy(fontSize = 28.sp, lineHeight = 36.sp),
			enabled,
			Modifier.semantics { heading() },
			ImeAction.Next,
			onNext,
		)
		if (!expanded && document.subtitle.isNotBlank())
			HeaderField(
				document.subtitle,
				{ value -> onDocument { it.copy(subtitle = value) } },
				"Subtítulo",
				"Subtítulo",
				MaterialTheme.typography.bodyMedium.copy(color = muted),
				enabled,
			)
		Row(
			Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (folder != null) Detail(folder.name, "Carpeta ${folder.name}") { expanded = true }
			document.tags.forEach { tag -> Detail("#$tag", "Etiqueta $tag") { expanded = true } }
			if (document.reminder != null && !document.reminderCompleted)
				Detail(
					DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
						.format(document.reminder.at),
					"Recordatorio",
					onReminder,
				)
			TextButton(
				onClick = { expanded = !expanded },
				contentPadding = PaddingValues(horizontal = 4.dp),
				modifier =
					Modifier.semantics {
						stateDescription = if (expanded) "Desplegadas" else "Plegadas"
					},
			) {
				Icon(
					if (expanded) MindIcons.ExpandLess else MindIcons.ExpandMore,
					null,
					Modifier.size(18.dp),
					tint = muted,
				)
				Spacer(Modifier.width(4.dp))
				Text("Propiedades", color = muted, style = MaterialTheme.typography.labelLarge)
			}
		}
		AnimatedVisibility(expanded, enter = AppMotion.reveal(), exit = AppMotion.conceal()) {
			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
				Property("Subtítulo") {
					HeaderField(
						document.subtitle,
						{ value -> onDocument { it.copy(subtitle = value) } },
						"Opcional",
						"Subtítulo",
						MaterialTheme.typography.bodyMedium,
						enabled,
					)
				}
				Property("Icono") {
					Row(Modifier.horizontalScroll(rememberScrollState())) {
						icons.forEach { icon ->
							FilterChip(
								selected = document.icon == icon,
								onClick = {
									onDocument {
										it.copy(icon = if (it.icon == icon) "" else icon)
									}
								},
								label = { Text(icon) },
								enabled = enabled,
								modifier = Modifier.padding(end = 8.dp),
							)
						}
					}
				}
				Property("Carpeta") {
					FolderChoice(context, enabled, onFolder)
				}
				Property("Etiquetas") { TagEditor(document.tags, enabled, onDocument) }
				Property("Recordatorio") {
					TextButton(onClick = onReminder, enabled = enabled) {
						Text(
							document.reminder
								?.takeUnless { document.reminderCompleted }
								?.let {
									DateFormat.getDateTimeInstance(
											DateFormat.MEDIUM,
											DateFormat.SHORT,
										)
										.format(it.at)
								} ?: "Añadir aviso"
						)
					}
				}
				context.createdAt?.let { created ->
					val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
					Text(
						"Creada: ${format.format(created)}" +
							context.updatedAt
								?.let { "\nEditada: ${format.format(it)}" }
								.orEmpty(),
						style = MaterialTheme.typography.bodySmall,
						color = muted,
					)
				}
				HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
			}
		}
	}
}

@Composable
private fun HeaderField(
	value: String,
	onChange: (String) -> Unit,
	placeholder: String,
	label: String,
	style: TextStyle,
	enabled: Boolean,
	modifier: Modifier = Modifier,
	imeAction: ImeAction = ImeAction.Default,
	onNext: () -> Unit = {},
) {
	val color =
		if (style.color == androidx.compose.ui.graphics.Color.Unspecified)
			MaterialTheme.colorScheme.onSurface
		else style.color
	BasicTextField(
		value,
		onChange,
		enabled = enabled,
		modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
		textStyle = style.copy(color = color),
		cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
		keyboardOptions =
			KeyboardOptions(
				capitalization = KeyboardCapitalization.Sentences,
				imeAction = imeAction,
			),
		keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onNext() }),
		decorationBox = { field ->
			Box {
				if (value.isEmpty())
					Text(
						placeholder,
						style = style,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				field()
			}
		},
	)
}

@Composable
private fun Detail(text: String, description: String, onClick: () -> Unit) {
	Surface(
		onClick = onClick,
		shape = RoundedCornerShape(8.dp),
		color = MaterialTheme.colorScheme.surfaceContainer,
		modifier = Modifier.semantics { contentDescription = description },
	) {
		Text(
			text,
			Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
			style = MaterialTheme.typography.labelMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			maxLines = 1,
		)
	}
}

@Composable
private fun Property(label: String, content: @Composable () -> Unit) {
	Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
		Text(
			label,
			style = MaterialTheme.typography.labelMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
		content()
	}
}

@Composable
private fun FolderChoice(context: EditorContext, enabled: Boolean, onFolder: (Int?) -> Unit) {
	var open by remember { mutableStateOf(false) }
	val current = context.folders.firstOrNull { it.id == context.folderId }
	Box {
		TextButton(onClick = { open = true }, enabled = enabled && context.loaded) {
			Icon(MindIcons.FolderOpen, null, Modifier.size(18.dp))
			Spacer(Modifier.width(8.dp))
			Text(current?.name ?: "Sin carpeta")
		}
		DropdownMenu(open, { open = false }) {
			(listOf(null) + context.folders).forEach { folder ->
				DropdownMenuItem(
					text = { Text(folder?.name ?: "Sin carpeta") },
					onClick = {
						open = false
						onFolder(folder?.id)
					},
					trailingIcon = {
						if (folder?.id == context.folderId) Icon(MindIcons.Check, "Actual")
					},
				)
			}
		}
	}
}

@Composable
private fun TagEditor(
	tags: List<String>,
	enabled: Boolean,
	onDocument: ((NoteDocument) -> NoteDocument) -> Unit,
) {
	var draft by rememberSaveable { mutableStateOf("") }
	fun commit() {
		val value = draft
		draft = ""
		if (value.isNotBlank()) onDocument { it.copy(tags = addTag(it.tags, value)) }
	}
	if (tags.isNotEmpty())
		Row(
			Modifier.horizontalScroll(rememberScrollState()),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			tags.forEach { tag ->
				InputChip(
					selected = false,
					enabled = enabled,
					onClick = { onDocument { it.copy(tags = it.tags - tag) } },
					label = { Text("#$tag") },
					trailingIcon = {
						Icon(MindIcons.Close, "Quitar etiqueta $tag", Modifier.size(16.dp))
					},
				)
			}
		}
	Row(verticalAlignment = Alignment.CenterVertically) {
		Box(Modifier.weight(1f)) {
			HeaderField(
				draft,
				{ if (it.endsWith(',')) {
						draft = it.dropLast(1)
						commit()
					} else draft = it },
				"Añadir etiqueta",
				"Nueva etiqueta",
				MaterialTheme.typography.bodyMedium,
				enabled,
				imeAction = ImeAction.Done,
				onNext = ::commit,
				modifier = Modifier.heightIn(min = 32.dp),
			)
		}
		IconButton(onClick = ::commit, enabled = enabled && draft.isNotBlank()) {
			Icon(MindIcons.Add, "Añadir etiqueta")
		}
	}
}
