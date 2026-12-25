package com.example.cleannotes.workspace

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BoardColor {
	@SerialName("slate") SLATE,
	@SerialName("blue") BLUE,
	@SerialName("purple") PURPLE,
	@SerialName("green") GREEN,
	@SerialName("orange") ORANGE,
}

@Serializable
enum class CardPriority(val label: String) {
	@SerialName("none") NONE("Sin prioridad"),
	@SerialName("low") LOW("Baja"),
	@SerialName("medium") MEDIUM("Media"),
	@SerialName("high") HIGH("Alta"),
}

@Serializable
data class BoardColumn(
	val id: String,
	val name: String,
	val color: BoardColor = BoardColor.SLATE,
	val completed: Boolean = false,
)

@Serializable
data class BoardCard(
	val id: String,
	val columnId: String,
	val title: String,
	val description: String = "",
	val priority: CardPriority = CardPriority.NONE,
	/** `yyyy-MM-dd`, or empty. */
	val dueDate: String = "",
	/** The note's id on the web, the only one both sides share. */
	val noteId: Int? = null,
	val noteBlockId: String? = null,
)

@Serializable
data class Project(
	val name: String,
	val description: String = "",
	val columns: List<BoardColumn> = defaultColumns,
	val cards: List<BoardCard> = emptyList(),
) {
	private val completedColumns get() = columns.filter { it.completed }.mapTo(HashSet()) { it.id }
	val doneCount: Int get() = completedColumns.let { done -> cards.count { it.columnId in done } }

	fun isDone(card: BoardCard) = columns.any { it.id == card.columnId && it.completed }

	fun cardsIn(columnId: String) = cards.filter { it.columnId == columnId }

	/** Adds or replaces. The column may have gone from the web while the card was being edited. */
	fun withCard(card: BoardCard): Project {
		val safe = if (columns.any { it.id == card.columnId }) card else card.copy(columnId = columns.first().id)
		return if (cards.any { it.id == card.id }) copy(cards = cards.map { if (it.id == card.id) safe else it })
		else copy(cards = cards + safe)
	}

	fun withoutCard(id: String) = copy(cards = cards.filterNot { it.id == id })

	/** Puts the card at the end of [columnId], where the web also leaves a card that changes column. */
	fun moveCard(id: String, columnId: String): Project {
		val card = cards.firstOrNull { it.id == id } ?: return this
		if (card.columnId == columnId || columns.none { it.id == columnId }) return this
		return copy(cards = cards - card + card.copy(columnId = columnId))
	}

	/** Swaps the card with its neighbour in the same column. */
	fun shiftCard(id: String, step: Int): Project {
		val card = cards.firstOrNull { it.id == id } ?: return this
		val column = cardsIn(card.columnId)
		val other = column.getOrNull(column.indexOf(card) + step) ?: return this
		return copy(cards = cards.map { if (it === card) other else if (it === other) card else it })
	}

	/** To the first completed column, or back to the first one that is not. */
	fun toggleDone(id: String): Project {
		val card = cards.firstOrNull { it.id == id } ?: return this
		val target = columns.firstOrNull { it.completed != isDone(card) } ?: return this
		return moveCard(id, target.id)
	}

	/** Cards of a deleted column go to the one before it, or to the next when it was the first. */
	fun withoutColumn(id: String): Project {
		val index = columns.indexOfFirst { it.id == id }
		if (index < 0 || columns.size == 1) return this
		val target = columns[if (index == 0) 1 else index - 1].id
		return copy(
			columns = columns.filterNot { it.id == id },
			cards = cards.map { if (it.columnId == id) it.copy(columnId = target) else it },
		)
	}

	companion object {
		val defaultColumns = listOf(
			BoardColumn("todo", "Pendiente", BoardColor.SLATE),
			BoardColumn("progress", "En curso", BoardColor.BLUE),
			BoardColumn("review", "En revisión", BoardColor.PURPLE),
			BoardColumn("done", "Hecho", BoardColor.GREEN, completed = true),
		)
	}
}

