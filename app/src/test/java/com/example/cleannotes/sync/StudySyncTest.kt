package com.example.cleannotes.sync

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.study.StudyStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class StudySyncTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private inline fun NoteDatabase.use(block: (NoteDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }
    private val remote = StudySyncRecord(
        "server-book", 1, "2026-12-06T15:00:00.000Z", "Redes", "Practicar",
        listOf(
            StudySyncTopic("basics", "IP", "pending", listOf(70, 71)),
            StudySyncTopic("details", "DNS", "studying", emptyList()),
        ),
    )
    private val note = NoteEntity(id = 3, title = "Apunte", content = "IP", timestamp = 101)
    private fun sync(db: NoteDatabase): StudySync = StudySync(
        db, "fixture",
        JSONObject().put("3", JSONObject().put("serverId", 70).put("createdAt", 101)),
    )
    private fun response(vararg records: StudySyncRecord) =
        JSONObject().put("conflicts", 0).put("notebooks", JSONArray(Json.encodeToString(records.toList())))
            .toString().toByteArray()

    @Test
    fun exchangesLinksAndProgressAndKeepsTheNoteOnNotebookDeletion() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
            db.noteDao.insertNote(note)
            val repository = StudyRepository(db)
            sync(db).exchange({ response(remote) }, { true })
            val book = repository.observeNotebooks().first().single()
            val first = book.topics.first()
            assertEquals(listOf("IP", "DNS"), book.topics.map { it.title })
            assertEquals(setOf(3, -71), first.notes.map { it.noteId }.toSet())
            repository.moveTopic(first.id, 1)
            repository.setStatus(first.id, StudyStatus.REVIEWED)

            val edited = remote.copy(revision = 2, topics = listOf(
                remote.topics[1], remote.topics[0].copy(status = "reviewed"),
            ))
            sync(db).exchange({ request ->
                val change = JSONObject(request.decodeToString()).getJSONArray("changes").getJSONObject(0)
                assertEquals(1, change.getInt("baseRevision"))
                val topics = change.getJSONObject("notebook").getJSONArray("topics")
                assertEquals("details", topics.getJSONObject(0).getString("id"))
                assertEquals("reviewed", topics.getJSONObject(1).getString("status"))
                assertEquals("[70,71]", topics.getJSONObject(1).getJSONArray("noteIds").toString())
                response(edited)
            }, { true })
            sync(db).exchange({ request ->
                assertEquals(0, JSONObject(request.decodeToString()).getJSONArray("changes").length())
                response()
            }, { true })
            assertTrue(repository.observeNotebooks().first().isEmpty())
            assertEquals(note, db.noteDao.getNoteById(3))
        }
    }

    @Test
    fun receivingAndRemovingARemoteLinkUpdatesTheObservedGeneralLibrary() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
            db.noteDao.insertNote(note)
            val notes = NoteRepositoryImpl(db.noteDao, context)
            val study = StudyRepository(db)
            val updates = notes.observeLibrary().produceIn(this)
            try {
                assertEquals(listOf(note.toNote()), withTimeout(10_000) { updates.receive() }.generalNotes)
                sync(db).exchange({ response(remote) }, { true })
                val linked = withTimeout(10_000) { updates.receive() }
                assertTrue(linked.generalNotes.isEmpty())
                val link = study.observeNotebooks().first().single().topics.first().notes.single { it.noteId == 3 }
                assertEquals(note.toNote(), link.resolve(linked.notes))
                sync(db).exchange({ response() }, { true })
                assertEquals(listOf(note.toNote()), withTimeout(10_000) { updates.receive() }.generalNotes)
            } finally {
                updates.cancel()
            }
        }
    }

    @Test
    fun anEditDuringTheRequestIsKeptAndUsesTheAcknowledgedRevision() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
            val repository = StudyRepository(db)
            sync(db).exchange({ response(remote) }, { true })
            repository.saveNotebook(remote.id, "Primer cambio", "")
            val first = remote.copy(revision = 2, name = "Primer cambio", description = "")
            val waiting = CompletableDeferred<Unit>()
            val changed = CompletableDeferred<Unit>()
            val exchange = async(Dispatchers.IO) {
                sync(db).exchange({
                    waiting.complete(Unit)
                    runBlocking { changed.await() }
                    response(first)
                }, { true })
            }
            waiting.await()
            repository.saveNotebook(remote.id, "Segundo cambio", "")
            changed.complete(Unit)
            exchange.await()
            assertEquals("Segundo cambio", repository.observeNotebooks().first().single().name)
            sync(db).exchange({ request ->
                val change = JSONObject(request.decodeToString()).getJSONArray("changes").getJSONObject(0)
                assertEquals(2, change.getInt("baseRevision"))
                assertEquals("Segundo cambio", change.getJSONObject("notebook").getString("name"))
                response(first.copy(revision = 3, name = "Segundo cambio"))
            }, { true })
            Unit
        }
    }

    @Test
    fun migratingFromVersionFivePreservesExistingStudyLinksAndProgress() = runBlocking {
        val name = "study-sync-migration.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, 0, null).use {
                it.execSQL("CREATE TABLE folder (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, nameKey TEXT NOT NULL)")
                it.execSQL("CREATE UNIQUE INDEX index_folder_nameKey ON folder(nameKey)")
                it.execSQL("CREATE TABLE note (id INTEGER PRIMARY KEY, title TEXT NOT NULL, content TEXT NOT NULL, timestamp INTEGER NOT NULL, isReminder INTEGER NOT NULL DEFAULT 0, folderId INTEGER, FOREIGN KEY(folderId) REFERENCES folder(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                it.execSQL("CREATE INDEX index_note_folderId ON note(folderId)")
                it.execSQL("CREATE TABLE study_notebook (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, objective TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
                it.execSQL("CREATE TABLE study_topic (id TEXT NOT NULL PRIMARY KEY, notebookId TEXT NOT NULL, title TEXT NOT NULL, position INTEGER NOT NULL, status TEXT NOT NULL, FOREIGN KEY(notebookId) REFERENCES study_notebook(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                it.execSQL("CREATE INDEX index_study_topic_notebookId ON study_topic(notebookId)")
                it.execSQL("CREATE TABLE study_note_link (topicId TEXT NOT NULL, noteId INTEGER NOT NULL, createdAt INTEGER NOT NULL, requestId TEXT, PRIMARY KEY(topicId, noteId, createdAt), FOREIGN KEY(topicId) REFERENCES study_topic(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                it.execSQL("CREATE INDEX index_study_note_link_noteId ON study_note_link(noteId)")
                it.execSQL("CREATE UNIQUE INDEX index_study_note_link_requestId ON study_note_link(requestId)")
                it.execSQL("INSERT INTO note VALUES (3, 'Apunte', 'IP', 101, 0, NULL)")
                it.execSQL("INSERT INTO study_notebook VALUES ('old', 'Redes', '', 101)")
                it.execSQL("INSERT INTO study_topic VALUES ('topic', 'old', 'IP', 0, 'REVIEWED')")
                it.execSQL("INSERT INTO study_note_link VALUES ('topic', 3, 101, NULL)")
                it.version = 5
            }
            Room.databaseBuilder(context, NoteDatabase::class.java, name)
                .addMigrations(NoteDatabase.MIGRATION_5_6, NoteDatabase.MIGRATION_6_7).build().use { db ->
                    val topic = StudyRepository(db).observeNotebooks().first().single().topics.single()
                    assertEquals(StudyStatus.REVIEWED, topic.status)
                    assertEquals(note.toNote(), topic.notes.single().resolve(listOf(db.noteDao.getNoteById(3)!!.toNote())))
                }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
