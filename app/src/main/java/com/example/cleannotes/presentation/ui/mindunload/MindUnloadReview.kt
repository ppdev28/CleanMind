package com.example.cleannotes.presentation.ui.mindunload

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.cleannotes.mindunload.*
import com.example.cleannotes.model.normalizedTags
import com.example.cleannotes.presentation.ui.design.MindIcons

@Composable
internal fun MindUnloadReview(
	review: UnloadReview,
	enabled: Boolean,
	onOriginal: () -> Unit,
	onReorganize: () -> Unit,
	onDiscard: () -> Unit,
	onSelectAll: (Boolean) -> Unit,
	onUpdate: (UnloadItem) -> Unit,
	onRemove: (String) -> Unit,
	onHideFirstStep: () -> Unit,
) {
	var collapsed by remember(review.id) { mutableStateOf(emptySet<UnloadType>()) }
	var editing by remember(review.id) { mutableStateOf<UnloadItem?>(null) }
	var excerpt by remember(review.id) { mutableStateOf<String?>(null) }
	val groups = remember(review.items) { review.items.groupBy { it.type } }

	LazyColumn(
		modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
		contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		item("intro") {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Organiza tus pensamientos", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
				Text(
					if (review.items.size == 1) "1 elemento identificado" else "${review.items.size} elementos identificados",
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				review.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
				FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					TextButton(onClick = onOriginal) { Text("Ver original") }
					TextButton(onClick = onReorganize, enabled = enabled) { Text("Reorganizar") }
					TextButton(onClick = onDiscard, enabled = enabled) { Text("Descartar propuestas") }
				}
			}
		}

		review.firstStep?.let { step ->
			item("first-step") {
				Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
					Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
						Text("Posible primer paso", style = MaterialTheme.typography.titleSmall)
						Text(step.action, style = MaterialTheme.typography.bodyMedium)
						Text(step.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
						TextButton(onClick = onHideFirstStep, enabled = enabled) { Text("Ocultar sugerencia") }
					}
				}
			}
		}

		if (review.items.isNotEmpty()) item("selection") {
			FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				TextButton(onClick = { onSelectAll(true) }, enabled = enabled) { Text("Seleccionar todo") }
				TextButton(onClick = { onSelectAll(false) }, enabled = enabled) { Text("Deseleccionar todo") }
			}
		}

		UnloadType.entries.forEach { type ->
			val group = groups[type].orEmpty()
			if (group.isEmpty()) return@forEach
			val open = type !in collapsed
			item("group-${type.name}") {
				Row(
					Modifier.fillMaxWidth().heightIn(min = 48.dp)
						.clickable(role = Role.Button) { collapsed = if (open) collapsed + type else collapsed - type }
						.semantics { heading(); stateDescription = if (open) "Expandido" else "Contraído" },
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(type.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
					Text(group.size.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
					Icon(if (open) MindIcons.ExpandLess else MindIcons.ExpandMore, null, Modifier.padding(start = 8.dp))
				}
			}
			if (open) items(group, key = { "item-${it.id}" }) { item ->
				UnloadCard(
					item, enabled,
					onSelect = { onUpdate(item.copy(selected = it)) },
					onEdit = { editing = item },
					onExcerpt = { excerpt = item.sourceExcerpt },
				)
			}
		}
	}

	editing?.let { item ->
		UnloadEditDialog(
			item = item,
			suggestedTags = review.suggestedTags,
			onDismiss = { editing = null },
			onSave = { updated -> editing = null; onUpdate(updated) },
			onDiscard = { editing = null; onRemove(item.id) },
		)
	}
	excerpt?.let { UnloadReadOnly("Fragmento original", it) { excerpt = null } }
}

