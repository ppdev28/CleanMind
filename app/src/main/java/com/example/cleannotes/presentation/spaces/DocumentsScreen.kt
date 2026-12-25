package com.example.cleannotes.presentation.spaces

import android.content.Context
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.workspace.DocumentItem
import com.example.cleannotes.workspace.DocumentKind
import com.example.cleannotes.workspace.clip
import com.example.cleannotes.workspace.foldText
import com.example.cleannotes.workspace.isoMillis

internal enum class DocumentSort(val label: String) { RECENT("Recientes"), NAME("Nombre"), SIZE("Tamaño") }

/** What the file is and how far it was read, without its size, which needs a context. */
internal fun documentDetail(document: DocumentItem): String = listOfNotNull(
	document.extension.uppercase().ifEmpty { null } ?: document.kind.label,
	document.pageCount?.let { pages ->
		val page = document.reading?.page
		if (page != null && page > 1) "pág. $page de $pages" else count(pages, "página", "páginas")
	},
).joinToString(" · ")

private fun DocumentItem.detail(context: Context) = listOfNotNull(
	documentDetail(this), Formatter.formatShortFileSize(context, size),
	// Pages already fill the line.
	isoMillis(createdAt)?.takeIf { pageCount == null }?.let(DateUtils::shortDate),
).joinToString(" · ")

