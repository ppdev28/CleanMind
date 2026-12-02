package com.example.cleannotes.mindunload

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.cleannotes.ai.AIWorld
import com.example.cleannotes.ai.MemoryStore
import com.example.cleannotes.ai.Step
import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.presentation.ui.mindunload.MindUnloadViewModel
import com.example.cleannotes.presentation.ui.mindunload.UnloadPhase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MindUnloadStorageTest {
	private val item = UnloadItem("t", UnloadType.TASK, "Llamar", "A la clínica", "Llamar",
		subtasks = listOf("Buscar el número"))
	private val idea = UnloadItem("i", UnloadType.IDEA, "Dibujar", "", "Dibujar")
	private val source = UnloadDraft(text = "Llamar.\nDibujar.", review = UnloadReview("review", items = listOf(item, idea)))

	@Test
	fun draftRoundTripsVerbatimWithReviewAndPendingWrite() = runBlocking {
		val storage = MemoryStore()
		val original = source.copy(text = "  Llamar\n\n🐱\n" + "x".repeat(90_000),
			pending = UnloadBatch(UnloadSaveMode.INDIVIDUAL, listOf("t")))
		MindUnloadDraftStore(storage).save(original)
		assertEquals(original, MindUnloadDraftStore(storage).load())
		MindUnloadDraftStore(storage).save(UnloadDraft())
		assertTrue(storage.files.isEmpty())
	}

	@Test
	fun originalSavesOfflineAndConcurrentRetriesCreateOnlyOneNote() = withRepository { repository, world ->
		world.settings.update { it.copy(enabled = false, allowNotes = false, allowTasks = false) }
		val first = ApplyMindUnload(repository, world.settings, world.clock)
		val second = ApplyMindUnload(repository, world.settings, world.clock)
		coroutineScope {
			listOf(async { first.original(source) }, async { second.original(source) }).awaitAll()
		}
		val saved = repository.observeNotes().first().single()
		assertFalse(saved.isReminder)
		assertEquals(source.text, saved.document.blocks!!.joinToString("\n") { it.text })
		assertTrue(world.provider.requests.isEmpty())
	}

	@Test
	fun groupedSaveUsesNativeBlocksFoldedOriginalAndValidatedReference() = withRepository { repository, world ->
		val oldId = repository.saveNote(Note(title = "Dibujar", content = "Original", timestamp = 42))
		val existing = repository.getNote(oldId)!!
		val linked = idea.copy(
			disposition = UnloadDisposition.LINK, targetId = oldId,
			relations = listOf(UnloadRelation(oldId, existing.title, existing.creationTimestamp(), false)),
		)
		val draft = source.copy(review = source.review!!.copy(items = listOf(item, linked)))
		val apply = ApplyMindUnload(repository, world.settings, world.clock)
		repeat(2) { apply.grouped(draft, listOf(item, linked), includeOriginal = true) }
		val notes = repository.observeNotes().first()
		assertEquals(2, notes.size)
		assertEquals(existing, repository.getNote(oldId))
		val blocks = notes.first().document.blocks!!
		assertTrue(blocks.any { it.type == BlockType.HEADING2 && it.text == "Tareas" })
		assertTrue(blocks.any { it.type == BlockType.CHECKLIST && it.text == "Llamar" })
		assertTrue(blocks.any { it.type == BlockType.CHECKLIST && it.text == "Buscar el número" })
		assertTrue(blocks.any { (it.content as? BlockContent.NoteReference)?.noteId == oldId })
		val folded = blocks.indexOfFirst { it.type == BlockType.TOGGLE && it.collapsed }
		assertEquals(draft.text, blocks.drop(folded + 1).joinToString("\n") { it.text })
	}

	@Test
	fun onlyAnExplicitFutureTimeCreatesAnAlert() = withRepository { repository, world ->
		val apply = ApplyMindUnload(repository, world.settings, world.clock)
		apply.item(source, item.copy(dueDate = "2026-12-01"))
		apply.item(source, item.copy(id = "r", type = UnloadType.REMINDER, title = "Cita", dueDate = "2026-12-01T10:00"))
		val notes = repository.observeNotes().first().associateBy { it.title }
		assertTrue(notes.values.all { it.isReminder })
		assertNull(notes.getValue("Llamar").document.reminder)
		assertEquals(AIDates.parseDateTime("2026-12-01T10:00"), notes.getValue("Cita").document.reminder!!.at)
	}

	@Test
	fun appendIsExplicitIdempotentAndRejectsRenamedTargets() = withRepository { repository, world ->
		val id = repository.saveNote(Note(title = "Ideas", content = "Primera idea", timestamp = 42))
		val existing = repository.getNote(id)!!
		val item = idea.copy(
			disposition = UnloadDisposition.APPEND, targetId = id,
			relations = listOf(UnloadRelation(id, existing.title, existing.creationTimestamp(), false)),
		)
		val apply = ApplyMindUnload(repository, world.settings, world.clock)
		repeat(2) { apply.item(source, item) }
		assertEquals("Primera idea\n\nDibujar", repository.getNote(id)!!.document.text)
		repository.saveNote(repository.getNote(id)!!.copy(title = "Renombrada"))
		var refused = false
		try {
			apply.item(source, item.copy(id = "other"))
		} catch (_: IllegalStateException) {
			refused = true
		}
		assertTrue(refused)
		assertEquals("Primera idea\n\nDibujar", repository.getNote(id)!!.document.text)
	}

	@OptIn(ExperimentalCoroutinesApi::class)
	@Test
	fun partialSaveKeepsOriginalAndFailedProposalAndCanResume() = runTest {
		Dispatchers.setMain(StandardTestDispatcher(testScheduler))
		try {
			testWithRepository { repository, world ->
				world.settings.update { it.copy(allowTasks = false) }
				val store = MindUnloadDraftStore(world.store)
				store.save(source)
				val model = model(store, repository, world)
				try {
					model.state.first { !it.loading }
					model.updateItem(idea.copy(title = "Dibujar un mapa", type = UnloadType.PROJECT))
					assertEquals(UnloadType.PROJECT, model.state.value.draft.review!!.items.last().type)
					model.save(UnloadSaveMode.INDIVIDUAL)
					val partial = model.state.first { it.phase == UnloadPhase.Error && !it.busy }
					assertEquals(1, partial.savedCount)
					assertEquals(source.text, store.load().text)
					assertEquals(listOf(item.id), store.load().review!!.items.map { it.id })
					assertEquals(listOf("Dibujar un mapa"), repository.observeNotes().first().map { it.title })
					world.settings.update { it.copy(allowTasks = true) }
					model.save(UnloadSaveMode.INDIVIDUAL)
					assertEquals(1, model.state.first { it.phase == UnloadPhase.Completed }.savedCount)
					assertEquals("", store.load().text)
					assertEquals(setOf("Llamar", "Dibujar un mapa"), repository.observeNotes().first().map { it.title }.toSet())
				} finally {
					model.viewModelScope.cancel()
				}
			}
		} finally {
			Dispatchers.resetMain()
		}
	}

	@OptIn(ExperimentalCoroutinesApi::class)
	@Test
	fun captureDebouncesFlushesOnExitAndSurvivesOfflineAndQuota() = runTest {
		Dispatchers.setMain(StandardTestDispatcher(testScheduler))
		try {
			testWithRepository { repository, world ->
				val store = MindUnloadDraftStore(world.store)
				val first = model(store, repository, world)
				try {
					first.state.first { !it.loading }
					first.editText("Una idea")
					advanceTimeBy(200)
					first.editText("Una idea\nOtra idea")
					assertEquals("", store.load().text)
					advanceTimeBy(351)
					runCurrent()
					assertEquals("Una idea\nOtra idea", store.load().text)

					first.editText("Texto final")
					var left = false
					first.leave { left = true }
					runCurrent()
					assertTrue(left)
				} finally {
					first.viewModelScope.cancel()
				}
				val reopened = model(store, repository, world)
				try {
					assertEquals("Texto final", reopened.state.first { !it.loading }.draft.text)
					world.provider.script += Step.Fail(AIException(AIErrorKind.NETWORK))
					reopened.organize(false)
					reopened.state.first { it.phase == UnloadPhase.Offline }
					world.provider.script += Step.Fail(AIException(AIErrorKind.QUOTA_EXHAUSTED))
					reopened.organize(false)
					reopened.state.first { it.phase == UnloadPhase.QuotaExceeded }
					assertEquals("Texto final", store.load().text)
					reopened.save(UnloadSaveMode.ORIGINAL)
					reopened.state.first { it.phase == UnloadPhase.Completed }
					assertEquals(1, repository.observeNotes().first().size)
				} finally {
					reopened.viewModelScope.cancel()
				}
			}
		} finally {
			Dispatchers.resetMain()
		}
	}

	private fun model(store: MindUnloadDraftStore, repository: NoteRepositoryImpl, world: AIWorld) =
		MindUnloadViewModel(
			store, AnalyzeMindUnloadUseCase(world.service, repository, world.clock),
			ApplyMindUnload(repository, world.settings, world.clock),
		)

	private fun withRepository(action: suspend (NoteRepositoryImpl, AIWorld) -> Unit) =
		runBlocking { testWithRepository(action) }

	private suspend fun testWithRepository(action: suspend (NoteRepositoryImpl, AIWorld) -> Unit) {
		val context = RuntimeEnvironment.getApplication()
		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		try {
			action(NoteRepositoryImpl(db.noteDao, context), AIWorld())
		} finally {
			db.close()
		}
	}
}
