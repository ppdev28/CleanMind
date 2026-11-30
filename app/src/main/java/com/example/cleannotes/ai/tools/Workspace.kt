package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*

/**
 * A snapshot of what the assistant may see, taken through the app's repository. Items outside the
 * granted permissions do not exist here.
 */
class Workspace(
	allNotes: List<Note>,
	allFolders: List<NoteFolder>,
	val settings: AISettings,
	val now: Long,
) {
	val notes = allNotes.filter { canAccess(it) }
	val folders = if (settings.allowNotes) allFolders else emptyList()

	fun canAccess(note: Note) = if (note.isReminder) settings.allowTasks else settings.allowNotes

	fun find(id: Int?) = notes.firstOrNull { it.id == id }

	fun require(id: Int?): Note =
		find(id) ?: throw ToolFailure("No existe un elemento accesible con ese id.")

	/** Dated tasks first, soonest first. */
	fun pendingTasks() =
		if (!settings.allowTasks) emptyList()
		else
			notes
				.filter { it.isPendingTask }
				.sortedBy { it.document.reminder?.at ?: Long.MAX_VALUE }

	fun folderName(note: Note) = folders.firstOrNull { it.id == note.folderId }?.name

	fun summary(note: Note): JsonObject = buildJsonObject {
		val document = note.document
		put("id", requireNotNull(note.id))
		put("tipo", if (note.isReminder) "tarea" else "nota")
		put("titulo", note.title.take(TITLE_CHARS))
		note.searchableText
			.replace('\n', ' ')
			.take(SNIPPET_CHARS)
			.takeIf { it.isNotBlank() }
			?.let { put("extracto", it) }
		folderName(note)?.let { put("carpeta", it) }
		if (document.tags.isNotEmpty())
			put("etiquetas", JsonArray(document.tags.map(::JsonPrimitive)))
		put("creada", AIDates.day(note.creationTimestamp()))
		document.reminder?.let { put("fecha_aviso", AIDates.dateTime(it.at)) }
		if (note.isTask) put("completada", document.reminderCompleted)
		if (document.pinned) put("fijada", true)
	}

	fun detail(note: Note, offset: Int, limit: Int): JsonObject = buildJsonObject {
		summary(note).forEach { (key, value) -> if (key != "extracto") put(key, value) }
		val text = note.searchableText
		val start = offset.coerceIn(0, text.length)
		val end = (start + limit).coerceAtMost(text.length)
		put("texto", text.substring(start, end))
		if (end < text.length) put("siguiente_offset", end)
	}

	companion object {
		const val TITLE_CHARS = 120
		const val SNIPPET_CHARS = 160

		suspend fun load(repository: NoteRepository, settings: AISettings, now: Long) =
			Workspace(
				repository.observeNotes().first(),
				repository.observeFolders().first(),
				settings,
				now,
			)
	}
}

/** Tells whether a note or task is still the one that was shown. */
fun Note.fingerprint() = 31 * title.hashCode() + content.hashCode()

/** A message that is safe to hand back to the model so it can correct itself. */
class ToolFailure(message: String) : Exception(message)

sealed interface ToolOutcome {
	/** [noteIds] are offered to the user as results that can be opened. */
	data class Data(val result: JsonObject, val noteIds: List<Int> = emptyList()) : ToolOutcome

	data class Proposal(val action: AIAction) : ToolOutcome

	data class Failure(val message: String) : ToolOutcome
}

class AITool(
	val name: String,
	val description: String,
	val parameters: JsonObject,
	/** Permission check, applied both when declaring the tool and when running it. */
	val allowed: (AISettings) -> Boolean,
	val run: Workspace.(ToolArgs) -> ToolOutcome,
)

internal val needsNotes: (AISettings) -> Boolean = { it.allowNotes }
internal val needsTasks: (AISettings) -> Boolean = { it.allowTasks }
internal val needsAny: (AISettings) -> Boolean = { it.allowNotes || it.allowTasks }