internal fun filterDocuments(
	documents: List<DocumentItem>, query: String, favorites: Boolean, kind: DocumentKind?, sort: DocumentSort,
): List<DocumentItem> {
	val words = foldText(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
	val matches = documents.filter { item ->
		(!favorites || item.favorite) && (kind == null || item.kind == kind) &&
			(words.isEmpty() || foldText(item.name + " " + item.tags.joinToString(" ")).let { text -> words.all { it in text } })
	}
	return when (sort) {
		DocumentSort.RECENT -> matches.sortedByDescending { maxOf(it.lastOpenedAt.orEmpty(), it.createdAt) }
		DocumentSort.NAME -> matches.sortedBy { foldText(it.name) }
		DocumentSort.SIZE -> matches.sortedByDescending { it.size }
	}
}

@Composable
fun DocumentsScreen(
	state: SpacesState,
	linked: Boolean,
	bottomSpace: Dp,
	actions: SpaceActions,
	uploading: Boolean,
	onUpload: () -> Unit,
	onSettings: () -> Unit,
) {
	val context = LocalContext.current
	var query by rememberSaveable { mutableStateOf("") }
	var favorites by rememberSaveable { mutableStateOf(false) }
	var kind by rememberSaveable { mutableStateOf<DocumentKind?>(null) }
	var sort by rememberSaveable { mutableStateOf(DocumentSort.RECENT) }
	val documents = state.workspace.documents
	val shown = remember(documents, query, favorites, kind, sort) { filterDocuments(documents, query, favorites, kind, sort) }
	LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = bottomSpace)) {
		if (!linked) item(key = "unlinked") {
			EmptySpace(
				Space.DOCUMENTS, "Tus documentos viven en la web",
				"Vincula el móvil para ver, leer y subir archivos de tu biblioteca.", "Vincular", MindIcons.Link, onSettings,
			)
		}
		if (linked && documents.isEmpty()) item(key = "empty") {
			EmptySpace(
				Space.DOCUMENTS, "Biblioteca vacía", "Sube PDF, imágenes o cualquier archivo de hasta 64 MB.",
				if (uploading) "Subiendo…" else "Subir archivos", MindIcons.Upload, onUpload, busy = uploading,
			)
		}
		if (documents.isNotEmpty()) {
			item(key = "tools") {
				Column {
					SearchField(query, { query = it }, "Buscar por nombre o etiqueta", Modifier.padding(horizontal = 20.dp))
					Row(
						Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
							.padding(horizontal = 20.dp, vertical = 12.dp).selectableGroup(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						ChoiceChip("Todos", !favorites && kind == null) { favorites = false; kind = null }
						ChoiceChip("Favoritos", favorites) { favorites = !favorites }
						DocumentKind.entries.filter { option -> documents.any { it.kind == option } }.forEach { option ->
							ChoiceChip(option.label, kind == option) { kind = if (kind == option) null else option }
						}
					}
					Row(
						Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						var sorting by remember { mutableStateOf(false) }
						Text(count(shown.size, "archivo", "archivos"), Modifier.weight(1f),
							style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
						Box {
							TextButton({ sorting = true }) {
								Text(sort.label)
								Icon(MindIcons.ExpandMore, "Cambiar orden", Modifier.padding(start = 4.dp).size(18.dp))
							}
							DropdownMenu(sorting, { sorting = false }) {
								DocumentSort.entries.forEach { MenuItem(it.label) { sort = it; sorting = false } }
							}
						}
					}
				}
			}
			if (shown.isEmpty()) item(key = "none") {
				Text("Ningún archivo coincide.", Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
					color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
			itemsIndexed(shown, key = { _, item -> item.id }) { index, document ->
				Column(Modifier.animateItem().padding(horizontal = 8.dp)) {
					if (index > 0) GroupDivider()
					SpaceRow(
						document.name, document.detail(context),
						onClick = { actions.openDocument(document.id) },
						leading = { SpaceIcon(Space.DOCUMENTS, icon = document.icon()) },
						below = if (document.tags.isEmpty()) null else ({
							Text(document.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium,
								color = MaterialTheme.colorScheme.tertiary, maxLines = 1)
						}),
						trailing = {
							Row {
								DesignIconButton(
									if (document.favorite) MindIcons.StarFilled else MindIcons.Star,
									if (document.favorite) "Quitar de favoritos ${document.name}" else "Marcar como favorito ${document.name}",
								) { actions.favorite(document) }
								DocumentMenu(document, actions)
							}
						},
					)
				}
			}
		}
	}
}

/** Everything that can be done with a file, the same in the list and in the reader. */
@Composable
internal fun DocumentMenu(document: DocumentItem, actions: SpaceActions, onDeleted: () -> Unit = {}, more: @Composable (() -> Unit) -> Unit = {}) {
	var editing by rememberSaveable { mutableStateOf(false) }
	var deleting by rememberSaveable { mutableStateOf(false) }
	val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(document.mimeType)) { target ->
		target?.let { actions.saveDocument(document, it) }
	}
	SpaceMenu("Acciones de ${document.name}") { close ->
		more(close)
		MenuItem("Nombre y etiquetas", MindIcons.EditNote) { close(); editing = true }
		MenuItem("Compartir", MindIcons.Share) { close(); actions.shareDocument(document) }
		MenuItem("Guardar en el móvil", MindIcons.FileDownload) { close(); save.launch(document.name) }
		MenuItem("Eliminar", MindIcons.Delete) { close(); deleting = true }
	}
	if (editing) DocumentDialog(document, { editing = false }) { name, tags -> editing = false; actions.editDocument(document, name, tags) }
	if (deleting) ConfirmDelete(
		"Eliminar documento",
		"«${document.name}» se eliminará de la biblioteca, también en la web, con sus notas de lectura. No se puede deshacer.",
		{ deleting = false },
	) { actions.deleteDocument(document); onDeleted() }
}

@Composable
private fun DocumentDialog(document: DocumentItem, onDismiss: () -> Unit, onSave: (String, List<String>) -> Unit) {
	var name by rememberSaveable { mutableStateOf(document.name) }
	var tags by rememberSaveable { mutableStateOf(document.tags.joinToString(", ")) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Nombre y etiquetas") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				OutlinedTextField(name, { name = it.clip(240) }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
				OutlinedTextField(tags, { tags = it }, label = { Text("Etiquetas") },
					supportingText = { Text("Separadas por comas") }, modifier = Modifier.fillMaxWidth())
			}
		},
		confirmButton = {
			TextButton({
				onSave(name.trim(), tags.split(',').map { it.trim().removePrefix("#").clip(35) }.filter { it.isNotEmpty() }.distinct().take(24))
			}, enabled = name.isNotBlank()) { Text("Guardar") }
		},
		dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
	)
}

/** What a space is for and how to start, while there is nothing in it. */
@Composable
internal fun EmptySpace(
	space: Space, title: String, text: String, action: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
	onAction: () -> Unit, busy: Boolean = false,
) {
	Column(
		Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		SpaceIcon(space, Modifier.padding(bottom = 4.dp))
		Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
		Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = androidx.compose.ui.text.style.TextAlign.Center)
		PillAction(action, icon, onAction, Modifier.padding(top = 8.dp), enabled = !busy, primary = true, busy = busy)
	}
}
