package com.example.cleannotes.presentation.spaces

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteFolder
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.workspace.foldText
import com.example.cleannotes.workspace.isoMillis

internal enum class SearchKind(val label: String) {
	NOTES("Notas"), REMINDERS("Recordatorios"), DOCUMENTS("Documentos"), PROJECTS("Proyectos"),
	SHEETS("Cuentas"), STUDY("Estudio"), FOLDERS("Carpetas"),
}

internal sealed interface SearchTarget {
	data class OpenNote(val note: Note) : SearchTarget
	data class Folder(val id: Int) : SearchTarget
	data class Project(val id: String, val card: String? = null) : SearchTarget
	data class Document(val id: String) : SearchTarget
	data class Sheet(val id: String) : SearchTarget
	data class Notebook(val id: String, val topic: String? = null) : SearchTarget
}

internal class SearchEntry(
	val key: String,
	val kind: SearchKind,
	val title: String,
	val detail: String,
	val at: Long,
	val target: SearchTarget,
	content: () -> String,
) {
	private val foldedTitle by lazy(LazyThreadSafetyMode.NONE) { foldText(title) }
	private val text by lazy(LazyThreadSafetyMode.NONE) { foldText("$title $detail ${content()}") }

	/** Every word must appear; a title that has them all goes first. */
	fun score(words: List<String>): Int = when {
		words.all { it in foldedTitle } -> if (foldedTitle.startsWith(words.first())) 3 else 2
		words.all { it in text } -> 1
		else -> 0
	}
}

/** All there is in the app as one list, the same groups the web searches. */
internal fun searchIndex(notes: List<Note>, folders: List<NoteFolder>, spaces: SpacesState): List<SearchEntry> = buildList {
	val folderNames = folders.associate { it.id to it.name }
	for (note in notes) add(
		SearchEntry(
			"note-${note.id}", if (note.isReminder) SearchKind.REMINDERS else SearchKind.NOTES,
			note.title.ifBlank { "Sin título" },
			listOfNotNull(note.folderId?.let(folderNames::get), DateUtils.shortDate(note.timestamp)).joinToString(" · "),
			note.timestamp, SearchTarget.OpenNote(note),
		) { note.searchableText + " " + note.document.tags.joinToString(" ") }
	)
	for (document in spaces.workspace.documents) add(
		SearchEntry(
			"document-${document.id}", SearchKind.DOCUMENTS, document.name, documentDetail(document),
			isoMillis(maxOf(document.lastOpenedAt.orEmpty(), document.createdAt)) ?: 0,
			SearchTarget.Document(document.id),
		) { document.tags.joinToString(" ") }
	)
	for (project in spaces.workspace.liveProjects) {
		val at = isoMillis(project.updatedAt) ?: 0
		add(
			SearchEntry("project-${project.id}", SearchKind.PROJECTS, project.value.name,
				count(project.value.cards.size, "tarea", "tareas"), at, SearchTarget.Project(project.id)) { project.value.description }
		)
		for (card in project.value.cards) add(
			SearchEntry("card-${project.id}/${card.id}", SearchKind.PROJECTS, card.title, "Tarea de ${project.value.name}",
				0, SearchTarget.Project(project.id, card.id)) { card.description }
		)
	}
	for (sheet in spaces.workspace.liveSheets) add(
		SearchEntry("sheet-${sheet.id}", SearchKind.SHEETS, sheet.value.name, "Hoja de cálculo",
			isoMillis(sheet.updatedAt) ?: 0, SearchTarget.Sheet(sheet.id)) {
			sheet.value.cells.values.filterNot { it.startsWith("=") }.joinToString(" ").take(20_000)
		}
	)
	for (book in spaces.notebooks) {
		add(SearchEntry("study-${book.id}", SearchKind.STUDY, book.name, "Cuaderno de estudio", 0,
			SearchTarget.Notebook(book.id)) { book.objective })
		for (topic in book.topics) add(
			SearchEntry("topic-${topic.id}", SearchKind.STUDY, topic.title, "Tema de ${book.name}", 0,
				SearchTarget.Notebook(book.id, topic.id)) { "" }
		)
	}
	for (folder in folders) add(
		SearchEntry("folder-${folder.id}", SearchKind.FOLDERS, folder.name, "Carpeta", 0, SearchTarget.Folder(folder.id)) { "" }
	)
}

