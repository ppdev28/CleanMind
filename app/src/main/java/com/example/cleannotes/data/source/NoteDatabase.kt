package com.example.cleannotes.data.source

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.cleannotes.study.StudyDao
import com.example.cleannotes.study.StudyNotebookEntity
import com.example.cleannotes.study.StudyTopicEntity
import com.example.cleannotes.study.StudyNoteLinkEntity
import com.example.cleannotes.study.StudySyncRevision
import com.example.cleannotes.sync.SyncOutboxDao
import com.example.cleannotes.sync.SyncOutboxEntity
import com.example.cleannotes.unload.UnloadAnalysisEntity
import com.example.cleannotes.unload.UnloadDao
import com.example.cleannotes.unload.UnloadMetaEntity
import com.example.cleannotes.unload.UnloadProposalEntity
import com.example.cleannotes.unload.UnloadSessionEntity
import com.example.cleannotes.unload.UnloadThoughtEntity

@Database(
	entities = [
		NoteEntity::class,
		FolderEntity::class,
		StudyNotebookEntity::class,
		StudyTopicEntity::class,
		StudyNoteLinkEntity::class,
		StudySyncRevision::class,
		UnloadMetaEntity::class,
		UnloadSessionEntity::class,
		UnloadThoughtEntity::class,
		UnloadAnalysisEntity::class,
		UnloadProposalEntity::class,
		SyncOutboxEntity::class,
	],
	version = 7,
	exportSchema = true,
)
abstract class NoteDatabase : RoomDatabase() {
	abstract val noteDao: NoteDao
	abstract val studyDao: StudyDao
	abstract val unloadDao: UnloadDao
	abstract val syncOutboxDao: SyncOutboxDao

