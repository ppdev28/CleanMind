package com.example.cleannotes.presentation.spaces

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.GroupDivider
import com.example.cleannotes.presentation.ui.design.GroupEmpty
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.workspace.DocumentItem
import com.example.cleannotes.workspace.DocumentKind
import com.example.cleannotes.workspace.Project
import com.example.cleannotes.workspace.Sheet
import com.example.cleannotes.workspace.isoMillis

/** What the lists and the hub can do. Everything is optional so previews and tests stay small. */
interface SpaceActions {
	fun openProject(id: String, cardId: String? = null) {}
	fun openSheet(id: String) {}
	fun openDocument(id: String) {}
	fun openNotebook(id: String, topicId: String? = null) {}
	fun createProject(name: String, description: String) {}
	fun updateProject(id: String, transform: (Project) -> Project) {}
	fun deleteProject(id: String) {}
	fun createSheet(sheet: Sheet) {}
	fun updateSheet(id: String, transform: (Sheet) -> Sheet) {}
	fun deleteSheet(id: String) {}
	fun importSheet(uri: Uri) {}
	fun favorite(document: DocumentItem) {}
	fun editDocument(document: DocumentItem, name: String, tags: List<String>) {}
	fun deleteDocument(document: DocumentItem) {}
	fun shareDocument(document: DocumentItem) {}
	fun saveDocument(document: DocumentItem, target: Uri) {}
	fun favorite(documents: List<DocumentItem>, favorite: Boolean) {}
	fun shareDocuments(documents: List<DocumentItem>) {}
	fun deleteDocuments(documents: List<DocumentItem>) {}
	/** A small picture of the file that is already at hand. */
	fun loadedThumbnail(document: DocumentItem): Bitmap? = null
	/** The same picture, made or fetched if needed; null when there is none. */
	suspend fun thumbnail(document: DocumentItem): Bitmap? = null
}

object NoSpaceActions : SpaceActions

internal fun count(number: Int, one: String, many: String) = "$number ${if (number == 1) one else many}"

internal data class RecentItem(
	val space: Space,
	val id: String,
	val title: String,
	val at: Long,
	val document: DocumentItem? = null,
)

/** The latest things touched in any space, newest first. */
internal fun recentItems(state: SpacesState, limit: Int = 5): List<RecentItem> = (
	state.workspace.documents.map {
		RecentItem(Space.DOCUMENTS, it.id, it.name, isoMillis(maxOf(it.lastOpenedAt.orEmpty(), it.createdAt)) ?: 0, it)
	} + state.workspace.liveProjects.map { RecentItem(Space.PROJECTS, it.id, it.value.name, isoMillis(it.updatedAt) ?: 0) } +
		state.workspace.liveSheets.map { RecentItem(Space.SHEETS, it.id, it.value.name, isoMillis(it.updatedAt) ?: 0) }
	).sortedByDescending { it.at }.take(limit)

internal fun DocumentItem.icon() = when (kind) {
	DocumentKind.PDF -> MindIcons.PictureAsPdf
	DocumentKind.IMAGE -> MindIcons.Image
	DocumentKind.TEXT -> MindIcons.Notes
	DocumentKind.OTHER -> MindIcons.InsertDriveFile
}

/** Everything that is not a loose note, one tap away, with where each space stands. */
@Composable
fun SpacesScreen(
	state: SpacesState,
	linked: Boolean,
	bottomSpace: Dp,
	actions: SpaceActions,
	onOpen: (space: String) -> Unit,
	onSettings: () -> Unit,
) {
	val workspace = state.workspace
	val recent = remember(state) { recentItems(state) }
	val today = remember { DateUtils.dayKey(System.currentTimeMillis()) }
	val summaries = remember(state, linked) {
		val due = workspace.liveProjects.sumOf { (_, project) ->
			project.cards.count { it.dueDate.isNotEmpty() && it.dueDate <= today && !project.isDone(it) }
		}
		val topics = state.notebooks.sumOf { it.topics.size }
		val reviewed = state.notebooks.sumOf { it.reviewedCount }
		mapOf(
			Space.DOCUMENTS to when {
				!linked && workspace.documents.isEmpty() -> "Vincula la web"
				workspace.documents.isEmpty() -> "Sin archivos"
				else -> count(workspace.documents.size, "archivo", "archivos")
			},
			Space.PROJECTS to when {
				workspace.liveProjects.isEmpty() -> "Crea un tablero"
				due > 0 -> count(due, "tarea vence", "tareas vencen")
				else -> count(workspace.liveProjects.size, "tablero", "tableros")
			},
			Space.SHEETS to if (workspace.liveSheets.isEmpty()) "Deudas, gastos…"
			else count(workspace.liveSheets.size, "hoja", "hojas"),
			Space.STUDY to when {
				state.notebooks.isEmpty() -> "Crea un cuaderno"
				topics == 0 -> count(state.notebooks.size, "cuaderno", "cuadernos")
				else -> "$reviewed de $topics temas"
			},
		)
	}
	LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomSpace)) {
		item(key = "spaces") {
			// Two by two, or one under another when large text needs the whole line.
			val columns = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2
			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
				Space.entries.chunked(columns).forEach { row ->
					Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						row.forEach { space ->
							SpaceCard(space, summaries.getValue(space), Modifier.weight(1f).fillMaxHeight()) { onOpen(space.name) }
						}
					}
				}
			}
		}
		item(key = "recent-title") { SectionHeading("Seguir por aquí", Modifier.padding(top = 28.dp)) }
		item(key = "recent") {
			DesignGroup(Modifier.padding(top = 12.dp)) {
				if (recent.isEmpty()) GroupEmpty("Aquí verás lo último que abras o edites en tus espacios.")
				recent.forEachIndexed { index, item ->
					if (index > 0) GroupDivider()
					SpaceRow(
						item.title,
						"${item.space.title} · ${DateUtils.recent(item.at)}",
						onClick = {
							when (item.space) {
								Space.DOCUMENTS -> actions.openDocument(item.id)
								Space.PROJECTS -> actions.openProject(item.id)
								Space.SHEETS -> actions.openSheet(item.id)
								Space.STUDY -> actions.openNotebook(item.id)
							}
						},
						leading = { SpaceIcon(item.space, icon = item.document?.icon() ?: item.space.icon) },
					)
				}
			}
		}
		if (!linked) item(key = "link") {
			DesignGroup(Modifier.padding(top = 16.dp)) {
				SpaceRow(
					"Vincular con la web",
					"Lleva tus proyectos y cuentas al ordenador, y sus archivos al móvil.",
					onClick = onSettings,
					trailing = { Spacer(Modifier.width(10.dp)) },
					leading = {
						val colors = MaterialTheme.colorScheme
						SpaceIcon(MindIcons.Link, colors.surfaceContainerHigh, colors.onSurface)
					},
				)
			}
		}
	}
}

@Composable
private fun SpaceCard(space: Space, summary: String, modifier: Modifier, onClick: () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "${space.title}, $summary" },
		shape = RoundedCornerShape(20.dp),
		color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
	) {
		Column(
			Modifier.padding(16.dp).clearAndSetSemantics {},
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			SpaceIcon(space)
			Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text(space.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
					maxLines = 1, overflow = TextOverflow.Ellipsis)
				Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
					maxLines = 2, overflow = TextOverflow.Ellipsis)
			}
		}
	}
}