@Composable
private fun UnloadCard(
	item: UnloadItem,
	enabled: Boolean,
	onSelect: (Boolean) -> Unit,
	onEdit: () -> Unit,
	onExcerpt: () -> Unit,
) {
	Surface(
		modifier = Modifier.fillMaxWidth(),
		shape = RoundedCornerShape(18.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
	) {
		Column(Modifier.padding(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 4.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Checkbox(
					checked = item.selected, onCheckedChange = onSelect, enabled = enabled,
					modifier = Modifier.semantics { contentDescription = "Seleccionar ${item.title}" },
				)
				Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
			}
			val hint = when {
				item.disposition == UnloadDisposition.LINK -> "Vincular con ${item.target?.title.orEmpty()}"
				item.disposition == UnloadDisposition.APPEND -> "Añadir a ${item.target?.title.orEmpty()}"
				item.relations.any { it.possibleDuplicate } -> "Posible duplicado · ${item.relations.first { it.possibleDuplicate }.title}"
				item.requiresClarification -> "Por aclarar"
				else -> item.dueDate
			}
			hint?.let {
				Text(it, Modifier.padding(start = 12.dp, end = 8.dp), style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
			FlowRow(Modifier.padding(start = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				TextButton(onClick = onEdit, enabled = enabled, modifier = Modifier.semantics {
					contentDescription = "Editar ${item.title}"
				}) { Text("Editar") }
				TextButton(onClick = onExcerpt) { Text("Ver fragmento") }
			}
		}
	}
}

@Composable
private fun UnloadEditDialog(
	item: UnloadItem,
	suggestedTags: List<String>,
	onDismiss: () -> Unit,
	onSave: (UnloadItem) -> Unit,
	onDiscard: () -> Unit,
) {
	var title by remember { mutableStateOf(item.title) }
	var description by remember { mutableStateOf(item.description) }
	var type by remember { mutableStateOf(item.type) }
	var tags by remember { mutableStateOf(item.tags.joinToString(", ")) }
	var priority by remember { mutableStateOf(item.priority) }
	var duration by remember { mutableStateOf(item.durationMinutes?.toString().orEmpty()) }
	var date by remember { mutableStateOf(item.dueDate.orEmpty()) }
	var steps by remember { mutableStateOf(item.subtasks.joinToString("\n")) }
	var target by remember { mutableStateOf(item.targetId) }
	var disposition by remember { mutableStateOf(item.disposition) }

	val isoDate = date.trim().replace(' ', 'T')
	val validDate = isoDate.isEmpty() || MindUnloadDates.valid(isoDate)
	val validDuration = duration.isBlank() || duration.toIntOrNull()?.let { it in 1..1_440 } == true
	val validTarget = disposition == UnloadDisposition.CREATE || item.relations.any { it.id == target }
	val valid = title.isNotBlank() && title.length <= 120 && validDate && validDuration && validTarget

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Editar propuesta") },
		text = {
			Column(
				Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Título") },
					singleLine = true, isError = title.length > 120)
				OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(),
					label = { Text("Descripción") }, minLines = 2)
				UnloadChoice("Tipo", type, UnloadType.entries, { it.label }) { type = it }
				OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(),
					label = { Text("Etiquetas separadas por comas") })
				if (suggestedTags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					suggestedTags.take(8).forEach { tag ->
						AssistChip(
							onClick = { tags = normalizedTags(tags.split(',') + tag).joinToString(", ") },
							label = { Text(tag) },
						)
					}
				}
				UnloadChoice(
					"Prioridad sugerida", priority, listOf(null) + UnloadPriority.entries,
					{ it?.label ?: "Sin prioridad" },
				) { priority = it }
				OutlinedTextField(
					duration, { duration = it }, Modifier.fillMaxWidth(), singleLine = true,
					label = { Text("Duración estimada en minutos") },
					isError = !validDuration, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
				)
				OutlinedTextField(
					date, { date = it }, Modifier.fillMaxWidth(), singleLine = true,
					label = { Text("Fecha y hora opcional") }, isError = !validDate,
					supportingText = { Text("AAAA-MM-DD o AAAA-MM-DD HH:mm. Solo una fecha futura con hora programa un aviso.") },
				)
				OutlinedTextField(steps, { steps = it }, Modifier.fillMaxWidth(),
					label = { Text("Subtareas, una por línea") }, minLines = 2)
				if (item.relations.isNotEmpty()) {
					Text("Coincidencias y relaciones", style = MaterialTheme.typography.titleSmall)
					UnloadChoice(
						"Al guardar", disposition, UnloadDisposition.entries,
						{ mode -> when (mode) {
							UnloadDisposition.CREATE -> "Crear elemento"
							UnloadDisposition.LINK -> "Vincular con existente"
							UnloadDisposition.APPEND -> "Añadir a existente"
						} },
					) { mode ->
						disposition = mode
						if (mode != UnloadDisposition.CREATE && target == null) target = item.relations.first().id
					}
					if (disposition != UnloadDisposition.CREATE) {
						UnloadChoice("Destino", item.relations.firstOrNull { it.id == target },
							item.relations, { it?.title.orEmpty() }) { target = it?.id }
					}
				}
				item.dependency?.let { Text("Depende de: $it", style = MaterialTheme.typography.bodySmall) }
				Text("Fragmento original", style = MaterialTheme.typography.titleSmall)
				Text(item.sourceExcerpt, style = MaterialTheme.typography.bodyMedium)
				TextButton(onClick = onDiscard) { Text("Descartar elemento") }
			}
		},
		confirmButton = {
			TextButton(
				enabled = valid,
				onClick = {
					onSave(item.copy(
						title = title.trim(),
						description = description.trim(),
						type = type,
						tags = normalizedTags(tags.split(',')),
						priority = priority,
						durationMinutes = duration.toIntOrNull(),
						dueDate = isoDate.takeIf { it.isNotEmpty() },
						dateEvidence = item.dateEvidence.takeIf { isoDate == item.dueDate },
						subtasks = steps.lines().map(String::trim).filter(String::isNotEmpty).distinct(),
						disposition = disposition,
						targetId = target.takeUnless { disposition == UnloadDisposition.CREATE },
						requiresClarification = item.requiresClarification && isoDate == item.dueDate.orEmpty(),
					))
				},
			) { Text("Aplicar cambios") }
		},
		dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
	)
}

@Composable
private fun <T> UnloadChoice(
	label: String, current: T, options: List<T>, name: (T) -> String, onChange: (T) -> Unit,
) {
	var open by remember { mutableStateOf(false) }
	Box {
		OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
			Text("$label · ${name(current)}", Modifier.weight(1f))
			Icon(MindIcons.ExpandMore, null)
		}
		DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
			options.forEach { option ->
				DropdownMenuItem(text = { Text(name(option)) }, onClick = { open = false; onChange(option) })
			}
		}
	}
}
