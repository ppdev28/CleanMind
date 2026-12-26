package com.example.cleannotes.presentation.spaces

import android.content.Context
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.example.cleannotes.presentation.notebook.SelectionBar
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.ui.theme.labelTones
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

private fun DocumentItem.detail(context: Context, grid: Boolean) = listOfNotNull(
	documentDetail(this),
	// A card has room for two facts and a row for three; pages count as one.
	Formatter.formatShortFileSize(context, size).takeIf { !grid || pageCount == null },
	isoMillis(createdAt)?.takeIf { !grid && pageCount == null }?.let(DateUtils::shortDate),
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

/** How the section was left, which the phone remembers. */
private class FilesView(context: Context) {
	private val prefs = context.getSharedPreferences("files_view", Context.MODE_PRIVATE)
	private var gridState by mutableStateOf(prefs.getBoolean("grid", false))
	private var sortState by mutableStateOf(
		DocumentSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: DocumentSort.RECENT
	)
	var grid: Boolean
		get() = gridState
		set(value) {
			gridState = value
			prefs.edit { putBoolean("grid", value) }
		}
	var sort: DocumentSort
		get() = sortState
		set(value) {
			sortState = value
			prefs.edit { putString("sort", value.name) }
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
	selected: Set<String> = emptySet(),
	onSelect: (DocumentItem) -> Unit = {},
	/** What the filters leave on screen, for selecting all of it. */
	onShown: (List<String>) -> Unit = {},
) {
	val context = LocalContext.current
	var query by rememberSaveable { mutableStateOf("") }
	var favorites by rememberSaveable { mutableStateOf(false) }
	var kind by rememberSaveable { mutableStateOf<DocumentKind?>(null) }
	val view = remember(context) { FilesView(context) }
	val documents = state.workspace.documents
	val shown = remember(documents, query, favorites, kind, view.sort) { filterDocuments(documents, query, favorites, kind, view.sort) }
	val latestShown by rememberUpdatedState(onShown)
	LaunchedEffect(shown) { latestShown(shown.map { it.id }) }
	val selecting = selected.isNotEmpty()
	fun touch(document: DocumentItem) = if (selecting) onSelect(document) else actions.openDocument(document.id)
	LazyVerticalGrid(
		// One grid for both views, so changing it keeps the place and the filters.
		columns = if (view.grid) GridCells.Adaptive(148.dp) else GridCells.Fixed(1),
		contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottomSpace),
		horizontalArrangement = Arrangement.spacedBy(12.dp),
		verticalArrangement = Arrangement.spacedBy(if (view.grid) 12.dp else 0.dp),
	) {
		fun whole(key: String, content: @Composable () -> Unit) =
			item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }
		if (!linked) whole("unlinked") {
			EmptySpace(
				Space.DOCUMENTS, "Tus archivos viven en la web",
				"Vincula el móvil para ver, leer y subir archivos de tu biblioteca.", "Vincular", MindIcons.Link, onSettings,
			)
		}
		if (linked && documents.isEmpty()) whole("empty") {
			EmptySpace(
				Space.DOCUMENTS, "Biblioteca vacía", "Sube PDF, imágenes o cualquier archivo de hasta 64 MB.",
				if (uploading) "Subiendo…" else "Subir archivos", MindIcons.Upload, onUpload, busy = uploading,
			)
		}
		if (documents.isEmpty()) return@LazyVerticalGrid
		whole("tools") {
			Column {
				SearchField(query, { query = it }, "Buscar por nombre o etiqueta", Modifier.padding(horizontal = 8.dp))
				Row(
					Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
						.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp).selectableGroup(),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					ChoiceChip("Todos", !favorites && kind == null) { favorites = false; kind = null }
					ChoiceChip("Favoritos", favorites) { favorites = !favorites }
					DocumentKind.entries.filter { option -> documents.any { it.kind == option } }.forEach { option ->
						ChoiceChip(option.label, kind == option) { kind = if (kind == option) null else option }
					}
				}
				Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
					var sorting by remember { mutableStateOf(false) }
					Text(
						if (uploading) "Subiendo…"
						else count(shown.size, "archivo", "archivos") + " · " + Formatter.formatShortFileSize(context, shown.sumOf { it.size }),
						Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
						style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Box {
						TextButton({ sorting = true }) {
							Text(view.sort.label)
							Icon(MindIcons.ExpandMore, "Cambiar orden", Modifier.padding(start = 4.dp).size(18.dp))
						}
						DropdownMenu(sorting, { sorting = false }) {
							DocumentSort.entries.forEach { MenuItem(it.label) { view.sort = it; sorting = false } }
						}
					}
					DesignIconButton(
						if (view.grid) MindIcons.ViewList else MindIcons.GridView,
						if (view.grid) "Ver como lista" else "Ver en cuadrícula",
					) { view.grid = !view.grid }
				}
			}
		}
		if (shown.isEmpty()) whole("none") {
			Column(Modifier.padding(horizontal = 8.dp, vertical = 16.dp)) {
				Text("Ningún archivo coincide.", color = MaterialTheme.colorScheme.onSurfaceVariant)
				TextButton({ query = ""; favorites = false; kind = null }, contentPadding = PaddingValues(0.dp)) { Text("Quitar filtros") }
			}
		}
		items(shown, key = { it.id }, contentType = { view.grid }) { document ->
			if (view.grid) FileCard(
				document, document.detail(context, view.grid), actions, selecting, document.id in selected,
				onClick = { touch(document) }, onLongClick = { onSelect(document) }, Modifier.animateItem(),
			)
			else FileRow(
				document, document.detail(context, view.grid), actions, selecting, document.id in selected,
				onClick = { touch(document) }, onLongClick = { onSelect(document) }, Modifier.animateItem(),
			)
		}
	}
}

