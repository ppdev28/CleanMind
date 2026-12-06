package com.example.cleannotes.study

import androidx.room.withTransaction
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.creationTimestamp
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.map

/** Study metadata stays in this database; only library notes enter the existing sync engine. */
class StudyRepository @Inject constructor(private val database: NoteDatabase) {
	private val dao get() = database.studyDao
	fun observeNotebooks() = dao.observeNotebooks().map { books -> books.map { it.toNotebook() } }

	suspend fun saveNotebook(id: String?, name: String, objective: String): String = database.withTransaction {
		val title = text(name, 120, "Usa un nombre de 1 a 120 caracteres.")
		require(objective.trim().length <= 2_000) { "El objetivo admite hasta 2.000 caracteres." }
		if (id == null) {
			check(dao.notebookCount() < 100) { "Puedes tener hasta 100 cuadernos." }
			val created = UUID.randomUUID().toString()
			dao.insertNotebook(StudyNotebookEntity(created, title, objective.trim(), System.currentTimeMillis()))
			created
		} else {
			check(dao.renameNotebook(id, title, objective.trim(), System.currentTimeMillis()) == 1) {
				"El cuaderno ya no está disponible."
			}
			id
		}
	}

	suspend fun deleteNotebook(id: String) = dao.deleteNotebook(id)

	suspend fun renameTopic(id: String, title: String) = changeTopic(id) { topic ->
		val name = text(title, 180, "Usa un título de 1 a 180 caracteres.")
		check(dao.topics(topic.notebookId).none { it.id != id && studyKey(it.title) == studyKey(name) }) {
			"Ya existe un tema con ese título."
		}
		dao.renameTopic(id, name)
	}

	suspend fun setStatus(id: String, status: StudyStatus) = changeTopic(id) { dao.setStatus(id, status) }

	suspend fun moveTopic(id: String, step: Int) = changeTopic(id) { topic ->
		require(step == -1 || step == 1)
		val topics = dao.topics(topic.notebookId).toMutableList()
		val index = topics.indexOfFirst { it.id == id }
		val target = index + step
		if (target in topics.indices) {
			java.util.Collections.swap(topics, index, target)
			topics.forEachIndexed { position, item -> dao.setPosition(item.id, position) }
		}
	}

	suspend fun deleteTopic(id: String) = changeTopic(id) { topic ->
		dao.deleteTopic(id)
		dao.topics(topic.notebookId).forEachIndexed { position, item -> dao.setPosition(item.id, position) }
	}

	/** Re-read within the transaction so an AI preview cannot overwrite newer progress or links. */
	suspend fun saveOutline(notebookId: String?, outline: StudyOutline): String = database.withTransaction {
		val id = notebookId ?: saveNotebook(null, outline.name, outline.objective)
		checkNotNull(dao.notebook(id)) { "El cuaderno ya no está disponible." }
		val current = dao.topics(id)
		val additions = uniqueStudyTopics(outline.topics, current.map { it.title })
		check(additions.isNotEmpty()) { "Añade al menos un tema nuevo." }
		check(current.size + additions.size <= 100) { "Un cuaderno admite hasta 100 temas." }
		additions.forEachIndexed { index, value ->
			val title = text(value, 180, "Cada título admite de 1 a 180 caracteres.")
			dao.insertTopic(StudyTopicEntity(UUID.randomUUID().toString(), id, title, current.size + index))
		}
		dao.touchNotebook(id, System.currentTimeMillis())
		id
	}

	suspend fun linkNote(topicId: String, noteId: Int) = changeTopic(topicId) {
		val note = checkNotNull(database.noteDao.getNoteById(noteId)?.toNote()) {
			"La nota ya no está disponible."
		}
		check(!note.isReminder) { "Solo se pueden vincular notas." }
		check(database.noteDao.studyLinkCount(topicId) < 100) { "Un tema admite hasta 100 apuntes." }
		dao.insertLink(StudyNoteLinkEntity(topicId, noteId, note.creationTimestamp()))
	}

	suspend fun unlinkNote(topicId: String, link: StudyNoteLink) = changeTopic(topicId) {
		dao.unlink(topicId, link.noteId, link.createdAt)
	}

	private suspend fun changeTopic(id: String, change: suspend (StudyTopicEntity) -> Unit) =
		database.withTransaction {
			val topic = checkNotNull(dao.topic(id)) { "El tema ya no está disponible." }
			change(topic)
			dao.touchNotebook(topic.notebookId, System.currentTimeMillis())
		}

	private fun text(value: String, limit: Int, error: String): String =
		value.trim().also { require(it.isNotBlank() && it.length <= limit) { error } }
}
