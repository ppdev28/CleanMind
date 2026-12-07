package com.example.cleannotes.study

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
	@Transaction
	@Query("SELECT * FROM study_notebook ORDER BY updatedAt DESC, id")
	fun observeNotebooks(): Flow<List<StudyNotebookWithTopics>>

	@Transaction
	@Query("SELECT * FROM study_notebook")
	suspend fun syncNotebooks(): List<StudyNotebookWithTopics>

	@Query("SELECT * FROM study_sync_revision WHERE scope = :scope")
	suspend fun syncRevisions(scope: String): List<StudySyncRevision>

	@Upsert
	suspend fun saveSyncRevision(revision: StudySyncRevision)

	@Query("DELETE FROM study_sync_revision WHERE scope = :scope AND notebookId = :notebookId")
	suspend fun removeSyncRevision(scope: String, notebookId: String)

	@Upsert
	suspend fun upsertNotebook(notebook: StudyNotebookEntity)

	@Upsert
	suspend fun upsertTopic(topic: StudyTopicEntity)

	@Query("DELETE FROM study_note_link WHERE topicId = :topicId")
	suspend fun clearLinks(topicId: String)

	@Query("SELECT * FROM study_notebook WHERE id = :id")
	suspend fun notebook(id: String): StudyNotebookEntity?

	@Query("SELECT COUNT(*) FROM study_notebook")
	suspend fun notebookCount(): Int

	@Insert
	suspend fun insertNotebook(notebook: StudyNotebookEntity)

	@Query("UPDATE study_notebook SET name = :name, objective = :objective, updatedAt = :now WHERE id = :id")
	suspend fun renameNotebook(id: String, name: String, objective: String, now: Long): Int

	@Query("UPDATE study_notebook SET updatedAt = :now WHERE id = :id")
	suspend fun touchNotebook(id: String, now: Long)

	@Query("DELETE FROM study_notebook WHERE id = :id")
	suspend fun deleteNotebook(id: String)

	@Query("SELECT * FROM study_topic WHERE notebookId = :notebookId ORDER BY position, id")
	suspend fun topics(notebookId: String): List<StudyTopicEntity>

	@Query("SELECT * FROM study_topic WHERE id = :id")
	suspend fun topic(id: String): StudyTopicEntity?

	@Insert
	suspend fun insertTopic(topic: StudyTopicEntity)

	@Query("UPDATE study_topic SET title = :title WHERE id = :id")
	suspend fun renameTopic(id: String, title: String)

	@Query("UPDATE study_topic SET status = :status WHERE id = :id")
	suspend fun setStatus(id: String, status: StudyStatus)

	@Query("UPDATE study_topic SET position = :position WHERE id = :id")
	suspend fun setPosition(id: String, position: Int)

	@Query("DELETE FROM study_topic WHERE id = :id")
	suspend fun deleteTopic(id: String)

	@Insert(onConflict = OnConflictStrategy.IGNORE)
	suspend fun insertLink(link: StudyNoteLinkEntity)

	@Query("DELETE FROM study_note_link WHERE topicId = :topicId AND noteId = :noteId AND createdAt = :createdAt")
	suspend fun unlink(topicId: String, noteId: Int, createdAt: Long)
}
