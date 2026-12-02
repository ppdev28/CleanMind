package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.ActionException
import com.example.cleannotes.ai.services.ActionExecutor
import com.example.cleannotes.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ActionExecutorTest {
	private val world = AIWorld()
	private val repository = world.repository
	private val executor =
		ActionExecutor(repository, world.settings, world.applied, world.clock)
	private var counter = 0

	private fun proposal(action: AIAction) = ActionProposal("p${counter++}", action)

	private suspend fun apply(action: AIAction) =
		repository.notes.getValue(executor.execute(proposal(action))!!)

	private fun refused(action: AIAction) {
		val writes = repository.writes
		assertThrows(ActionException::class.java) {
			kotlinx.coroutines.runBlocking { executor.execute(proposal(action)) }
		}
		assertEquals(writes, repository.writes)
	}

	@Test
	fun `creates notes in existing or new folders`() = runTest {
		val first =
			apply(
				AIAction.CreateNote("Ideas", "Texto", "Proyecto", listOf("uno", " ", "dos"))
			)
		assertFalse(first.isReminder)
		assertEquals("Texto", first.document.text)
		assertEquals(listOf("uno", "dos"), first.document.checklist.map { it.text })
		val second = apply(AIAction.CreateNote("Más", folder = " proyecto "))
		assertEquals(first.folderId, second.folderId)
		assertEquals(1, repository.folders.value.size)
	}

	@Test
	fun `creates tasks as reminders with an optional date`() = runTest {
		val due = AIDates.parseDateTime("2026-12-01T10:00")!!
		val dated = apply(AIAction.CreateTask("Dentista", "Pedir cita", due, "week"))
		assertTrue(dated.isReminder)
		assertEquals(due, dated.document.reminder!!.at)
		assertEquals("week", dated.document.reminder!!.repeatUnit)
		val undated = apply(AIAction.CreateTask("Comprar"))
		assertNull(undated.document.reminder)
		assertTrue(undated.isPendingTask)
		refused(AIAction.CreateTask("Tarde", dueAt = NOW - 1))
		refused(AIAction.CreateTask("  "))
	}

	@Test
	fun `appends without touching existing content or formatting`() = runTest {
		val original =
			NoteDocument(
				text = "Negrita final  ",
				marks = listOf(TextMark(0, 7, "bold"), TextMark(8, 15, "italic")),
				images = listOf("foto.jpg"),
				checklist = listOf(CheckItem("a", "Paso uno", true)),
			)
		repository.notes[1] = Note(1, "Nota", original.encode(), 1, false, null)
		val updated = apply(AIAction.UpdateNote(1, "Título", "Sub", "Resumen"))
		assertEquals("Título", updated.title)
		assertEquals("Negrita final  \n\nResumen", updated.document.text)
		assertEquals(original.marks, updated.document.marks)
		assertEquals(original.images, updated.document.images)
		assertEquals(original.checklist, updated.document.checklist)
		assertEquals(NOW, updated.timestamp)
		val steps = apply(AIAction.AddSubtasks(1, listOf("paso UNO", "Paso dos")))
		assertEquals(listOf("Paso uno", "Paso dos"), steps.document.checklist.map { it.text })
		assertTrue(steps.document.checklist[0].done)
	}

	@Test
	fun `changes work on the latest version of the note`() = runTest {
		world.note(1, "Nota", "Original")
		val pending = proposal(AIAction.UpdateNote(1, appendText = "IA"))
		world.note(1, "Editada después", "Lo nuevo")
		val result = repository.notes.getValue(executor.execute(pending)!!)
		assertEquals("Editada después", result.title)
		assertEquals("Lo nuevo\n\nIA", result.document.text)
	}

	@Test
	fun `updates completes moves and pins`() = runTest {
		world.task(1, "Tarea", "2026-11-30T09:00")
		val due = AIDates.parseDateTime("2026-12-03T08:00")!!
		assertEquals(due, apply(AIAction.UpdateTask(1, dueAt = due)).document.reminder!!.at)
		assertNull(apply(AIAction.UpdateTask(1, clearDue = true)).document.reminder)
		assertTrue(apply(AIAction.CompleteTask(1)).document.reminderCompleted)
		world.note(2, "Nota")
		assertNotNull(apply(AIAction.MoveToFolder(2, "Casa")).folderId)
		assertNull(apply(AIAction.MoveToFolder(2, null)).folderId)
		assertTrue(apply(AIAction.SetPinned(2, true)).document.pinned)
	}

	@Test
	fun `a proposal is applied once however often it is confirmed`() = runTest {
		repository.writeDelay = 100
		val proposal = proposal(AIAction.CreateTask("Una vez"))
		val ids = List(5) { async { executor.execute(proposal) } }.awaitAll()
		assertEquals(1, ids.distinct().size)
		assertEquals(1, executor.execute(proposal).let { repository.notes.size })
		assertEquals(1, repository.writes)
		assertTrue(proposal.action in world.applied)
	}

	@Test
	fun `completing a repeating task advances it only once`() = runTest {
		repository.notes[1] =
			Note(
				1,
				"Diaria",
				NoteDocument(reminder = ReminderConfig(NOW - 1_000, repeatUnit = "day")).encode(),
				NOW,
				true,
			)
		val proposal = proposal(AIAction.CompleteTask(1))
		executor.execute(proposal)
		val next = repository.notes.getValue(1).document.reminder!!.at
		executor.execute(proposal)
		assertEquals(next, repository.notes.getValue(1).document.reminder!!.at)
		assertTrue(next > NOW)
	}

	@Test
	fun `a failed write can be retried`() = runTest {
		val proposal = proposal(AIAction.CreateNote("Reintento"))
		repository.failWrites = true
		assertThrows(ActionException::class.java) {
			kotlinx.coroutines.runBlocking { executor.execute(proposal) }
		}
		assertTrue(repository.notes.isEmpty())
		assertFalse(proposal.action in world.applied)
		repository.failWrites = false
		executor.execute(proposal)
		assertEquals(1, repository.notes.size)
	}

	@Test
	fun `a started write is completed and remembered even if cancelled`() = runTest {
		repository.writeDelay = 1_000
		val proposal = proposal(AIAction.CreateNote("En curso"))
		val job = launch { executor.execute(proposal) }
		advanceTimeBy(10)
		job.cancelAndJoin()
		executor.execute(proposal)
		assertEquals(1, repository.writes)
	}

	@Test
	fun `permissions and current state are checked again at execution`() = runTest {
		world.note(1, "Nota")
		world.task(2, "Tarea")
		world.settings.update { it.copy(allowNotes = false) }
		refused(AIAction.CreateNote("x"))
		refused(AIAction.UpdateNote(1, title = "x"))
		refused(AIAction.SetPinned(1, true))
		world.settings.update { it.copy(allowNotes = true, allowTasks = false) }
		refused(AIAction.CreateTask("x"))
		refused(AIAction.CompleteTask(2))
		world.settings.update { it.copy(allowTasks = true) }
		refused(AIAction.UpdateNote(99, title = "x"))
		refused(AIAction.UpdateNote(2, title = "x"))
		refused(AIAction.CompleteTask(1))
		world.settings.update { it.copy(enabled = false) }
		refused(AIAction.CreateNote("x"))
	}
}
