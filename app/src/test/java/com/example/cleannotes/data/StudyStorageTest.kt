package com.example.cleannotes.data

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent
import com.example.cleannotes.presentation.ui.edit_note.viewmodel.EditNoteViewModel
import com.example.cleannotes.study.StudyOutline
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.study.StudyStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class StudyStorageTest {
	private val context get() = RuntimeEnvironment.getApplication()

	private inline fun NoteDatabase.use(block: (NoteDatabase) -> Unit) {
		try {
			block(this)
		} finally {
			close()
		}
	}

	@Test
	fun migrationPreservesNotesAndFoldersAndStudySurvivesReopening() = runBlocking {
		val name = "study-migration.db"
		val original = Note(id = 41, title = "Fuentes",
			content = NoteDocument("Texto con acentos", createdAt = 12L).encode(),
			timestamp = 34, folderId = 2)
		context.deleteDatabase(name)
		context.openOrCreateDatabase(name, 0, null).use {
			it.execSQL("CREATE TABLE folder (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, nameKey TEXT NOT NULL)")
			it.execSQL("CREATE UNIQUE INDEX index_folder_nameKey ON folder(nameKey)")
			it.execSQL("CREATE TABLE note (id INTEGER PRIMARY KEY, title TEXT NOT NULL, content TEXT NOT NULL, timestamp INTEGER NOT NULL, isReminder INTEGER NOT NULL DEFAULT 0, folderId INTEGER, FOREIGN KEY(folderId) REFERENCES folder(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
			it.execSQL("CREATE INDEX index_note_folderId ON note(folderId)")
			it.execSQL("INSERT INTO folder VALUES (2, 'Apuntes', 'apuntes')")
			it.execSQL("INSERT INTO note VALUES (41, ?, ?, 34, 0, 2)", arrayOf(original.title, original.content))
			it.execSQL("INSERT INTO note VALUES (42, 'Aviso', '', 35, 1, NULL)")
			it.version = 4
		}
		fun open() = Room.databaseBuilder(context, NoteDatabase::class.java, name)
			.addMigrations(NoteDatabase.MIGRATION_4_5, NoteDatabase.MIGRATION_5_6, NoteDatabase.MIGRATION_6_7).build()
		try {
			open().use { db ->
				val notes = NoteRepositoryImpl(db.noteDao, context)
				val study = StudyRepository(db)
				assertEquals(original, notes.getNote(41))
				assertTrue(notes.getNote(42)!!.isReminder)
				assertEquals("Apuntes", notes.observeFolders().first().single().name)
				assertTrue(study.observeNotebooks().first().isEmpty())
				val id = study.saveOutline(null, StudyOutline("Redes", "Practicar", listOf("IP", "Rutas", "DNS")))
				study.saveNotebook(id, "Redes y servicios", "Preparar el repaso")
				val topics = study.observeNotebooks().first().single().topics
				study.setStatus(topics[0].id, StudyStatus.REVIEWED)
				study.setStatus(topics[1].id, StudyStatus.STUDYING)
				study.moveTopic(topics[2].id, -1)
				study.renameTopic(topics[2].id, "DNS básico")
				study.linkNote(topics[0].id, 41)
				study.linkNote(topics[2].id, 41)
			}
			open().use { db ->
				val notes = NoteRepositoryImpl(db.noteDao, context)
				val study = StudyRepository(db)
				val book = study.observeNotebooks().first().single()
				assertEquals("Redes y servicios", book.name)
				assertEquals("Preparar el repaso", book.objective)
				assertEquals(listOf("IP", "DNS básico", "Rutas"), book.topics.map { it.title })
				assertEquals(listOf(StudyStatus.REVIEWED, StudyStatus.PENDING, StudyStatus.STUDYING),
					book.topics.map { it.status })
				assertEquals(1, book.reviewedCount)
				assertEquals("DNS básico", book.nextTopic?.title)
				assertEquals(original, book.topics[0].notes.single().resolve(listOf(original)))
				assertEquals(original, book.topics[1].notes.single().resolve(listOf(original)))
				assertTrue(notes.observeLibrary().first().generalNotes.none { it.id == original.id })
				study.deleteTopic(book.topics[0].id)
				assertEquals(0, db.noteDao.studyLinkCount(book.topics[0].id))
				assertEquals(1, db.noteDao.studyLinkCount(book.topics[1].id))
				assertTrue(notes.observeLibrary().first().generalNotes.none { it.id == original.id })
				study.deleteNotebook(book.id)
				assertEquals(0, db.noteDao.studyLinkCount(book.topics[1].id))
				assertEquals(original, db.noteDao.getNoteById(41)!!.toNote())
				assertEquals(original, notes.observeLibrary().first().generalNotes.single { it.id == original.id })
			}
		} finally {
			context.deleteDatabase(name)
		}
	}

	@Test
	fun notesCanBelongToDifferentNotebooksAndDeletedNotesLeaveRemovableLinks() = runBlocking {
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
			val notes = NoteRepositoryImpl(db.noteDao, context)
			val study = StudyRepository(db)
			val id = notes.saveNote(Note(title = "Apunte", content = "Conceptos", timestamp = 10))
			val a = study.saveOutline(null, StudyOutline("A", topics = listOf("Alfa")))
			study.saveOutline(null, StudyOutline("B", topics = listOf("Beta")))
			val topics = study.observeNotebooks().first().map { it.topics.single() }
			topics.forEach { study.linkNote(it.id, id) }
			study.linkNote(topics.first().id, id)
			val links = study.observeNotebooks().first()
			assertTrue(links.all { it.topics.single().notes.size == 1 })
			val alpha = links.first { it.id == a }.topics.single()
			study.unlinkNote(alpha.id, alpha.notes.single())
			assertNotNull(notes.getNote(id))
			study.linkNote(alpha.id, id)
			// The sync engine applies remote deletions via the same DAO.
			db.noteDao.deleteNotes(listOf(id))
			val newId = notes.saveNote(Note(title = "Otra nota", content = "Otra cosa", timestamp = 20))
			assertEquals(id, newId)
			val available = notes.observeNotes().first()
			assertEquals(available, notes.observeLibrary().first().generalNotes)
			val books = study.observeNotebooks().first()
			assertTrue(books.all { it.topics.single().notes.single().resolve(available) == null })
			study.linkNote(alpha.id, newId)
			val withBoth = study.observeNotebooks().first().first { it.id == a }.topics.single()
			assertEquals(2, withBoth.notes.size)
			study.unlinkNote(alpha.id, withBoth.notes.single { it.resolve(available) == null })
			val current = study.observeNotebooks().first().first { it.id == a }.topics.single()
			assertEquals("Otra nota", current.notes.single().resolve(available)?.title)
		}
	}

	@Test
	fun newNoteAndLinkRollbackTogetherAndRetryDoesNotDuplicate() = runBlocking {
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
			val notes = NoteRepositoryImpl(db.noteDao, context)
			val study = StudyRepository(db)
			study.saveOutline(null, StudyOutline("Redes", topics = listOf("IP")))
			val topic = study.observeNotebooks().first().single().topics.single()
			val draft = Note(title = "Resumen", content = "Contenido", timestamp = 100)
			val sqlite = db.openHelper.writableDatabase
			sqlite.execSQL("CREATE TRIGGER reject_study_link BEFORE INSERT ON study_note_link BEGIN SELECT RAISE(ABORT, 'link failed'); END")
			try {
				notes.saveStudyNote(draft, topic.id, "editor-request")
				fail("The link insert should have failed")
			} catch (_: SQLiteConstraintException) {
				assertTrue(notes.observeNotes().first().isEmpty())
			}
			sqlite.execSQL("DROP TRIGGER reject_study_link")
			val id = notes.saveStudyNote(draft, topic.id, "editor-request")
			assertEquals(id, notes.saveStudyNote(draft.copy(title = "Resumen revisado", timestamp = 200),
				topic.id, "editor-request"))
			val saved = notes.observeNotes().first().single()
			val link = study.observeNotebooks().first().single().topics.single().notes.single()
			assertEquals(saved, link.resolve(listOf(saved)))
			assertEquals("Resumen revisado", saved.title)
		}
	}

	@OptIn(ExperimentalCoroutinesApi::class)
	@Test
	fun savingFromTheNativeEditorCreatesALibraryNoteAndLinksIt() = runBlocking {
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build().use { db ->
			val notes = NoteRepositoryImpl(db.noteDao, context)
			val study = StudyRepository(db)
			study.saveOutline(null, StudyOutline("Redes", topics = listOf("IP")))
			val topic = study.observeNotebooks().first().single().topics.single()
			Dispatchers.setMain(UnconfinedTestDispatcher())
			val editor = EditNoteViewModel(notes, SavedStateHandle(), null, false, topic.id)
			try {
				editor.onEvent(EditNoteEvent.EnteredTitle("Práctica de subnetting"))
				editor.onEvent(EditNoteEvent.EnteredContent("Ejercicios"))
				editor.saveAndClose()
				withTimeout(10_000) { editor.uiState.first { it.exitRequested } }
				val library = notes.observeNotes().first()
				assertTrue(notes.observeLibrary().first().generalNotes.isEmpty())
				val linked = study.observeNotebooks().first().single().topics.single().notes.single().resolve(library)
				assertEquals(library.single(), linked)
				assertEquals("Práctica de subnetting", linked?.title)
				assertEquals("Ejercicios", linked?.searchableText)
			} finally {
				editor.viewModelScope.cancel()
				Dispatchers.resetMain()
			}
		}
	}
}
