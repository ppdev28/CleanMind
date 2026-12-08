package com.example.cleannotes.study

import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
import java.text.Normalizer
import java.util.Locale

enum class StudyStatus(val label: String) {
	PENDING("Pendiente"),
	STUDYING("En curso"),
	REVIEWED("Repasado"),
}

data class StudyNoteLink(val noteId: Int, val createdAt: Long) {
	fun matches(note: Note): Boolean =
		note.id == noteId && !note.isReminder && note.creationTimestamp() == createdAt

	fun resolve(notes: List<Note>): Note? = notes.firstOrNull(::matches)
}

data class StudyTopic(
	val id: String,
	val title: String,
	val status: StudyStatus,
	val notes: List<StudyNoteLink>,
)

data class StudyNotebook(
	val id: String,
	val name: String,
	val objective: String,
	val topics: List<StudyTopic>,
) {
	val reviewedCount: Int get() = topics.count { it.status == StudyStatus.REVIEWED }
	val nextTopic: StudyTopic? get() = topics.firstOrNull { it.status != StudyStatus.REVIEWED }
}

data class StudyOutline(
	val name: String = "",
	val objective: String = "",
	val topics: List<String> = emptyList(),
)

/** Match the web's case/accent-insensitive duplicate detection. */
fun studyKey(value: String): String =
	Normalizer.normalize(value.trim().replace(Regex("\\s+"), " "), Normalizer.Form.NFD)
		.replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

fun uniqueStudyTopics(values: List<String>, existing: List<String> = emptyList()): List<String> {
	val seen = existing.map(::studyKey).toMutableSet()
	return values.map(String::trim).filter { it.isNotBlank() && seen.add(studyKey(it)) }
}
