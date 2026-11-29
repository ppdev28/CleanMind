package com.example.cleannotes.data.repository

import android.content.Context
import com.example.cleannotes.model.Note
import java.io.File

/**
 * The recovery copy for the block format: one file per note holding the content exactly as it was
 * before its first conversion. It is written once, never updated, and removed with the note.
 */
object NoteBackups {
	fun file(context: Context, id: Int) =
		File(File(context.filesDir, "note_backups"), "note-$id.txt")

	/** Throws when the copy cannot be completed, so the original is not replaced without it. */
	fun keep(context: Context, note: Note) {
		val id = note.id ?: return
		val target = file(context, id)
		if (note.content.isEmpty() || target.exists()) return
		val directory = requireNotNull(target.parentFile)
		check(directory.isDirectory || directory.mkdirs()) { "Cannot create the backup folder" }
		val partial = File(directory, "${target.name}.part")
		partial.outputStream().use {
			it.write(note.content.toByteArray(Charsets.UTF_8))
			it.fd.sync()
		}
		check(partial.renameTo(target)) { "Cannot complete the backup" }
	}

	fun remove(context: Context, ids: Set<Int>) = ids.forEach { file(context, it).delete() }
}
