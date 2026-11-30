package com.example.cleannotes.presentation.ui.edit_note

import com.example.cleannotes.model.NoteDocument

sealed class EditNoteEvent {
	data class EnteredTitle(val value: String) : EditNoteEvent()

	/** The encoded content, used by the reminder form. */
	data class EnteredContent(val value: String) : EditNoteEvent()

	/** The document of the block editor. */
	data class EnteredDocument(val document: NoteDocument) : EditNoteEvent()
}
