package com.example.cleannotes.data

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.ai.AIWorld
import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.ActionProposal
import com.example.cleannotes.ai.services.ActionExecutor
import com.example.cleannotes.data.export.NoteExport
import com.example.cleannotes.data.repository.NoteBackups
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BlockStorageTest {
	private fun repository(test: suspend (NoteRepositoryImpl, NoteDatabase) -> Unit) = runBlocking {
		val context = RuntimeEnvironment.getApplication()
		val database = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		try {
			test(NoteRepositoryImpl(database.noteDao, context), database)
		} finally {
			database.close()
		}
	}

	@Test
	fun convertingAStoredNoteKeepsOneCopyOfTheOriginalAndPreservesItsDates() =
		repository { repository, _ ->
			val context = RuntimeEnvironment.getApplication()
			val folder = repository.createFolder("Trabajo")
			val legacy =
				NoteDocument("Texto antiguo", images = listOf("a.jpg"), subtitle = "Sub")
			val id =
				repository.saveNote(
					Note(title = "Nota", content = legacy.encode(), timestamp = 10, folderId = folder)
				)
			val original = repository.getNote(id)!!
			assertFalse(NoteBackups.file(context, id).exists())

			val upgraded = original.document.toBlockDocument()
			repository.saveNote(original.copy(content = upgraded.encode(), timestamp = 20))
			val saved = repository.getNote(id)!!
			assertEquals(upgraded, saved.document)
			assertEquals(folder, saved.folderId)
			assertEquals("Nota", saved.title)
			assertEquals(10L, saved.creationTimestamp())
			assertEquals(20L, saved.timestamp)
			assertEquals(original.content, NoteBackups.file(context, id).readText())

			repository.saveNote(
				saved.copy(content = saved.document.appendText("Más").encode(), timestamp = 30)
			)
			// The copy is a recovery point, not a history: it is never rewritten.
			assertEquals(original.content, NoteBackups.file(context, id).readText())

			repository.deleteNotes(setOf(id))
			assertFalse(NoteBackups.file(context, id).exists())
		}

	@Test
	fun newBlockNotesNeedNoCopy() = repository { repository, _ ->
		val context = RuntimeEnvironment.getApplication()
		val document = NoteDocument(blocks = listOf(textBlock("Nueva")))
		val id = repository.saveNote(Note(title = "N", content = document.encode(), timestamp = 1))
		repository.saveNote(repository.getNote(id)!!.copy(timestamp = 2))
		assertFalse(NoteBackups.file(context, id).exists())
	}

	@Test
	fun observingAnEditReusesOnlyUnchangedNotes() = repository { repository, _ ->
		val firstId = repository.saveNote(Note(title = "Primera", content = "Texto", timestamp = 1))
		val secondId = repository.saveNote(Note(title = "Segunda", content = "Texto", timestamp = 2))
		coroutineScope {
			val updates = repository.observeNotes().produceIn(this)
			try {
				val before = withTimeout(5_000) { updates.receive() }.associateBy { it.id }
				val unchanged = before.getValue(secondId)
				val document = unchanged.document
				val original = before.getValue(firstId)
				repository.saveNote(original.copy(title = "Editada", timestamp = 3))
				val after = withTimeout(5_000) { updates.receive() }
				assertEquals(listOf(firstId, secondId), after.map { it.id })
				assertEquals("Editada", after.first().title)
				assertNotSame(original, after.first())
				assertSame(unchanged, after.last())
				assertSame(document, after.last().document)
			} finally {
				updates.cancel()
			}
		}
	}

	@Test
	fun anUnreadableNoteIsNeverReplaced() = repository { repository, database ->
		val damaged = "\u001eCleanMind:document:2\n{\"blocks\":[{\"id\":"
		database.openHelper.writableDatabase.execSQL(
			"INSERT INTO note(id,title,content,timestamp,isReminder) VALUES (5,'Dañada',?,1,0)",
			arrayOf(damaged),
		)
		val stored = repository.getNote(5)!!
		var refused = false
		try {
			repository.saveNote(
				stored.copy(content = stored.document.copy(pinned = true).encode())
			)
		} catch (_: IllegalArgumentException) {
			refused = true
		}
		assertTrue(refused)
		assertEquals(damaged, repository.getNote(5)!!.content)
		// Saving it untouched keeps it byte for byte.
		repository.saveNote(stored.copy(title = "Renombrada"))
		assertEquals(damaged, repository.getNote(5)!!.content)
	}

	@Test
	fun theAssistantAppendsBlocksWithoutDisturbingExistingOnes() = runBlocking {
		val world = AIWorld()
		val executor =
			ActionExecutor(world.repository, world.settings, world.applied, world.clock)
		val blocks =
			listOf(
				textBlock("Intro", BlockType.HEADING1, id = "h"),
				textBlock("Paso uno", BlockType.CHECKLIST, checked = true, id = "c"),
				imageBlock("a.jpg", "i"),
				textBlock("", id = "empty"),
			)
		world.repository.notes[1] =
			Note(1, "Nota", NoteDocument(blocks = blocks).encode(), 1)
		executor.execute(ActionProposal("a", AIAction.UpdateNote(1, appendText = "Resumen\nFin")))
		executor.execute(
			ActionProposal("b", AIAction.AddSubtasks(1, listOf("paso uno", "Paso dos")))
		)
		val result = world.repository.notes.getValue(1).document
		assertEquals(blocks.dropLast(1), result.blocks!!.take(3))
		assertEquals(
			listOf("Resumen", "Fin", "Paso dos"),
			result.blocks!!.drop(3).map { it.text },
		)
		assertEquals(BlockType.CHECKLIST, result.blocks!!.last().type)
		assertEquals("", result.text)
		assertTrue(result.checklist.isEmpty())
	}

	@Test
	fun textExportFollowsTheOrderOfTheBlocks() {
		val output = java.io.ByteArrayOutputStream()
		NoteExport.write(
			RuntimeEnvironment.getApplication(),
			"Título",
			NoteDocument(
				subtitle = "Resumen",
				blocks =
					listOf(
						textBlock("Texto ágil"),
						textBlock("Hecho", BlockType.CHECKLIST, checked = true),
						referenceBlock(2, 3, "Otra"),
					),
			),
			false,
			output,
		)
		assertEquals("Título\n\nResumen\n\nTexto ágil\n☑ Hecho\n@Otra", output.toString("UTF-8"))
	}
}
