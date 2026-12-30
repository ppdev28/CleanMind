package com.example.cleannotes.data

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.study.StudyStatus
import com.example.cleannotes.sync.SyncOutboxEntity
import com.example.cleannotes.sync.SyncOutboxStatus
import com.example.cleannotes.sync.SyncOutboxSubsystem
import com.example.cleannotes.unload.UnloadAnalysisEntity
import com.example.cleannotes.unload.UnloadMetaEntity
import com.example.cleannotes.unload.UnloadProposalEntity
import com.example.cleannotes.unload.UnloadSessionEntity
import com.example.cleannotes.unload.UnloadThoughtEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class Migration6To7Test {
	private val context get() = RuntimeEnvironment.getApplication()

	@Test
	fun migration6To7PreservesExistingDataAndCreatesUnloadAndOutboxTables() = runBlocking {
		val name = "migration-6-7-test.db"
		context.deleteDatabase(name)
		try {
			// Build an authentic Room v6 database from the exported v6 schema DDL.
			context.openOrCreateDatabase(name, 0, null).use { db ->
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS folder (" +
						"id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
						"name TEXT NOT NULL, " +
						"nameKey TEXT NOT NULL)"
				)
				db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_folder_nameKey ON folder (nameKey)")
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS note (" +
						"id INTEGER, " +
						"title TEXT NOT NULL, " +
						"content TEXT NOT NULL, " +
						"timestamp INTEGER NOT NULL, " +
						"isReminder INTEGER NOT NULL DEFAULT 0, " +
						"folderId INTEGER, " +
						"PRIMARY KEY(id), " +
						"FOREIGN KEY(folderId) REFERENCES folder(id) ON UPDATE NO ACTION ON DELETE SET NULL)"
				)
				db.execSQL("CREATE INDEX IF NOT EXISTS index_note_folderId ON note (folderId)")
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS study_notebook (" +
						"id TEXT NOT NULL, " +
						"name TEXT NOT NULL, " +
						"objective TEXT NOT NULL, " +
						"updatedAt INTEGER NOT NULL, " +
						"PRIMARY KEY(id))"
				)
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS study_topic (" +
						"id TEXT NOT NULL, " +
						"notebookId TEXT NOT NULL, " +
						"title TEXT NOT NULL, " +
						"position INTEGER NOT NULL, " +
						"status TEXT NOT NULL, " +
						"syncId TEXT, " +
						"PRIMARY KEY(id), " +
						"FOREIGN KEY(notebookId) REFERENCES study_notebook(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
				)
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_topic_notebookId ON study_topic (notebookId)")
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS study_note_link (" +
						"topicId TEXT NOT NULL, " +
						"noteId INTEGER NOT NULL, " +
						"createdAt INTEGER NOT NULL, " +
						"requestId TEXT, " +
						"serverId INTEGER, " +
						"serverScope TEXT, " +
						"PRIMARY KEY(topicId, noteId, createdAt), " +
						"FOREIGN KEY(topicId) REFERENCES study_topic(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
				)
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_note_link_noteId ON study_note_link (noteId)")
				db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_study_note_link_requestId ON study_note_link (requestId)")
				db.execSQL(
					"CREATE TABLE IF NOT EXISTS study_sync_revision (" +
						"scope TEXT NOT NULL, " +
						"notebookId TEXT NOT NULL, " +
						"revision INTEGER NOT NULL, " +
						"fingerprint TEXT NOT NULL, " +
						"PRIMARY KEY(scope, notebookId))"
				)
				db.execSQL("INSERT INTO folder VALUES (1, 'Trabajo', 'trabajo')")
				db.execSQL("INSERT INTO note VALUES (10, 'Nota v6', 'Contenido intacto', 1767096000000, 0, 1)")
				db.execSQL("INSERT INTO study_notebook VALUES ('nb-1', 'Redes', 'Aprobar', 1767096000000)")
				db.execSQL("INSERT INTO study_topic VALUES ('top-1', 'nb-1', 'TCP', 0, 'STUDYING', 'sync-top-1')")
				db.execSQL("INSERT INTO study_note_link VALUES ('top-1', 10, 1767096000000, 'req-1', 50, 'scope-1')")
				db.execSQL("INSERT INTO study_sync_revision VALUES ('scope-1', 'nb-1', 2, 'fp-abc')")
				db.version = 6
			}

			val migrated = Room.databaseBuilder(context, NoteDatabase::class.java, name)
				.addMigrations(NoteDatabase.MIGRATION_6_7)
				.allowMainThreadQueries()
				.build()
			try {
				// 1. Existing v6 data preserved verbatim.
				val note = migrated.noteDao.getNoteById(10)
				assertNotNull(note)
				assertEquals("Nota v6", note!!.title)
				assertEquals(1, note.folderId)
				assertEquals("Trabajo", migrated.noteDao.getFolder(1)?.name)

				val notebook = StudyRepository(migrated).observeNotebooks().first().single()
				assertEquals("Redes", notebook.name)
				assertEquals(StudyStatus.STUDYING, notebook.topics.single().status)
				assertEquals(1, migrated.studyDao.syncRevisions("scope-1").size)

				// 2. All 6 new tables work with CRUD, FK cascade, and UNIQUE operationId constraint.
				val unloadDao = migrated.unloadDao
				val outboxDao = migrated.syncOutboxDao

				unloadDao.upsertMeta(UnloadMetaEntity(id = 1, revision = 2, activeSessionId = "s1", migratedFromJson = true))
				unloadDao.upsertSession(UnloadSessionEntity(id = "s1", title = "Sesión", dirty = true))
				unloadDao.upsertThought(
					UnloadThoughtEntity(
						id = "t1",
						sessionId = "s1",
						operationId = "op-unique-1",
						text = "Pensamiento",
						originalText = "Pensamiento",
						contentHash = "hash1",
						dirty = true,
					)
				)
				unloadDao.upsertAnalysis(UnloadAnalysisEntity(id = "a1", sessionId = "s1", summary = "Resumen"))
				unloadDao.upsertProposal(UnloadProposalEntity(id = "p1", analysisId = "a1", position = 0, title = "Propuesta"))
				outboxDao.upsert(
					SyncOutboxEntity(
						operationId = "op-unique-1",
						subsystem = SyncOutboxSubsystem.UNLOAD_THOUGHT,
						entityId = "t1",
						action = "capture",
						status = SyncOutboxStatus.PENDING,
						createdAt = 1000L,
						updatedAt = 1000L,
					)
				)

				assertEquals(1, unloadDao.countSessions())
				assertEquals(1, unloadDao.countThoughts())
				assertEquals(1, unloadDao.countAnalyses())
				assertEquals(1, unloadDao.countProposals())
				assertEquals(1, outboxDao.countPendingOrRetryable())

				// UNIQUE index on unload_thought.operationId enforced.
				val dupFailure = runCatching {
					migrated.openHelper.writableDatabase.execSQL(
						"INSERT INTO unload_thought VALUES ('t2','s1','op-unique-1','x','x','text','android','h','captured','','',1,0,NULL,0)"
					)
				}.exceptionOrNull()
				assertTrue("Duplicate operationId must fail unique index", dupFailure is SQLiteConstraintException)

				// FK ON DELETE CASCADE removes unload_proposal when unload_analysis is deleted.
				unloadDao.deleteAllAnalyses()
				assertEquals(0, unloadDao.countProposals())
			} finally {
				migrated.close()
			}
		} finally {
			context.deleteDatabase(name)
		}
	}
}
