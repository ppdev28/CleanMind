package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.normalizedTags
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockGutter
import java.text.DateFormat

private val icons = listOf("🌱", "💡", "✅", "📌", "📚", "🧠", "✨", "🎯", "🛠️", "❤️")

/** Adds the comma separated tags in [value]. */
internal fun addTag(tags: List<String>, value: String): List<String> =
	normalizedTags(tags + value.split(','))

@Composable
internal fun NoteHeader(
	title: String,
	document: NoteDocument,
	enabled: Boolean,
	onTitle: (String) -> Unit,
	onNext: () -> Unit,
) {
	Column(
		Modifier.fillMaxWidth().padding(horizontal = BlockGutter).padding(bottom = 12.dp),
		verticalArrangement = Arrangement.spacedBy(4.dp),
	) {
		if (document.icon.isNotEmpty())
			Text(document.icon, fontSize = 32.sp, lineHeight = 42.sp)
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
			MaterialTheme.typography.headlineLarge,
			enabled,
			Modifier.semantics { heading() },
			ImeAction.Next,
			onNext,
		)
		if (document.subtitle.isNotBlank())
			Text(
				document.subtitle,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
	}
}

@Composable
internal fun NoteDetailsSheet(
	document: NoteDocument,
	context: EditorContext,
	enabled: Boolean,
	onDocument: ((NoteDocument) -> NoteDocument) -> Unit,
	onDismiss: () -> Unit,
) {
	EditorSheet("Detalles de la nota", onDismiss) {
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
							onDocument { it.copy(icon = if (it.icon == icon) "" else icon) }
						},
						label = { Text(icon) },
						enabled = enabled,
						modifier = Modifier.padding(end = 8.dp),
					)
				}
			}
		}
		Property("Etiquetas") { TagEditor(document.tags, enabled, onDocument) }
		context.createdAt?.let { created ->
			val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
			Text(
				"Creada: ${format.format(created)}" +
					context.updatedAt?.let { "\nEditada: ${format.format(it)}" }.orEmpty(),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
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
