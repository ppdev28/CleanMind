package com.example.cleannotes.ai

import androidx.lifecycle.SavedStateHandle
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.ActionExecutor
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIScreenContext
import com.example.cleannotes.presentation.ui.ai.AICommandViewModel
import com.example.cleannotes.presentation.ui.ai.AISuggestion
import com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent
import com.example.cleannotes.presentation.ui.edit_note.viewmodel.EditNoteViewModel
import com.example.cleannotes.testing.FakeNoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AICommandViewModelTest {
	private val dispatcher = StandardTestDispatcher()
	private val world = AIWorld()
	private val screen = AIScreenContext()

	@Before fun setUp() = Dispatchers.setMain(dispatcher)

	@After fun tearDown() = Dispatchers.resetMain()

	private fun model() =
		AICommandViewModel(
			world.settings,
			world.service,
			ActionExecutor(world.repository, world.settings, world.applied, world.clock),
		)

	private fun test(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

	private suspend fun TestScope.proposed(model: AICommandViewModel, count: Int = 3) {
		world.provider.script +=
			Step.Reply(
				"",
				(1..count).map { call("create_task", "title" to "Tarea $it", id = "$it") },
			)
		world.provider.script += Step.Reply("Revisa la propuesta.")
		model.onInput("organiza")
		model.send(screen)
		advanceUntilIdle()
	}

	@Test
	fun `the entry point follows the enabled setting`() = test {
		val model = model()
		val seen = mutableListOf<Boolean>()
		val job = launch { model.enabled.collect { seen += it } }
		advanceUntilIdle()
		world.settings.update { it.copy(enabled = false) }
		advanceUntilIdle()
		assertEquals(false, seen.last())
		assertTrue(true in seen)
		job.cancel()
	}

	@Test
	fun `a finished answer clears the field and shows proposals`() = test {
		val model = model()
		proposed(model)
		val state = model.state.value
		assertFalse(state.running)
		assertEquals("", state.input)
		assertEquals("Revisa la propuesta.", state.response)
		assertEquals(3, state.proposals.size)
		assertEquals(0, world.repository.writes)
	}

	@Test
	fun `confirming a selection applies only that and marks it after storage`() = test {
		val model = model()
		proposed(model)
		val (first, second, third) = model.state.value.proposals
		model.toggle(second.id)
		model.edit(third.id, AIAction.CreateTask("Editada"))
		world.repository.writeDelay = 100
		val changes = mutableListOf<Set<Int>>()
		val job = launch { model.changes.collect { changes += it } }
		model.confirm(false)
		runCurrent()
		assertEquals(
			ProposalStatus.EXECUTING,
			model.state.value.proposals.first { it.id == first.id }.status,
		)
		// A second tap while applying changes nothing.
		model.confirm(false)
		model.confirm(true)
		model.discardAll()
		advanceUntilIdle()
		assertEquals(
			listOf("Tarea 1", "Editada"),
			world.repository.notes.values.map { it.title },
		)
		val byId = model.state.value.proposals.associateBy { it.id }
		assertEquals(ProposalStatus.DONE, byId.getValue(first.id).status)
		assertEquals(ProposalStatus.PENDING, byId.getValue(second.id).status)
		assertEquals(2, changes.size)
		model.confirm(true)
		advanceUntilIdle()
		model.confirm(true)
		advanceUntilIdle()
		assertEquals(3, world.repository.writes)
		job.cancel()
	}

	@Test
	fun `discarded proposals are never applied`() = test {
		val model = model()
		proposed(model)
		model.discard(model.state.value.proposals.first().id)
		assertEquals(2, model.state.value.proposals.size)
		model.discardAll()
		model.confirm(true)
		advanceUntilIdle()
		assertTrue(model.state.value.proposals.isEmpty())
		assertEquals(0, world.repository.writes)
	}

	@Test
	fun `a failed write is shown as failed and can be retried`() = test {
		val model = model()
		proposed(model, 2)
		world.repository.failOnWrite = 2
		model.confirm(true)
		advanceUntilIdle()
		val statuses = model.state.value.proposals.map { it.status }
		assertEquals(listOf(ProposalStatus.DONE, ProposalStatus.FAILED), statuses)
		assertNotNull(model.state.value.proposals.last().error)
		world.repository.failOnWrite = null
		model.confirm(false)
		advanceUntilIdle()
		assertTrue(model.state.value.proposals.all { it.status == ProposalStatus.DONE })
		assertEquals(2, world.repository.notes.size)
	}

	@Test
	fun `cancel stops generation and keeps what arrived`() = test {
		val model = model()
		world.provider.script += Step.Hang("Voy por")
		model.onInput("hola")
		model.send(screen)
		advanceUntilIdle()
		assertTrue(model.state.value.running)
		// Another send while running is ignored.
		model.send(screen)
		model.cancel()
		advanceUntilIdle()
		val state = model.state.value
		assertFalse(state.running)
		assertEquals("Voy por", state.response)
		assertEquals("hola", state.input)
		assertTrue(world.provider.cancelled)
		assertEquals(1, world.provider.requests.size)
	}

	@Test
	fun `retry after an error replaces the earlier proposals`() = test {
		val model = model()
		world.provider.script += Step.Reply("", listOf(call("create_note", "title" to "Idea")))
		world.provider.script += Step.Fail(AIException(AIErrorKind.NETWORK))
		model.onInput("anota")
		model.send(screen)
		advanceUntilIdle()
		assertEquals(AIErrorKind.NETWORK, model.state.value.error)
		assertEquals("anota", model.state.value.input)
		assertEquals(1, model.state.value.proposals.size)
		world.provider.script += Step.Reply("", listOf(call("create_note", "title" to "Idea")))
		world.provider.script += Step.Reply("Propuesta.")
		model.retry()
		advanceUntilIdle()
		assertNull(model.state.value.error)
		assertEquals(1, model.state.value.proposals.size)
	}

	@Test
	fun `suggestions run at once or only switch mode`() = test {
		val model = model()
		model.suggest(AISuggestion("Volcar", AIMode.BRAIN_DUMP, immediate = false), screen)
		assertEquals(AIMode.BRAIN_DUMP, model.state.value.mode)
		assertTrue(world.provider.requests.isEmpty())
		model.suggest(AISuggestion("Volcar", AIMode.BRAIN_DUMP, immediate = false), screen)
		assertEquals(AIMode.ASK, model.state.value.mode)
		world.provider.script += Step.Fail(AIException(AIErrorKind.NETWORK))
		model.suggest(AISuggestion("Resumir", AIMode.SUMMARIZE, "Resume esto"), screen)
		advanceUntilIdle()
		assertEquals(AIMode.ASK, model.state.value.mode)
		world.provider.requests.clear()
		world.provider.script += Step.Reply("Nada.")
		model.suggest(AISuggestion("Pendiente", AIMode.ASK, "¿Qué tengo?"), screen)
		advanceUntilIdle()
		assertTrue(world.provider.requests.single().sent().contains("¿Qué tengo?"))
		assertFalse(world.settings.settings.first().saveHistory)
	}

	private fun editor(repository: FakeNoteRepository, id: Int?) =
		EditNoteViewModel(repository, SavedStateHandle(), id, false)

	@Test
	fun `the editor stores its draft before the assistant reads it`() = test {
		world.note(1, "Nota", "Antes")
		val editor = editor(world.repository, 1)
		advanceUntilIdle()
		editor.onEvent(EditNoteEvent.EnteredTitle("Borrador"))
		var opened: Int? = null
		editor.saveForAssistant { opened = it }
		advanceUntilIdle()
		assertEquals(1, opened)
		assertEquals("Borrador", world.repository.notes.getValue(1).title)
	}

	@Test
	fun `the editor adopts applied changes so autosave cannot undo them`() = test {
		world.note(1, "Nota", "Antes")
		val editor = editor(world.repository, 1)
		advanceUntilIdle()
		val executor = ActionExecutor(world.repository, world.settings, world.applied, world.clock)
		executor.execute(ActionProposal("p", AIAction.UpdateNote(1, appendText = "De la IA")))
		editor.reloadAfterExternalChange(setOf(1))
		advanceUntilIdle()
		assertTrue(editor.uiState.value.content.contains("De la IA"))
		assertFalse(editor.uiState.value.hasChanges)
		editor.saveAndClose()
		advanceUntilIdle()
		assertTrue(world.repository.notes.getValue(1).document.text.contains("De la IA"))
	}

	@Test
	fun `an editor returning to the front adopts changes made meanwhile`() = test {
		world.note(1, "Nota", "Antes")
		val editor = editor(world.repository, 1)
		advanceUntilIdle()
		world.note(1, "Nota", "Cambiada por detrás")
		editor.refreshFromStorage()
		advanceUntilIdle()
		assertTrue(editor.uiState.value.content.contains("por detrás"))
		assertFalse(editor.uiState.value.hasChanges)
		assertEquals(0, world.repository.writes)
	}

	@Test
	fun `the editor never overwrites unsaved typing with a reload`() = test {
		world.note(1, "Nota", "Antes")
		val editor = editor(world.repository, 1)
		advanceUntilIdle()
		editor.onEvent(EditNoteEvent.EnteredTitle("Escribiendo"))
		editor.reloadAfterExternalChange(setOf(1))
		runCurrent()
		assertEquals("Escribiendo", editor.uiState.value.title)
		advanceUntilIdle()
		assertEquals("Escribiendo", world.repository.notes.getValue(1).title)
	}
}