	companion object {
		const val DATABASE_NAME = "notes_db"
		val MIGRATION_6_7 = object : Migration(6, 7) {
			override fun migrate(db: SupportSQLiteDatabase) {
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS unload_meta (" +
						"id INTEGER NOT NULL, " +
						"revision INTEGER NOT NULL, " +
						"activeSessionId TEXT, " +
						"aiConfigured INTEGER NOT NULL, " +
						"aiEnabled INTEGER NOT NULL, " +
						"aiModel TEXT, " +
						"aiProvider TEXT, " +
						"lastSyncedAt TEXT, " +
						"migratedFromJson INTEGER NOT NULL, " +
						"PRIMARY KEY(id))"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS unload_session (" +
						"id TEXT NOT NULL, " +
						"title TEXT NOT NULL, " +
						"status TEXT NOT NULL, " +
						"source TEXT NOT NULL, " +
						"createdAt TEXT NOT NULL, " +
						"updatedAt TEXT NOT NULL, " +
						"revision INTEGER NOT NULL, " +
						"deleted INTEGER NOT NULL, " +
						"baseRevision INTEGER, " +
						"dirty INTEGER NOT NULL, " +
						"PRIMARY KEY(id))"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_session_deleted_status_updatedAt " +
						"ON unload_session (deleted, status, updatedAt)"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS unload_thought (" +
						"id TEXT NOT NULL, " +
						"sessionId TEXT NOT NULL, " +
						"operationId TEXT NOT NULL, " +
						"text TEXT NOT NULL, " +
						"originalText TEXT NOT NULL, " +
						"inputMode TEXT NOT NULL, " +
						"sourceDevice TEXT NOT NULL, " +
						"contentHash TEXT NOT NULL, " +
						"status TEXT NOT NULL, " +
						"createdAt TEXT NOT NULL, " +
						"updatedAt TEXT NOT NULL, " +
						"revision INTEGER NOT NULL, " +
						"deleted INTEGER NOT NULL, " +
						"baseRevision INTEGER, " +
						"dirty INTEGER NOT NULL, " +
						"PRIMARY KEY(id))"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_thought_sessionId_deleted " +
						"ON unload_thought (sessionId, deleted)"
				)
				db.execSQL(
					"CREATE UNIQUE INDEX IF NOT EXISTS index_unload_thought_operationId " +
						"ON unload_thought (operationId)"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_thought_contentHash " +
						"ON unload_thought (contentHash)"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_thought_deleted_status " +
						"ON unload_thought (deleted, status)"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS unload_analysis (" +
						"id TEXT NOT NULL, " +
						"sessionId TEXT NOT NULL, " +
						"provider TEXT NOT NULL, " +
						"model TEXT NOT NULL, " +
						"status TEXT NOT NULL, " +
						"summary TEXT NOT NULL, " +
						"clustersJson TEXT NOT NULL, " +
						"connectionsJson TEXT NOT NULL, " +
						"duplicatesJson TEXT NOT NULL, " +
						"clarificationsJson TEXT NOT NULL, " +
						"baseThoughtsHash TEXT NOT NULL, " +
						"createdAt TEXT NOT NULL, " +
						"PRIMARY KEY(id))"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_analysis_sessionId_createdAt " +
						"ON unload_analysis (sessionId, createdAt)"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS unload_proposal (" +
						"id TEXT NOT NULL, " +
						"analysisId TEXT NOT NULL, " +
						"position INTEGER NOT NULL, " +
						"kind TEXT NOT NULL, " +
						"title TEXT NOT NULL, " +
						"body TEXT NOT NULL, " +
						"thoughtIdsJson TEXT NOT NULL, " +
						"folderName TEXT NOT NULL, " +
						"due TEXT NOT NULL, " +
						"status TEXT NOT NULL, " +
						"targetRefJson TEXT, " +
						"PRIMARY KEY(id), " +
						"FOREIGN KEY(analysisId) REFERENCES unload_analysis(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_unload_proposal_analysisId_position " +
						"ON unload_proposal (analysisId, position)"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS sync_outbox (" +
						"operationId TEXT NOT NULL, " +
						"subsystem TEXT NOT NULL, " +
						"entityId TEXT NOT NULL, " +
						"action TEXT NOT NULL, " +
						"baseRevision INTEGER, " +
						"payloadJson TEXT, " +
						"status TEXT NOT NULL, " +
						"attempts INTEGER NOT NULL, " +
						"lastError TEXT, " +
						"createdAt INTEGER NOT NULL, " +
						"updatedAt INTEGER NOT NULL, " +
						"nextRetryAt INTEGER NOT NULL, " +
						"PRIMARY KEY(operationId))"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_sync_outbox_status_nextRetryAt " +
						"ON sync_outbox (status, nextRetryAt)"
				)
				db.execSQL(
					"CREATE INDEX IF NOT EXISTS index_sync_outbox_subsystem_entityId " +
						"ON sync_outbox (subsystem, entityId)"
				)
			}
		}
		val MIGRATION_5_6 = object : Migration(5, 6) {
			override fun migrate(db: SupportSQLiteDatabase) {
				db.execSQL("ALTER TABLE study_topic ADD COLUMN syncId TEXT")
				db.execSQL("ALTER TABLE study_note_link ADD COLUMN serverId INTEGER")
				db.execSQL("ALTER TABLE study_note_link ADD COLUMN serverScope TEXT")
				db.execSQL("CREATE TABLE study_sync_revision (scope TEXT NOT NULL, notebookId TEXT NOT NULL, revision INTEGER NOT NULL, fingerprint TEXT NOT NULL, PRIMARY KEY(scope, notebookId))")
			}
		}
		val MIGRATION_4_5 = object : Migration(4, 5) {
			override fun migrate(db: SupportSQLiteDatabase) {
				db.execSQL("CREATE TABLE IF NOT EXISTS study_notebook (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, objective TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
				db.execSQL("CREATE TABLE IF NOT EXISTS study_topic (id TEXT NOT NULL PRIMARY KEY, notebookId TEXT NOT NULL, title TEXT NOT NULL, position INTEGER NOT NULL, status TEXT NOT NULL, FOREIGN KEY(notebookId) REFERENCES study_notebook(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_topic_notebookId ON study_topic(notebookId)")
				db.execSQL("CREATE TABLE IF NOT EXISTS study_note_link (topicId TEXT NOT NULL, noteId INTEGER NOT NULL, createdAt INTEGER NOT NULL, requestId TEXT, PRIMARY KEY(topicId, noteId, createdAt), FOREIGN KEY(topicId) REFERENCES study_topic(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_note_link_noteId ON study_note_link(noteId)")
				db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_study_note_link_requestId ON study_note_link(requestId)")
			}
		}
		val MIGRATION_3_4 =
			object : Migration(3, 4) {
				override fun migrate(db: SupportSQLiteDatabase) {
					db.execSQL(
						"CREATE TABLE IF NOT EXISTS folder (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, nameKey TEXT NOT NULL)"
					)
					db.execSQL(
						"CREATE UNIQUE INDEX IF NOT EXISTS index_folder_nameKey ON folder (nameKey)"
					)
					db.execSQL(
						"CREATE TABLE note_new (id INTEGER, title TEXT NOT NULL, content TEXT NOT NULL, timestamp INTEGER NOT NULL, isReminder INTEGER NOT NULL DEFAULT 0, folderId INTEGER, PRIMARY KEY(id), FOREIGN KEY(folderId) REFERENCES folder(id) ON UPDATE NO ACTION ON DELETE SET NULL)"
					)
					db.execSQL(
						"INSERT INTO note_new (id, title, content, timestamp, isReminder) SELECT id, title, content, timestamp, isReminder FROM note"
					)
					db.execSQL("DROP TABLE note")
					db.execSQL("ALTER TABLE note_new RENAME TO note")
					db.execSQL("CREATE INDEX index_note_folderId ON note (folderId)")
				}
			}

		val MIGRATION_2_3 =
			object : Migration(2, 3) {
				override fun migrate(db: SupportSQLiteDatabase) {
					db.execSQL("ALTER TABLE note ADD COLUMN isReminder INTEGER NOT NULL DEFAULT 0")
					// Preserve the meaning of reminders created by the previous app version.
					db.execSQL(
						"UPDATE note SET isReminder = 1, content = '' WHERE content = 'Remember'"
					)
				}
			}
	}
}