object ProjectLimits {
	const val PROJECTS = 100
	const val COLUMNS = 12
	const val CARDS = 500
	const val NAME = 120
	const val DESCRIPTION = 2000
	const val COLUMN_NAME = 50
	const val CARD_TITLE = 300
	const val CARD_DESCRIPTION = 10000
}

/** Where reading stopped, kept as the web wrote it so a page saved here respects its other choices. */
@Serializable
data class DocumentReading(
	val page: Int = 1,
	val position: Double = 0.0,
	val zoom: Double = 1.0,
	val rotation: Int = 0,
	val fit: String = "width",
	val view: String = "continuous",
)

@Serializable
data class DocumentItem(
	val id: String,
	val name: String,
	val mimeType: String,
	val size: Long,
	val pageCount: Int? = null,
	val tags: List<String> = emptyList(),
	val favorite: Boolean = false,
	val createdAt: String = "",
	val updatedAt: String = "",
	val lastOpenedAt: String? = null,
	val reading: DocumentReading? = null,
	val annotationCount: Int = 0,
	val relatedNoteIds: List<Int> = emptyList(),
) {
	val extension: String get() = name.substringAfterLast('.', "").takeIf { it.length in 1..8 }?.lowercase().orEmpty()
	val kind: DocumentKind
		get() = when {
			mimeType == "application/pdf" -> DocumentKind.PDF
			mimeType.startsWith("image/") -> DocumentKind.IMAGE
			mimeType.startsWith("text/") -> DocumentKind.TEXT
			else -> DocumentKind.OTHER
		}
}

enum class DocumentKind(val label: String) { PDF("PDF"), IMAGE("Imágenes"), TEXT("Texto"), OTHER("Otros") }

/** Fractions of the page, so they hold at any size. */
@Serializable
data class PageArea(val x: Double, val y: Double, val width: Double, val height: Double)

@Serializable
data class DocumentAnnotation(
	val id: String,
	/** `text`, `highlight`, `page`, `note` or `bookmark`. */
	val type: String,
	val page: Int,
	val rectangles: List<PageArea> = emptyList(),
	val selectedText: String = "",
	val comment: String = "",
	val color: String = "sand",
	val noteId: Int? = null,
)

/**
 * A board or a sheet with what the web last had of it. [synced] is null until the web has it;
 * [deleted] stays until the web knows.
 */
@Serializable
data class Tracked<T>(
	val id: String,
	val value: T,
	val synced: T? = null,
	val revision: Long = 0,
	val createdAt: String,
	val updatedAt: String,
	val deleted: Boolean = false,
) {
	val dirty: Boolean get() = deleted || value != synced
}

@Serializable
data class Workspace(
	/** The web library these revisions belong to. */
	val scope: String? = null,
	/** What the web last answered with; null asks again which library it is before sending anything. */
	val etag: String? = null,
	val projects: List<Tracked<Project>> = emptyList(),
	val sheets: List<Tracked<Sheet>> = emptyList(),
	val documents: List<DocumentItem> = emptyList(),
) {
	val liveProjects: List<Tracked<Project>>
		get() = projects.filterNot { it.deleted }.sortedByDescending { it.updatedAt }
	val liveSheets: List<Tracked<Sheet>>
		get() = sheets.filterNot { it.deleted }.sortedByDescending { it.updatedAt }

	fun project(id: String) = projects.firstOrNull { it.id == id && !it.deleted }

	fun sheet(id: String) = sheets.firstOrNull { it.id == id && !it.deleted }
}

fun newId(): String = UUID.randomUUID().toString()

/** Cuts to [limit] without leaving half of an emoji, which the web would reject. */
fun String.clip(limit: Int): String {
	val cut = take(limit)
	return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
}

private fun isoFormat() =
	SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }

/** Dates as the web writes them, which sort as text. */
fun isoNow(now: Long = System.currentTimeMillis()): String = isoFormat().format(Date(now))

fun isoMillis(value: String?): Long? = value?.let { runCatching { isoFormat().parse(it)?.time }.getOrNull() }
