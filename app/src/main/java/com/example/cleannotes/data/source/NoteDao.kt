package com.example.cleannotes.data.source

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import com.example.cleannotes.study.StudyNoteLinkEntity
import com.example.cleannotes.study.StudyNoteLink
import com.example.cleannotes.study.StudyTopicEntity
import com.example.cleannotes.model.creationTimestamp

data class NoteWithStudyLinks(
	@Embedded val note: NoteEntity,
	@Relation(
		parentColumn = "id",
		entityColumn = "noteId",
		entity = StudyNoteLinkEntity::class,
		projection = ["noteId", "createdAt"],
	)
	val links: List<StudyNoteLink>,
)

@Dao
interface NoteDao {
	@Query("SELECT * FROM study_topic WHERE id = :id")
	suspend fun studyTopic(id: String): StudyTopicEntity?

	@Query("SELECT * FROM study_note_link WHERE requestId = :requestId")
	suspend fun studyReceipt(requestId: String): StudyNoteLinkEntity?

	@Query("SELECT COUNT(*) FROM study_note_link WHERE topicId = :topicId")
	suspend fun studyLinkCount(topicId: String): Int

	@Insert
	suspend fun insertStudyLink(link: StudyNoteLinkEntity)

	@Transaction
	suspend fun saveStudyNote(note: NoteEntity, topicId: String, requestId: String): Long {
		check(!note.isReminder && note.id == null) { "El apunte debe ser una nota nueva." }
		checkNotNull(studyTopic(topicId)) { "El tema ya no está disponible." }
		val receipt = studyReceipt(requestId)
		if (receipt != null) {
			check(receipt.topicId == topicId) { "Este guardado pertenece a otro tema." }
			val current = checkNotNull(getNoteById(receipt.noteId)) { "El apunte ya se eliminó." }
			check(current.toNote().creationTimestamp() == receipt.createdAt) { "El apunte ya se eliminó." }
			val document = note.toNote().document.copy(createdAt = receipt.createdAt)
			return savePreservingFolder(note.copy(id = receipt.noteId, content = document.encode()))
		}
		check(studyLinkCount(topicId) < 100) { "Un tema admite hasta 100 apuntes." }
		val id = savePreservingFolder(note)
		insertStudyLink(StudyNoteLinkEntity(topicId, id.toInt(), note.toNote().creationTimestamp(), requestId))
		return id
	}

	@Query("SELECT * FROM note ORDER BY timestamp DESC, id DESC")
	fun observeNotes(): Flow<List<NoteEntity>>

	@Transaction
	@Query("SELECT * FROM note ORDER BY timestamp DESC, id DESC")
	fun observeNotesWithStudyLinks(): Flow<List<NoteWithStudyLinks>>

	@Query("SELECT * FROM note WHERE id = :id")
	suspend fun getNoteById(id: Int): NoteEntity?

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertNote(note: NoteEntity): Long

	@Query("DELETE FROM note WHERE id IN (:ids)")
	suspend fun deleteNoteIds(ids: List<Int>)

	/** One transaction even when the selection exceeds SQLite's bind limit. */
	@Transaction
	suspend fun deleteNotes(ids: List<Int>) {
		ids.distinct().chunked(900).forEach { deleteNoteIds(it) }
	}

	@Query("SELECT * FROM folder ORDER BY nameKey, id")
	fun observeFolders(): Flow<List<FolderEntity>>

	@Query("SELECT * FROM folder WHERE id = :id")
	suspend fun getFolder(id: Int): FolderEntity?

	@Insert
	suspend fun insertFolder(folder: FolderEntity): Long

	@Query("UPDATE folder SET name = :name, nameKey = :key WHERE id = :id")
	suspend fun renameFolder(id: Int, name: String, key: String): Int

	@Query("DELETE FROM folder WHERE id = :id")
	suspend fun deleteFolder(id: Int)

	@Query("UPDATE note SET folderId = :folderId WHERE id = :id AND isReminder = 0")
	suspend fun moveNote(id: Int, folderId: Int?): Int

	/** Membership belongs to the database: a stale editor must not undo a later move. */
	@Transaction
	suspend fun savePreservingFolder(note: NoteEntity): Long {
		val previous = note.id?.let { getNoteById(it) }
		val selected = if (previous != null) previous.folderId else note.folderId
		val valid = selected?.takeIf { getFolder(it) != null }
		return insertNote(note.copy(folderId = if (note.isReminder) null else valid))
	}
}