/** The picture of the file, or the icon of its kind while there is none. */
@Composable
private fun FilePicture(document: DocumentItem, actions: SpaceActions, modifier: Modifier, iconSize: Dp) {
	val picture by produceState(actions.loadedThumbnail(document), document.id) {
		if (value == null) value = actions.thumbnail(document)
	}
	val tones = labelTones()
	Box(modifier.background(tones.lilac), contentAlignment = Alignment.Center) {
		picture?.let {
			// The top of a page says more than its middle.
			Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
				alignment = if (document.kind == DocumentKind.PDF) Alignment.TopCenter else Alignment.Center)
		} ?: Icon(document.icon(), null, Modifier.size(iconSize), tint = tones.onLilac)
	}
}

/** Takes the place of the menu while selecting, so nothing around it moves. */
@Composable
private fun FileEnd(document: DocumentItem, actions: SpaceActions, selecting: Boolean, selected: Boolean) =
	Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
		if (selecting) Checkbox(selected, null) else DocumentMenu(document, actions)
	}

@Composable
private fun FileRow(
	document: DocumentItem, detail: String, actions: SpaceActions, selecting: Boolean, selected: Boolean,
	onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
	val colors = MaterialTheme.colorScheme
	SpaceRow(
		document.name, detail, onClick = onClick, onLongClick = onLongClick,
		modifier = modifier.clip(RoundedCornerShape(16.dp))
			.background(if (selected) colors.surfaceContainerHigh else Color.Transparent)
			.semantics { if (selecting) this.selected = selected },
		leading = { FilePicture(document, actions, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), 24.dp) },
		below = if (document.tags.isEmpty()) null else ({ FileTags(document) }),
		trailing = {
			Row(verticalAlignment = Alignment.CenterVertically) {
				if (document.favorite) Icon(MindIcons.StarFilled, "Favorito", Modifier.size(18.dp), tint = colors.tertiary)
				FileEnd(document, actions, selecting, selected)
			}
		},
	)
}

@Composable
private fun FileTags(document: DocumentItem) = Text(
	document.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium,
	color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

@Composable
private fun FileCard(
	document: DocumentItem, detail: String, actions: SpaceActions, selecting: Boolean, selected: Boolean,
	onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier.semantics { if (selecting) this.selected = selected },
		shape = RoundedCornerShape(16.dp),
		color = if (selected) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.surfaceVariant),
	) {
		Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Seleccionar")) {
			Box {
				FilePicture(document, actions, Modifier.fillMaxWidth().aspectRatio(1.35f), 36.dp)
				if (document.favorite) Icon(
					MindIcons.StarFilled, "Favorito",
					Modifier.align(Alignment.TopEnd).padding(8.dp).background(colors.surface, CircleShape).padding(5.dp).size(16.dp),
					tint = colors.tertiary,
				)
			}
			Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
				Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
					Text(document.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
					Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
						maxLines = 1, overflow = TextOverflow.Ellipsis)
				}
				FileEnd(document, actions, selecting, selected)
			}
		}
	}
}

/** What can be done with several files at once. */
@Composable
internal fun FileSelectionBar(
	files: List<DocumentItem>, actions: SpaceActions, onClose: () -> Unit, onSelectAll: () -> Unit,
) {
	var deleting by rememberSaveable { mutableStateOf(false) }
	val favorite = files.any { !it.favorite }
	SelectionBar(files.size, true, onClose) {
		DesignIconButton(MindIcons.CheckBox, "Seleccionar visibles", onClick = onSelectAll)
		DesignIconButton(if (favorite) MindIcons.Star else MindIcons.StarFilled,
			if (favorite) "Marcar como favoritos" else "Quitar de favoritos") { actions.favorite(files, favorite); onClose() }
		DesignIconButton(MindIcons.Share, "Compartir seleccionados") { actions.shareDocuments(files); onClose() }
		DesignIconButton(MindIcons.Delete, "Eliminar seleccionados") { deleting = true }
	}
	if (deleting) ConfirmDelete(
		"Eliminar ${count(files.size, "archivo", "archivos")}",
		"Se eliminarán de la biblioteca, también en la web, con sus notas de lectura. No se puede deshacer.",
		{ deleting = false },
	) { actions.deleteDocuments(files); onClose() }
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
		MenuItem(if (document.favorite) "Quitar de favoritos" else "Marcar como favorito",
			if (document.favorite) MindIcons.StarFilled else MindIcons.Star) { close(); actions.favorite(document) }
		more(close)
		MenuItem("Nombre y etiquetas", MindIcons.EditNote) { close(); editing = true }
		MenuItem("Compartir", MindIcons.Share) { close(); actions.shareDocument(document) }
		MenuItem("Guardar en el móvil", MindIcons.FileDownload) { close(); save.launch(document.name) }
		MenuItem("Eliminar", MindIcons.Delete) { close(); deleting = true }
	}
	if (editing) DocumentDialog(document, { editing = false }) { name, tags -> editing = false; actions.editDocument(document, name, tags) }
	if (deleting) ConfirmDelete(
		"Eliminar archivo",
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
