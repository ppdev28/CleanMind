package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIScreen
import com.example.cleannotes.ai.services.AIScreenContext
import com.example.cleannotes.ai.services.AIUpdate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SmartFeaturesTest {
	private val world = AIWorld()
	private val provider = world.provider

	private fun answer(text: String) {
		provider.script += Step.Reply(text)
	}

	private fun editor(id: Int) = AIScreenContext(AIScreen.EDITOR, id)

	@Test
	fun `brain dump asks for structured output and proposes separate items`() = runTest {
		answer(
			"""{"summary":"Cuatro cosas","items":[
			{"kind":"task","title":"Comprar comida"},
			{"kind":"task","title":"Terminar el proyecto","due":"2026-11-30T09:00"},
			{"kind":"task","title":"Llamar al dentista","due":"2020-01-01T09:00"},
			{"kind":"note","title":"Ordenar habitación","checklist":["Cama","Mesa"],"folder":"Casa"}]}"""
		)
		val updates =
			world.run("comida, proyecto mañana, dentista, habitación", mode = AIMode.BRAIN_DUMP)
		val outcome = updates.outcome
		assertEquals("Cuatro cosas", outcome.text)
		assertEquals(4, outcome.proposals.size)
		val actions = outcome.proposals.map { it.action }
		assertEquals(AIAction.CreateTask("Comprar comida"), actions[0])
		assertEquals(
			AIDates.parseDateTime("2026-11-30T09:00"),
			(actions[1] as AIAction.CreateTask).dueAt,
		)
		assertNull((actions[2] as AIAction.CreateTask).dueAt)
		assertEquals(
			AIAction.CreateNote("Ordenar habitación", "", "Casa", listOf("Cama", "Mesa")),
			actions[3],
		)
		assertTrue(outcome.notice!!.contains("fechas"))
		assertEquals(0, world.repository.writes)
		val request = provider.requests.single()
		assertNotNull(request.responseSchema)
		assertTrue(request.tools.isEmpty())
		// Raw JSON is never streamed to the screen.
		assertTrue(updates.filterIsInstance<AIUpdate.Text>().isEmpty())
	}

	@Test
	fun `brain dump only proposes permitted kinds`() = runTest {
		world.settings.update { it.copy(allowTasks = false) }
		answer(
			"""{"items":[{"kind":"task","title":"Tarea"},{"kind":"note","title":"Nota"}]}"""
		)
		val outcome = world.run("cosas", mode = AIMode.BRAIN_DUMP).outcome
		assertEquals(listOf(AIAction.CreateNote("Nota")), outcome.proposals.map { it.action })
		assertNotNull(outcome.notice)
	}

	@Test
	fun `an overlong text is shortened instead of discarding the answer`() = runTest {
		answer("""{"items":[{"kind":"note","title":"${"t".repeat(300)}"}]}""")
		val proposal =
			world.run("x", mode = AIMode.BRAIN_DUMP).outcome.proposals.single()
		assertEquals(120, (proposal.action as AIAction.CreateNote).title.length)
	}

	@Test
	fun `malformed structured answers are rejected`() = runTest {
		listOf(
				"no es json",
				"[]",
				"{}",
				"""{"items":[{"kind":"deleteAll","title":"x"}]}""",
				"""{"items":[{"kind":"task"}]}""",
				"""{"items":"muchos"}""",
				"""{"items":[],"extra":1}""",
				"""{"items":[""",
			)
			.forEach {
				world.settings.update { settings -> settings.copy(requestsPerMinute = 30) }
				answer(it)
				val failure = world.run("x", mode = AIMode.BRAIN_DUMP).failure
				assertEquals(it, AIErrorKind.INVALID_OUTPUT, failure.kind)
				assertTrue(failure.partial.proposals.isEmpty())
			}
	}

	@Test
	fun `breakdown adds steps to a note or creates a list for a task`() = runTest {
		world.note(1, "Mudanza")
		world.task(2, "Declaración")
		val steps = """{"title":"x","steps":[{"text":"Buscar cajas","minutes":10}]}"""
		answer(steps)
		val note =
			world.run("", editor(1), AIMode.BREAKDOWN, stepMinutes = 10).outcome.proposals.single()
		assertEquals(AIAction.AddSubtasks(1, listOf("Buscar cajas (≈10 min)")), note.action)
		assertTrue(provider.requests.last().systemPrompt.contains("10 minutos"))
		answer(steps)
		val task = world.run("", editor(2), AIMode.BREAKDOWN).outcome.proposals.single()
		assertEquals("Pasos: Declaración", (task.action as AIAction.CreateNote).title)
		assertEquals(AIErrorKind.EMPTY_INPUT, world.run("", mode = AIMode.BREAKDOWN).failure.kind)
	}

	@Test
	fun `daily plan offers reminders unselected and ignores invented ids`() = runTest {
		world.task(1, "Informe")
		world.task(2, "Dentista", "2026-11-29T17:00")
		answer(
			"""{"day":"2026-11-29","intro":"Poco y claro","blocks":[
			{"task_id":1,"title":"x","start":"13:00","minutes":30},
			{"task_id":2,"title":"y","start":"17:00","minutes":20},
			{"task_id":999,"title":"Descanso","minutes":15}]}"""
		)
		val outcome = world.run("", mode = AIMode.PLAN_DAY).outcome
		val proposal = outcome.proposals.single()
		assertEquals(
			AIAction.UpdateTask(1, dueAt = AIDates.parseDateTime("2026-11-29T13:00")),
			proposal.action,
		)
		assertFalse(proposal.selected)
		assertTrue(outcome.text.contains("13:00 · Informe"))
		assertTrue(outcome.text.contains("Descanso"))
		assertEquals(listOf(1, 2), outcome.references.map { it.noteId })
	}

	@Test
	fun `priorities only list real pending tasks and change nothing`() = runTest {
		world.task(1, "Uno")
		world.task(2, "Dos", completed = true)
		answer(
			"""{"ordered":[{"task_id":2,"priority":"alta","reason":"a"},
			{"task_id":1,"priority":"media","reason":"b"},
			{"task_id":50,"priority":"baja","reason":"c"}]}"""
		)
		val outcome = world.run("", mode = AIMode.PRIORITIZE).outcome
		assertTrue(outcome.text.startsWith("1. Uno · media"))
		assertFalse(outcome.text.contains("Dos"))
		assertTrue(outcome.proposals.isEmpty())
		assertEquals(listOf(1), outcome.references.map { it.noteId })
	}

	@Test
	fun `empty planning is answered locally without spending quota`() = runTest {
		assertTrue(world.run("", mode = AIMode.PRIORITIZE).outcome.text.isNotBlank())
		assertTrue(world.run("", mode = AIMode.PLAN_DAY).outcome.text.isNotBlank())
		assertTrue(provider.requests.isEmpty())
	}

	@Test
	fun `summary streams and offers to append it unselected`() = runTest {
		world.note(1, "Reunión", "Mucho texto")
		answer("Idea principal.")
		val updates = world.run("", editor(1), AIMode.SUMMARIZE)
		assertTrue(updates.filterIsInstance<AIUpdate.Text>().isNotEmpty())
		val proposal = updates.outcome.proposals.single()
		assertFalse(proposal.selected)
		assertEquals(
			AIAction.UpdateNote(1, appendText = "Resumen:\nIdea principal."),
			proposal.action,
		)
		assertTrue(provider.requests.single().sent().contains("Mucho texto"))
		assertNull(provider.requests.single().responseSchema)
	}

	@Test
	fun `focused library features require their permission before sending`() = runTest {
		val closed = AIWorld(AISettings(enabled = true))
		closed.note(1, "Privada")
		AIMode.entries
			.filter { it != AIMode.ASK && it != AIMode.STUDY_OUTLINE }
			.forEach {
				assertEquals(
					it.name,
					AIErrorKind.PERMISSION_REQUIRED,
					closed.run("x", editor(1), it).failure.kind,
				)
			}
		assertTrue(closed.provider.requests.isEmpty())
	}
}
