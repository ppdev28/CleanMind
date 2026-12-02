package com.example.cleannotes.model

/** A note's type is independent of the text the user writes. */
data class Note(
	val id: Int? = null,
	val title: String,
	val content: String,
	val timestamp: Long,
	val isReminder: Boolean = false,
	val folderId: Int? = null,
) {
	/** Immutable note instances share one decoded document across list, search and editor consumers. */
	private val decoded by lazy(LazyThreadSafetyMode.PUBLICATION) { NoteDocument.decodeWithStatus(content) }
	val document: NoteDocument get() = decoded.document
	internal val hasUnreadableDocument: Boolean get() = decoded.unreadable
	val searchableText: String by lazy(LazyThreadSafetyMode.PUBLICATION) { document.plainText() }
}

/** Older notes use their last known timestamp until their first update pins that reference. */
fun Note.creationTimestamp(): Long = document.createdAt ?: timestamp

/** Reminders and notes with a notification are what the app lists as tasks. */
val Note.isTask: Boolean get() = isReminder || document.reminder != null

val Note.isPendingTask: Boolean get() = isTask && !document.reminderCompleted

/** The one search rule of the app, shared by the search screen and the assistant. */
fun Note.matches(term: String): Boolean =
	term.isBlank() || title.contains(term, true) || searchableText.contains(term, true)
