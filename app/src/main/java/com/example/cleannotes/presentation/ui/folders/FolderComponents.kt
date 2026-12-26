package com.example.cleannotes.presentation.ui.folders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import com.example.cleannotes.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteFolder
import com.example.cleannotes.presentation.notebook.FolderOperation
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons

@Composable
fun FolderHeader(onManage: () -> Unit) {
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
			Text("Carpetas", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
			Text(
				"Filtra tus notas por espacio",
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
		}
		IconButton(onClick = onManage) { Icon(MindIcons.CreateNewFolder, "Gestionar carpetas") }
	}
}

@Composable
fun FolderFilters(
	folders: List<NoteFolder>,
	total: Int,
	counts: Map<Int?, Int>,
	selectedId: Int?,
	onSelect: (Int?) -> Unit,
) {
	FlowRow(
		Modifier.fillMaxWidth().selectableGroup(),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		FolderChip("Todas", total, selectedId == null, { onSelect(null) }, "Todas las notas")
		folders.forEach { folder ->
			FolderChip(folder.name, counts[folder.id] ?: 0, selectedId == folder.id, { onSelect(folder.id) }, folder = true)
		}
		FolderChip("Sin carpeta", counts[null] ?: 0, selectedId == 0, { onSelect(0) })
	}
}

@Composable
private fun FolderChip(name: String, count: Int, selected: Boolean, onClick: () -> Unit, label: String = name, folder: Boolean = false) {
	val colors = MaterialTheme.colorScheme
	FilterChip(
		selected = selected,
		onClick = onClick,
		modifier = Modifier.semantics { contentDescription = "Abrir carpeta $label" },
		label = { Text("$name  $count", style = MaterialTheme.typography.bodyMedium) },
		leadingIcon = if (folder) ({ Icon(RoundedIcons.Folder, null, Modifier.size(18.dp)) }) else null,
		shape = CircleShape,
		colors = FilterChipDefaults.filterChipColors(
			containerColor = colors.surface,
			labelColor = colors.onSurfaceVariant,
			selectedContainerColor = colors.onSurface,
			iconColor = colors.onSurfaceVariant,
			selectedLabelColor = colors.surface,
			selectedLeadingIconColor = colors.surface,
		),
		border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.surfaceVariant),
	)
}

