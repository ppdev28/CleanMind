package com.example.cleannotes.presentation.notebook

import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteFolder

/**
 * What the main screen shows. The first four are in the bottom bar; the sections of Espacios hang
 * from it and the search opens over any of them.
 */
enum class NotesTab {
	HOME,
	UNLOAD,
	NOTES,
	REMINDERS,
	SPACES,
	DOCUMENTS,
	PROJECTS,
	SHEETS,
	STUDY,
	SEARCH;

	/** Reached from Espacios, where Back returns. */
	val isSection: Boolean get() = this == DOCUMENTS || this == PROJECTS || this == SHEETS || this == STUDY
}

enum class NotesError {
	LOAD,
	UPDATE,
}

data class NotesUiState(
	val allNotes: List<Note> = emptyList(),
	val folders: List<NoteFolder> = emptyList(),
	val selectedFolderId: Int? = null,
	val folderOperation: FolderOperation = FolderOperation(),
	val deletion: NoteDeletion = NoteDeletion(),
	val query: String = "",
	val selectedTab: NotesTab = NotesTab.HOME,
	val isLoading: Boolean = true,
	val error: NotesError? = null,
)

/** Each successful mutation advances revision, allowing sheets to close only after persistence. */
data class FolderOperation(
	val busy: Boolean = false,
	val error: String? = null,
	val revision: Int = 0,
)

/** Selection is cleared only after a confirmed successful batch deletion. */
data class NoteDeletion(val busy: Boolean = false, val error: String? = null, val revision: Int = 0)
