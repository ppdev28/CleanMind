package com.example.cleannotes.presentation.ui.edit_note

import com.example.cleannotes.model.NoteFolder

enum class SaveStatus {
	IDLE,
	SAVING,
	SAVED,
	ERROR,
}

data class EditNoteUiState(
	val title: String = "",
	val body: NoteBody = NoteBody.EMPTY,
	val isReminder: Boolean = false,
	val saveStatus: SaveStatus = SaveStatus.IDLE,
	val isLoading: Boolean = false,
	val isClosing: Boolean = false,
	val loadFailed: Boolean = false,
	val hasChanges: Boolean = false,
	val exitRequested: Boolean = false,
	/** Changes when the body is replaced from storage, so the editor starts over from it. */
	val revision: Int = 0,
	/** A problem with an action on the note, to be shown once. */
	val actionError: String? = null,
) {
	val content
		get() = body.content
}

/** What the editor shows about other data: reference targets, folders and dates. */
data class EditorContext(
	/** False until the notes have been read, so no reference looks deleted meanwhile. */
	val loaded: Boolean = false,
	val noteId: Int? = null,
	val notes: List<NoteTarget> = emptyList(),
	val folders: List<NoteFolder> = emptyList(),
	val folderId: Int? = null,
	val createdAt: Long? = null,
	val updatedAt: Long? = null,
) {
	/** The target of a reference, or null when that note no longer exists. */
	fun target(noteId: Int, createdAt: Long) =
		notes.firstOrNull { it.id == noteId && (createdAt == 0L || it.createdAt == createdAt) }
}

data class NoteTarget(
	val id: Int,
	val title: String,
	val createdAt: Long,
	val isReminder: Boolean = false,
)