@Composable
fun FolderSection(name: String, count: Int, filter: String, onFilter: (String) -> Unit) {
	var expanded by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
		HorizontalDivider(color = colors.surfaceVariant)
		Row(
			Modifier.fillMaxWidth().padding(bottom = 6.dp),
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Surface(shape = RoundedCornerShape(8.dp), color = colors.surfaceContainerLow,
				border = BorderStroke(1.dp, colors.surfaceVariant)) {
				Icon(MindIcons.FolderOpen, null, Modifier.padding(7.dp).size(18.dp))
			}
			Text(if (filter == "Todas") name else "$name · $filter", Modifier.weight(1f).semantics { heading() },
				style = MaterialTheme.typography.titleMedium)
			Box {
				TextButton(
					onClick = { expanded = true },
					modifier = Modifier.semantics { contentDescription = "Filtrar notas" },
					colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
				) {
					Text(pluralStringResource(R.plurals.notebook_note_count, count, count),
						style = MaterialTheme.typography.bodySmall)
					Icon(MindIcons.ExpandMore, null, Modifier.size(16.dp))
				}
				DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
					listOf("Todas", "Fijadas", "Con imágenes").forEach { label ->
						DropdownMenuItem(
							text = { Text(label) },
							trailingIcon = { if (label == filter) Icon(MindIcons.Check, "Filtro activo") },
							onClick = { onFilter(label); expanded = false },
						)
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderManager(
	folders: List<NoteFolder>,
	operation: FolderOperation,
	onSave: (Int?, String) -> Unit,
	onDelete: (Int) -> Unit,
	onClearError: () -> Unit,
	onDismiss: () -> Unit,
) {
	var creating by rememberSaveable { mutableStateOf(false) }
	var editingId by rememberSaveable { mutableStateOf<Int?>(null) }
	val editing = folders.firstOrNull { it.id == editingId }
	var deletingId by rememberSaveable { mutableStateOf<Int?>(null) }
	val deleting = folders.firstOrNull { it.id == deletingId }
	var name by rememberSaveable { mutableStateOf("") }
	var lastRevision by rememberSaveable { mutableIntStateOf(operation.revision) }
	LaunchedEffect(operation.revision) {
		if (operation.revision != lastRevision) {
			creating = false
			editingId = null
			deletingId = null
			lastRevision = operation.revision
		}
	}
	if (creating || editing != null) {
		AlertDialog(
			onDismissRequest = {
				if (!operation.busy) {
					creating = false
					editingId = null
					onClearError()
				}
			},
			title = { Text(if (creating) "Nueva carpeta" else "Renombrar carpeta") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(
						name,
						{
							name = it
							onClearError()
						},
						label = { Text("Nombre de la carpeta") },
						singleLine = true,
						enabled = !operation.busy,
						isError = operation.error != null,
						supportingText = { Text("${name.length}/40") },
					)
					operation.error?.let {
						Text(
							it,
							color = MaterialTheme.colorScheme.error,
							style = MaterialTheme.typography.bodySmall,
						)
					}
				}
			},
			confirmButton = {
				TextButton(
					onClick = { onSave(editing?.id, name) },
					enabled = !operation.busy && name.isNotBlank() && name.length <= 40,
				) {
					Text(if (operation.busy) "Guardando…" else "Guardar")
				}
			},
			dismissButton = {
				TextButton(
					onClick = {
						creating = false
						editingId = null
						onClearError()
					},
					enabled = !operation.busy,
				) {
					Text("Cancelar")
				}
			},
		)
	}
	deleting?.let { folder ->
		AlertDialog(
			onDismissRequest = {
				if (!operation.busy) {
					deletingId = null
					onClearError()
				}
			},
			title = { Text("¿Eliminar ${folder.name}?") },
			text = {
				Column {
					Text("Tus notas se conservarán en Sin carpeta.")
					operation.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
				}
			},
			confirmButton = {
				TextButton(onClick = { onDelete(folder.id) }, enabled = !operation.busy) {
					Text("Eliminar carpeta", color = MaterialTheme.colorScheme.error)
				}
			},
			dismissButton = {
				TextButton(
					onClick = {
						deletingId = null
						onClearError()
					},
					enabled = !operation.busy,
				) {
					Text("Cancelar")
				}
			},
		)
	}
	AppBottomSheet(
		onDismissRequest = { if (!operation.busy) onDismiss() },
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		Column(
			Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("Tus carpetas", style = MaterialTheme.typography.titleLarge)
			Text(
				"Un lugar para cada tema.",
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
			OutlinedButton(
				onClick = {
					name = ""
					creating = true
					onClearError()
				},
				enabled = !operation.busy,
				modifier = Modifier.fillMaxWidth(),
			) {
				Icon(MindIcons.CreateNewFolder, null)
				Spacer(Modifier.width(8.dp))
				Text("Nueva carpeta")
			}
			if (folders.isEmpty())
				Text(
					"Crea tu primera carpeta y agrupa las notas que quieras.",
					style = MaterialTheme.typography.bodyMedium,
				)
			LazyColumn(Modifier.heightIn(max = 400.dp)) {
				items(folders, key = { it.id }) { folder ->
					ListItem(
						modifier = Modifier.animateItem(),
						headlineContent = {
							Text(folder.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
						},
						leadingContent = { Icon(MindIcons.FolderOpen, null) },
						trailingContent = {
							Row {
								IconButton(
									onClick = {
										editingId = folder.id
										name = folder.name
										onClearError()
									},
									enabled = !operation.busy,
								) {
									Icon(MindIcons.EditNote, "Renombrar ${folder.name}")
								}
								IconButton(
									onClick = {
										deletingId = folder.id
										onClearError()
									},
									enabled = !operation.busy,
								) {
									Icon(MindIcons.Delete, "Eliminar ${folder.name}")
								}
							}
						},
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveNoteSheet(
	note: Note,
	folders: List<NoteFolder>,
	operation: FolderOperation,
	onMove: (Int?) -> Unit,
	onManage: () -> Unit,
	onDismiss: () -> Unit,
) {
	val initialRevision = remember { operation.revision }
	LaunchedEffect(operation.revision) { if (operation.revision != initialRevision) onDismiss() }
	AppBottomSheet(
		onDismissRequest = { if (!operation.busy) onDismiss() },
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		Column(
			Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("Mover a carpeta", style = MaterialTheme.typography.titleLarge)
			Text(
				note.title,
				style = MaterialTheme.typography.bodyMedium,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)
			operation.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
			LazyColumn(Modifier.heightIn(max = 400.dp)) {
				item {
					FolderDestination("Sin carpeta", note.folderId == null, !operation.busy) {
						if (note.folderId == null) onDismiss() else onMove(null)
					}
				}
				items(folders, key = { it.id }) { folder ->
					FolderDestination(folder.name, note.folderId == folder.id, !operation.busy) {
						if (note.folderId == folder.id) onDismiss() else onMove(folder.id)
					}
				}
			}
			TextButton(onClick = onManage, enabled = !operation.busy) {
				Icon(MindIcons.CreateNewFolder, null)
				Spacer(Modifier.width(8.dp))
				Text("Gestionar carpetas")
			}
		}
	}
}

@Composable
private fun FolderDestination(
	name: String,
	selected: Boolean,
	enabled: Boolean,
	onClick: () -> Unit,
) {
	TextButton(
		onClick = onClick,
		enabled = enabled,
		modifier =
			Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics {
				contentDescription = "Mover a $name"
			},
	) {
		Icon(MindIcons.FolderOpen, null)
		Text(name, Modifier.weight(1f).padding(horizontal = 12.dp))
		if (selected) Icon(MindIcons.Check, "Carpeta actual")
	}
}
