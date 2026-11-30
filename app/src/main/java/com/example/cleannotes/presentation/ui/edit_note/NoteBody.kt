package com.example.cleannotes.presentation.ui.edit_note

import com.example.cleannotes.model.NoteDocument

/**
 * The body of a draft, held either as stored content or as a document. Each form is derived only when
 * needed, so typing in a long note does not serialize it on every keystroke.
 */
class NoteBody private constructor(private val raw: String?, private val structured: NoteDocument?) {
	val content: String by lazy { raw ?: requireNotNull(structured).encode() }
	val document: NoteDocument by lazy { structured ?: NoteDocument.decode(content) }

	/** Documents are compared as values: the stored side is decoded once, never re-encoded. */
	override fun equals(other: Any?) =
		this === other ||
			other is NoteBody &&
				if (structured == null && other.structured == null) content == other.content
				else document == other.document

	override fun hashCode() = document.hashCode()

	override fun toString() = "NoteBody([REDACTED])"

	companion object {
		val EMPTY = NoteBody("", null)

		fun of(content: String) = NoteBody(content, null)

		fun of(document: NoteDocument) = NoteBody(null, document)
	}
}