/** With nothing typed, the latest things of each kind chosen; otherwise the matches, best first. */
internal fun search(index: List<SearchEntry>, query: String, kind: SearchKind?): List<SearchEntry> {
	val scope = if (kind == null) index else index.filter { it.kind == kind }
	val words = foldText(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
	if (words.isEmpty()) return scope.filter { it.at > 0 || kind != null }.sortedByDescending { it.at }.take(if (kind == null) 8 else 50)
	return scope.map { it to it.score(words) }.filter { it.second > 0 }
		.sortedWith(compareBy<Pair<SearchEntry, Int>> { it.first.kind }.thenByDescending { it.second }.thenByDescending { it.first.at })
		.map { it.first }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchScreen(
	query: String,
	onQueryChange: (String) -> Unit,
	notes: List<Note>,
	folders: List<NoteFolder>,
	spaces: SpacesState,
	focusRequest: Int,
	bottomSpace: Dp,
	selectedIds: Set<Int>,
	onSelect: (Note) -> Unit,
	onOpen: (SearchTarget) -> Unit,
) {
	var kindName by rememberSaveable { mutableStateOf<String?>(null) }
	val kind = SearchKind.entries.firstOrNull { it.name == kindName }
	val index = remember(notes, folders, spaces) { searchIndex(notes, folders, spaces) }
	val results = remember(index, query, kind) { search(index, query, kind) }
	val requester = remember { FocusRequester() }
	val keyboard = LocalSoftwareKeyboardController.current
	LaunchedEffect(focusRequest) {
		if (focusRequest > 0) {
			requester.requestFocus()
			keyboard?.show()
		}
	}
	val colors = MaterialTheme.colorScheme
	Column(Modifier.fillMaxSize()) {
		SearchField(query, onQueryChange, "Buscar en todo", Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), requester)
		Row(
			Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
				.padding(horizontal = 20.dp, vertical = 12.dp).selectableGroup(),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			ChoiceChip("Todo", kind == null) { kindName = null }
			SearchKind.entries.forEach { ChoiceChip(it.label, kind == it) { kindName = it.name } }
		}
		LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottomSpace)) {
			if (query.isBlank() && results.isNotEmpty()) item(key = "recent") { SectionHeading("Recientes", Modifier.padding(vertical = 8.dp)) }
			if (results.isEmpty()) item(key = "empty") {
				Text(
					if (query.isBlank()) "Todavía no hay nada que buscar." else "Nada coincide con «${query.trim()}».",
					Modifier.padding(vertical = 24.dp), color = colors.onSurfaceVariant,
				)
			}
			itemsIndexed(results, key = { _, entry -> entry.key }) { position, entry ->
				val newGroup = query.isNotBlank() && results.getOrNull(position - 1)?.kind != entry.kind
				if (newGroup) SectionHeading(entry.kind.label, Modifier.padding(top = 12.dp, bottom = 4.dp),
					results.count { it.kind == entry.kind })
				val note = (entry.target as? SearchTarget.OpenNote)?.note
				val selected = note?.id != null && note.id in selectedIds
				Row(
					Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
						.background(if (selected) colors.tertiaryContainer else Color.Transparent)
						.combinedClickable(
							onClick = { onOpen(entry.target) },
							onLongClick = note?.let { { onSelect(it) } },
							onLongClickLabel = note?.let { "Seleccionar nota" },
						)
						.semantics { if (selectedIds.isNotEmpty() && note != null) this.selected = selected }
						.heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(14.dp),
				) {
					EntryIcon(entry.kind)
					Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
						Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
							maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
					if (selected) Icon(MindIcons.CheckCircle, null, Modifier.size(20.dp))
				}
			}
		}
	}
}

@Composable
private fun EntryIcon(kind: SearchKind) {
	val colors = MaterialTheme.colorScheme
	when (kind) {
		SearchKind.DOCUMENTS -> SpaceIcon(Space.DOCUMENTS)
		SearchKind.PROJECTS -> SpaceIcon(Space.PROJECTS)
		SearchKind.SHEETS -> SpaceIcon(Space.SHEETS)
		SearchKind.STUDY -> SpaceIcon(Space.STUDY)
		SearchKind.NOTES -> SpaceIcon(MindIcons.StickyNote2, colors.surfaceContainer, colors.onSurfaceVariant)
		SearchKind.REMINDERS -> SpaceIcon(MindIcons.Notifications, colors.surfaceContainer, colors.onSurfaceVariant)
		SearchKind.FOLDERS -> SpaceIcon(MindIcons.FolderOpen, colors.surfaceContainer, colors.onSurfaceVariant)
	}
}
