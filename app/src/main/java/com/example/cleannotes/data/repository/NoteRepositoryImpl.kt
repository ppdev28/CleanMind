package com.example.cleannotes.data.repository

import com.example.cleannotes.data.source.NoteDao
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.data.source.toNoteEntity
import com.example.cleannotes.model.Note
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class NoteRepositoryImpl
@Inject
constructor(
	private val dao: NoteDao,
	@param:dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : NoteRepository {
	override fun observeNotes(): Flow<List<Note>> = flow {
		val decoder = NoteDecoder()
		dao.observeNotes().collect { entities ->
			emit(decoder.decode(entities))
		}
	}

	override fun observeLibrary(): Flow<NoteLibrary> = flow {
		val decoder = NoteDecoder()
		dao.observeNotesWithStudyLinks().collect { rows ->
			val notes = decoder.decode(rows.map { it.note })
			val studyNoteIds = buildSet {
				notes.forEachIndexed { index, note ->
					if (rows[index].links.any { it.matches(note) }) add(requireNotNull(note.id))
				}
			}
			emit(NoteLibrary(notes, studyNoteIds))
		}
	}

	override suspend fun getNote(id: Int): Note? = dao.getNoteById(id)?.toNote()

	override suspend fun saveNote(note: Note): Int = save(note)

	override suspend fun saveStudyNote(note: Note, topicId: String, requestId: String): Int {
		require(requestId.isNotBlank())
		return save(note, topicId, requestId)
	}

	private suspend fun save(note: Note, topicId: String? = null, requestId: String? = null): Int {
		require(note.title.isNotBlank()) { "A note must have a title" }
		val previous = note.id?.let { dao.getNoteById(it)?.toNote() }
		// A document this version cannot read is only ever stored back exactly as it was.
		require(
			previous == null ||
				!previous.hasUnreadableDocument ||
				note.content == previous.content
		) {
			"The stored note cannot be read and must not be replaced"
		}
		val document =
			note.document
				.copy(
					createdAt = previous?.document?.createdAt ?: previous?.timestamp ?: note.timestamp
				)
		val content =
			if (note.hasUnreadableDocument) note.content else document.encode()
		if (previous != null && previous.document.blocks == null && document.blocks != null)
			kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
				NoteBackups.keep(context, previous)
			}
		val entity = note.copy(content = content).toNoteEntity()
		val id = if (topicId == null) dao.savePreservingFolder(entity).toInt()
			else dao.saveStudyNote(entity, topicId, requireNotNull(requestId)).toInt()
		kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
			com.example.cleannotes.data.reminders.ReminderScheduler.update(
				context,
				id,
				note.title,
				if (!document.reminderCompleted) document.reminder else null,
			)
			if (com.example.cleannotes.data.export.NoteExport.folder(context) != null) {
				try {
					com.example.cleannotes.data.export.NoteExport.saveToFolder(
						context,
						note.title,
						document,
						false,
						"nota-$id.txt",
					)
					com.example.cleannotes.data.export.NoteExport.prefs(context)
						.edit()
						.remove("error")
						.apply()
				} catch (e: kotlinx.coroutines.CancellationException) {
					throw e
				} catch (_: Exception) {
					com.example.cleannotes.data.export.NoteExport.prefs(context)
						.edit()
						.putString(
							"error",
							"No se pudo actualizar la copia de la carpeta. Revisa el acceso en Ajustes.",
						)
						.apply()
				}
			}
		}
		return id
	}


	override suspend fun deleteNotes(ids: Set<Int>) {
		if (ids.isEmpty()) return
		kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
			dao.deleteNotes(ids.toList())
			NoteBackups.remove(context, ids)
			com.example.cleannotes.data.reminders.ReminderScheduler.cancel(context, ids)
		}
	}

	override fun observeFolders() = dao.observeFolders().map { rows -> rows.map { it.toFolder() } }

	override suspend fun createFolder(name: String): Int {
		val normalized = com.example.cleannotes.model.normalizedFolderName(name)
		return dao.insertFolder(
			com.example.cleannotes.data.source.FolderEntity(
				name = normalized,
				nameKey = com.example.cleannotes.model.folderNameKey(normalized),
			)
		)
			.toInt()
	}

	override suspend fun renameFolder(id: Int, name: String) {
		val normalized = com.example.cleannotes.model.normalizedFolderName(name)
		check(
			dao.renameFolder(
				id,
				normalized,
				com.example.cleannotes.model.folderNameKey(normalized),
			) == 1
		)
	}

	override suspend fun deleteFolder(id: Int) = dao.deleteFolder(id)

	override suspend fun moveNote(id: Int, folderId: Int?) {
		check(dao.moveNote(id, folderId) == 1) { "La nota ya no está disponible." }
	}
}

/** Room re-emits every row when one note changes. Reuse unchanged decoded documents. */
private class NoteDecoder {
	private var cached = emptyMap<Int?, Pair<NoteEntity, Note>>()

	fun decode(entities: List<NoteEntity>): List<Note> {
		val next = HashMap<Int?, Pair<NoteEntity, Note>>(entities.size)
		val notes = entities.map { entity ->
			val entry = cached[entity.id]?.takeIf { it.first == entity } ?: (entity to entity.toNote())
			next[entity.id] = entry
			entry.second
		}
		cached = next
		return notes
	}
}
