package com.example.cleannotes.ai

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.services.AICommand
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.presentation.study.StudyViewModel
import com.example.cleannotes.study.StudyNoteLink
import com.example.cleannotes.study.StudyNotebook
import com.example.cleannotes.study.StudyOutline
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.study.StudyStatus
import com.example.cleannotes.study.StudyTopic
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class StudyAITest {
	@Test
	fun appendRequiresPermissionAndOnlySendsAllowedNotebookFields() = runBlocking {
		val world = AIWorld(AISettings(enabled = true, saveHistory = true))
		world.note(11, "Título privado", "Cuerpo privado")
		world.task(12, "Tarea privada")
		val book = StudyNotebook("private-book-id", "Redes", "Practicar IP", listOf(
			StudyTopic("private-topic-id", "Dirección IP", StudyStatus.REVIEWED, listOf(StudyNoteLink(11, 99))),
		))
		val command = AICommand("Añade práctica", mode = AIMode.STUDY_OUTLINE, studyNotebook = book)
		assertEquals(AIErrorKind.PERMISSION_REQUIRED, world.service.run(command).toList().failure.kind)
		assertTrue(world.provider.requests.isEmpty())
		world.settings.update { it.copy(allowNotes = true, allowTasks = true) }
		world.provider.script += Step.Reply("""{"topics":[" direccion  IP ","Enrutamiento","enrutamiento"]}""")
		val outcome = world.service.run(command).toList().outcome
		assertEquals(listOf("Enrutamiento"), outcome.studyDraft!!.topics)
		assertTrue(outcome.proposals.isEmpty() && outcome.references.isEmpty())
		val request = world.provider.requests.single()
		assertEquals(1, request.messages.size)
		assertTrue(request.tools.isEmpty())
		assertNotNull(request.responseSchema)
		val payload = (request.messages.single() as AIMessage.User).text
		listOf("Redes", "Practicar IP", "Dirección IP", "Añade práctica").forEach { assertTrue(it in payload) }
		listOf("Título privado", "Cuerpo privado", "Tarea privada", "private-book-id", "private-topic-id",
			"REVIEWED", "noteId").forEach { assertFalse(it in payload) }
		assertTrue(world.conversation.messages(world.settings.value.value).isEmpty())
	}

	@Test
	fun invalidStructuredResponseFailsWithoutADraft() = runBlocking {
		val world = AIWorld(AISettings(enabled = true))
		world.provider.script += Step.Reply("""{"name":"Física","topics":[{"title":"Velocidad"}]}""")
		val result = world.service.run(AICommand("Aprender física", mode = AIMode.STUDY_OUTLINE)).toList()
		assertEquals(AIErrorKind.INVALID_OUTPUT, result.failure.kind)
		assertNull(result.failure.partial.studyDraft)
	}

	@Test
	fun draftsCanBeCancelledEditedAndConfirmedWithoutAlteringProgress() = runBlocking {
		val world = AIWorld(AISettings(enabled = true, allowNotes = true))
		val context = RuntimeEnvironment.getApplication()
		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		val repository = StudyRepository(db)
		Dispatchers.setMain(UnconfinedTestDispatcher())
		val vm = StudyViewModel(repository, world.repository, world.service, SavedStateHandle())
		try {
			withTimeout(10_000) { vm.state.first { !it.loading } }
			fun generate(notebookId: String?, step: Step) {
				vm.openAI(notebookId)
				vm.updateAI { it.copy(prompt = "Aprender redes") }
				world.provider.script += step
				vm.generate()
			}
			val response = Step.Reply("""{"name":"Propuesta","objective":"Repasar","topics":["IP","DNS"]}""")
			generate(null, Step.Hang())
			assertTrue(vm.state.value.ai.generating)
			vm.cancelGeneration()
			assertTrue(world.provider.cancelled)
			assertFalse(vm.state.value.ai.generating)
			vm.closeAI()
			generate(null, response)
			withTimeout(10_000) { vm.state.first { it.ai.ready } }
			assertTrue(repository.observeNotebooks().first().isEmpty())
			vm.closeAI()
			assertTrue(repository.observeNotebooks().first().isEmpty())
			assertFalse(vm.state.value.ai.ready)
			generate(null, response)
			withTimeout(10_000) { vm.state.first { it.ai.ready } }
			vm.updateAI { it.copy(name = "Redes", topics = "IP\nResolución DNS") }
			vm.saveAI()
			val created = withTimeout(10_000) { vm.state.first { !it.busy && it.notebook != null } }.notebook!!
			assertEquals("Redes", created.name)
			assertEquals(listOf("IP", "Resolución DNS"), created.topics.map { it.title })
			repository.setStatus(created.topics.first().id, StudyStatus.REVIEWED)
			generate(created.id, Step.Reply("""{"topics":["ip","Rutas"]}"""))
			withTimeout(10_000) { vm.state.first { it.ai.ready } }
			// A topic added while reviewing the draft is deduplicated against current storage.
			repository.saveOutline(created.id, StudyOutline(topics = listOf("Rutas")))
			vm.updateAI { it.copy(topics = "rutas\nSeguridad") }
			vm.saveAI()
			val updated = withTimeout(10_000) {
				vm.state.first { !it.busy && it.notebook?.topics?.size == 4 }
			}.notebook!!
			assertEquals(listOf("IP", "Resolución DNS", "Rutas", "Seguridad"), updated.topics.map { it.title })
			assertEquals(StudyStatus.REVIEWED, updated.topics.first().status)
			assertTrue(updated.topics.drop(1).all { it.status == StudyStatus.PENDING })
			assertFalse(vm.state.value.ai.open)
		} finally {
			vm.viewModelScope.cancel()
			db.close()
			Dispatchers.resetMain()
		}
	}
}
