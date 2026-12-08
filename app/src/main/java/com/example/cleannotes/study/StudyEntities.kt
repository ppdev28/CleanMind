package com.example.cleannotes.study

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "study_notebook")
data class StudyNotebookEntity(
	@PrimaryKey val id: String,
	val name: String,
	val objective: String,
	val updatedAt: Long,
)

@Entity(
	tableName = "study_topic",
	foreignKeys = [ForeignKey(
		entity = StudyNotebookEntity::class, parentColumns = ["id"], childColumns = ["notebookId"],
		onDelete = ForeignKey.CASCADE,
	)],
	indices = [Index("notebookId")],
)
data class StudyTopicEntity(
	@PrimaryKey val id: String,
	val notebookId: String,
	val title: String,
	val position: Int,
	val status: StudyStatus = StudyStatus.PENDING,
	val syncId: String? = null,
)

// No foreign key to note: a remotely deleted note remains visible as an unavailable link.
@Entity(
	tableName = "study_note_link",
	primaryKeys = ["topicId", "noteId", "createdAt"],
	foreignKeys = [ForeignKey(
		entity = StudyTopicEntity::class, parentColumns = ["id"], childColumns = ["topicId"],
		onDelete = ForeignKey.CASCADE,
	)],
	indices = [Index("noteId"), Index(value = ["requestId"], unique = true)],
)
data class StudyNoteLinkEntity(
	val topicId: String,
	val noteId: Int,
	/** Prevent a recycled SQLite note ID from linking to an unrelated note. */
	val createdAt: Long,
	val requestId: String? = null,
	val serverId: Int? = null,
	val serverScope: String? = null,
)

// Kept independently of the notebook so a local deletion can be sent after restart.
@Entity(tableName = "study_sync_revision", primaryKeys = ["scope", "notebookId"])
data class StudySyncRevision(
	val scope: String,
	val notebookId: String,
	val revision: Long,
	val fingerprint: String,
)

data class StudyTopicWithLinks(
	@Embedded val topic: StudyTopicEntity,
	@Relation(parentColumn = "id", entityColumn = "topicId") val links: List<StudyNoteLinkEntity>,
)

data class StudyNotebookWithTopics(
	@Embedded val notebook: StudyNotebookEntity,
	@Relation(parentColumn = "id", entityColumn = "notebookId", entity = StudyTopicEntity::class)
	val topics: List<StudyTopicWithLinks>,
) {
	fun toNotebook() = StudyNotebook(
		notebook.id,
		notebook.name,
		notebook.objective,
		topics.sortedWith(compareBy({ it.topic.position }, { it.topic.id })).map { (topic, links) ->
			StudyTopic(
				topic.id, topic.title, topic.status,
				links.sortedWith(compareBy({ it.noteId }, { it.createdAt }))
					.map { StudyNoteLink(it.noteId, it.createdAt) },
			)
		},
	)
}
