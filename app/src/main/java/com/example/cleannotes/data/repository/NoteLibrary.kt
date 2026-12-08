package com.example.cleannotes.data.repository

import com.example.cleannotes.model.Note

/** Notes and their current Study membership as read from the same Room snapshot. */
data class NoteLibrary(val notes: List<Note>, val studyNoteIds: Set<Int> = emptySet()) {
	val generalNotes: List<Note> get() = notes.filterNot { it.id in studyNoteIds }
}
