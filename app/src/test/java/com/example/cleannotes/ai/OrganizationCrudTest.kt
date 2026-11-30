package com.example.cleannotes.ai

import androidx.lifecycle.SavedStateHandle
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.ActionException
import com.example.cleannotes.ai.services.ActionExecutor
import com.example.cleannotes.ai.tools.ToolOutcome
import com.example.cleannotes.ai.tools.Workspace
import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent
import com.example.cleannotes.presentation.ui.edit_note.viewmodel.EditNoteViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Creating, reading, changing and deleting everything the assistant can organise. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OrganizationCrudTest {
	private val dispatcher = StandardTestDispatcher()
	private val world = AIWorld()
	private val repository = world.repository
	private val executor =
		ActionExecutor(repository, world.settings, world.applied, world.clock)
	private var counter = 0

	@Before fun setUp() = Dispatchers.setMain(dispatcher)

	@After fun tearDown() = Dispatchers.resetMain()

	private suspend fun tool(call: AIToolCall) =
		world.tools.execute(call, Workspace.load(repository, world.settings.value.value, NOW))

	private suspend fun proposed(call: AIToolCall): AIAction {
		val outcome = tool(call)
		assertTrue("$outcome", outcome is ToolOutcome.Proposal)
		return (outcome as ToolOutcome.Proposal).action
	}

	private suspend fun apply(action: AIAction) =
		executor.execute(ActionProposal("c${counter++}", action))

	private suspend fun perform(call: AIToolCall) = apply(proposed(call))

	private suspend fun refused(action: AIAction) {
		val writes = repository.writes
		val notes = repository.notes.toMap()
		val folders = repository.folders.value
		try {
			apply(action)
			fail("$action")
		} catch (_: ActionException) {}
		assertEquals(writes, repository.writes)
		assertEquals(notes, repository.notes)
		assertEquals(folders, repository.folders.value)
	}

	private fun document(id: Int) = repository.notes.getValue(id).document

	private fun blockNote(id: Int, vararg blocks: Block) {
		repository.notes[id] =
			Note(id, "Plan", NoteDocument(blocks = blocks.toList()).encode(), NOW)
		repository.publish()
	}

	private fun change(op: String, vararg values: Pair<String, Any>) =
		JsonObject(
			(listOf("op" to op) + values).associate { (key, value) ->
				key to
					when (value) {
						is Int -> JsonPrimitive(value)
						is Boolean -> JsonPrimitive(value)
						else -> JsonPrimitive(value.toString())
					}
			}
		)

	private fun edit(id: Int, vararg changes: JsonObject) =
		call("edit_note_content", "note_id" to id, "changes" to JsonArray(changes.toList()))

	@Test
	fun `notes and tasks are deleted only after confirmation`() = runTest {
		world.note(1, "Borrador", "texto")
		world.task(2, "Llamar", "2026-12-01T10:00")
		val note = proposed(call("delete_item", "id" to 1))
		val task = proposed(call("delete_item", "id" to 2))
		assertTrue(note.destructive && task.destructive)
		assertEquals(2, repository.notes.size)
		assertNull(apply(note))
		assertNull(apply(task))
		assertTrue(repository.notes.isEmpty())
		refused(note)
	}

	@Test
	fun `an item changed after the proposal is not deleted`() = runTest {
		world.note(1, "Borrador", "texto")
		val action = proposed(call("delete_item", "id" to 1))
		world.note(1, "Borrador", "texto nuevo e importante")
		refused(action)
	}

	@Test
	fun `deleting needs the permission for that kind of item`() = runTest {
		world.note(1, "Nota")
		world.task(2, "Tarea")
		val note = proposed(call("delete_item", "id" to 1))
		val task = proposed(call("delete_item", "id" to 2))
		world.settings.value.value = AISettings(enabled = true, allowTasks = true)
		refused(note)
		assertTrue(tool(call("delete_item", "id" to 1)) is ToolOutcome.Failure)
		world.settings.value.value = AISettings(enabled = true, allowNotes = true)
		refused(task)
		assertTrue(tool(call("delete_item", "id" to 2)) is ToolOutcome.Failure)
	}

	@Test
	fun `blocks are read with their numbers in pages`() = runTest {
		blockNote(
			1,
			*(1..90).map { textBlock("Línea $it", BlockType.CHECKLIST, id = "b$it") }.toTypedArray(),
		)
		val first = tool(call("get_note_blocks", "note_id" to 1)) as ToolOutcome.Data
		assertEquals(90, first.result["total_bloques"]!!.jsonPrimitive.int)
		assertEquals(40, first.result["bloques"]!!.jsonArray.size)
		assertEquals(41, first.result["siguiente"]!!.jsonPrimitive.int)
		val last =
			tool(call("get_note_blocks", "note_id" to 1, "from" to 81)) as ToolOutcome.Data
		val block = last.result["bloques"]!!.jsonArray.last().jsonObject
		assertEquals(90, block["n"]!!.jsonPrimitive.int)
		assertEquals("checklist", block["tipo"]!!.jsonPrimitive.content)
		assertEquals("Línea 90", block["texto"]!!.jsonPrimitive.content)
		assertNull(last.result["siguiente"])
	}

	@Test
	fun `blocks are rewritten added moved and deleted in one change`() = runTest {
		blockNote(
			1,
			textBlock("Compra", BlockType.HEADING1, id = "a"),
			textBlock("Leche", BlockType.CHECKLIST, id = "b"),
			textBlock("Sobra", id = "c"),
			textBlock("Pan", BlockType.CHECKLIST, id = "d"),
			textBlock(id = "e"),
		)
		val action =
			proposed(
				edit(
					1,
					change("update", "block" to 2, "checked" to true),
					change("delete", "block" to 3),
					change("insert", "after" to 3, "text" to "Huevos", "type" to "checklist"),
					change("insert", "after" to 3, "text" to "Fruta", "type" to "checklist"),
					change("move", "block" to 4, "after" to 0),
					change("insert", "text" to "Fin"),
				)
			)
		assertTrue(action.destructive)
		// A value the block already has is not part of the change.
		val marked = proposed(edit(1, change("update", "block" to 2, "checked" to true, "type" to "checklist")))
		assertNull((marked as AIAction.EditContent).edits.single().type)
		assertEquals(0, repository.writes)
		assertEquals(1, apply(action))
		val blocks = document(1).blocks!!
		assertEquals(
			listOf("Pan", "Compra", "Leche", "Huevos", "Fruta", "Fin", ""),
			blocks.map { it.text },
		)
		assertTrue(blocks.first { it.id == "b" }.checked)
		assertEquals(BlockType.HEADING1, blocks.first { it.id == "a" }.type)
	}

	@Test
	fun `editing an older note converts it and keeps what was not named`() = runTest {
		repository.notes[1] =
			Note(
				1,
				"Antigua",
				NoteDocument(
						text = "uno\ndos",
						checklist = listOf(CheckItem("x", "paso")),
						images = listOf("foto.jpg"),
						tags = listOf("casa"),
					)
					.encode(),
				NOW,
			)
		repository.publish()
		perform(edit(1, change("update", "block" to 2, "text" to "DOS")))
		val document = document(1)
		assertEquals(listOf("uno", "DOS", "paso", ""), document.blocks!!.map { it.text })
		assertEquals(listOf("foto.jpg"), document.imageNames)
		assertEquals(listOf("casa"), document.tags)
	}

	@Test
	fun `links survive a rewrite and an edited block is never overwritten`() = runTest {
		blockNote(
			1,
			textBlock(
				"Ver la web hoy",
				marks = listOf(TextMark(7, 10, MarkKind.LINK, url = "https://example.com")),
				id = "a",
			),
		)
		val rewrite = proposed(edit(1, change("update", "block" to 1, "text" to "La web, mañana")))
		val again = proposed(edit(1, change("delete", "block" to 1)))
		apply(rewrite)
		val block = document(1).blocks!!.single()
		assertEquals(TextMark(3, 6, MarkKind.LINK, url = "https://example.com"), block.marks.single())
		refused(again)
	}

	@Test
	fun `changes that make no sense are refused`() = runTest {
		blockNote(1, textBlock("uno", id = "a"), dividerBlock(id = "b"))
		world.task(2, "Tarea")
		listOf(
				edit(1),
				edit(1, change("update", "block" to 9, "text" to "x")),
				edit(1, change("update", "text" to "x")),
				edit(1, change("update", "block" to 1, "text" to "uno")),
				edit(1, change("update", "block" to 1, "checked" to true)),
				edit(1, change("update", "block" to 2, "text" to "x")),
				edit(1, change("insert")),
				edit(1, change("insert", "after" to 7, "text" to "x")),
				edit(1, change("destroy", "block" to 1)),
				edit(2, change("delete", "block" to 1)),
				call("get_note_blocks", "note_id" to 2),
			)
			.forEach { assertTrue("$it", tool(it) is ToolOutcome.Failure) }
		assertEquals(0, repository.writes)
	}

	@Test
	fun `folders are created renamed and deleted keeping their notes`() = runTest {
		assertNull(perform(call("create_folder", "folder" to "Estudio")))
		assertTrue(tool(call("create_folder", "folder" to "estudio ")) is ToolOutcome.Failure)
		world.note(1, "Apuntes", folder = repository.folders.value.single().id)
		perform(call("create_folder", "folder" to "Casa"))
		assertTrue(
			tool(call("rename_folder", "folder" to "Estudio", "new_name" to "casa"))
				is ToolOutcome.Failure
		)
		perform(call("rename_folder", "folder" to "estudio", "new_name" to "Facultad"))
		assertEquals(setOf("Facultad", "Casa"), repository.folders.value.map { it.name }.toSet())
		val delete = proposed(call("delete_folder", "folder" to "Facultad"))
		assertEquals(AIAction.DeleteFolder("Facultad", 1), delete)
		apply(delete)
		assertEquals(listOf("Casa"), repository.folders.value.map { it.name })
		assertNull(repository.notes.getValue(1).folderId)
		refused(delete)
	}

	@Test
	fun `tags and icons are set renamed and removed`() = runTest {
		world.note(1, "Uno")
		world.note(2, "Dos")
		listOf(1, 2).forEach {
			perform(
				call("update_note", "id" to it, "tags" to listOf("#Casa", "urgente", "casa"))
			)
		}
		assertEquals(listOf("Casa", "urgente"), document(1).tags)
		val listed = tool(call("list_folders")) as ToolOutcome.Data
		assertEquals(2, listed.result["etiquetas"]!!.jsonArray.size)
		val tagged = tool(call("list_notes", "tag" to "casa")) as ToolOutcome.Data
		assertEquals(2, tagged.result["total"]!!.jsonPrimitive.int)
		val rename = proposed(call("rename_tag", "tag" to "casa", "new_name" to "Hogar"))
		assertFalse(rename.destructive)
		assertEquals(setOf(1, 2), rename.affected)
		apply(rename)
		assertEquals(listOf("Hogar", "urgente"), document(2).tags)
		val remove = proposed(call("rename_tag", "tag" to "urgente", "new_name" to ""))
		assertTrue(remove.destructive)
		apply(remove)
		assertEquals(listOf("Hogar"), document(1).tags)
		perform(call("update_note", "id" to 1, "icon" to "🌱", "subtitle" to "Sub"))
		perform(
			call(
				"update_note",
				"id" to 1,
				"icon" to "",
				"subtitle" to "",
				"tags" to emptyList<String>(),
			)
		)
		assertEquals("", document(1).icon)
		assertEquals("", document(1).subtitle)
		assertTrue(document(1).tags.isEmpty())
		assertTrue(tool(call("update_note", "id" to 1, "icon" to "")) is ToolOutcome.Failure)
		assertTrue(tool(call("rename_tag", "tag" to "no", "new_name" to "x")) is ToolOutcome.Failure)
	}

	@Test
	fun `tasks change details and repetition and can be reopened`() = runTest {
		world.task(1, "Pagar", "2026-12-01T10:00")
		world.task(2, "Hecha", completed = true)
		world.note(3, "Nota", "cuerpo")
		perform(call("update_task", "id" to 1, "details" to "Alquiler", "repeat" to "month"))
		assertEquals("Alquiler", document(1).text)
		assertEquals("Alquiler", document(1).reminder!!.message)
		assertEquals("month", document(1).reminder!!.repeatUnit)
		perform(call("complete_task", "id" to 2, "reopen" to true))
		assertFalse(document(2).reminderCompleted)
		assertTrue(
			tool(call("complete_task", "id" to 2, "reopen" to true)) is ToolOutcome.Failure
		)
		perform(call("update_task", "id" to 3, "due" to "2026-12-02T09:00"))
		assertNotNull(document(3).reminder)
		assertEquals("cuerpo", document(3).text)
		listOf(
				call("update_task", "id" to 3, "details" to "x"),
				call("update_task", "id" to 2, "repeat" to "day"),
				call("update_task", "id" to 1, "clear_due" to true, "repeat" to "day"),
			)
			.forEach { assertTrue("$it", tool(it) is ToolOutcome.Failure) }
	}

	@Test
	fun `long lists are read page by page`() = runTest {
		(1..60).forEach { world.note(it, "Nota $it") }
		val first = tool(call("list_notes", "limit" to 50)) as ToolOutcome.Data
		assertEquals(50, first.result["siguiente_offset"]!!.jsonPrimitive.int)
		val rest =
			tool(call("list_notes", "limit" to 50, "offset" to 50)) as ToolOutcome.Data
		assertEquals(10, rest.result["resultados"]!!.jsonArray.size)
		assertNull(rest.result["siguiente_offset"])
	}

	@Test
	fun `an editor leaves a deleted note and never writes it again`() = runTest(dispatcher) {
		world.note(1, "Nota", "Antes")
		val editor = EditNoteViewModel(repository, SavedStateHandle(), 1, false)
		advanceUntilIdle()
		apply(proposed(call("delete_item", "id" to 1)))
		editor.reloadAfterExternalChange(setOf(1))
		advanceUntilIdle()
		assertTrue(editor.uiState.value.exitRequested)
		editor.onEvent(EditNoteEvent.EnteredTitle("Vuelve"))
		editor.flush()
		editor.saveAndClose()
		advanceUntilIdle()
		assertTrue(repository.notes.isEmpty())
	}

	@Test
	fun `a pending draft does not bring a deleted note back`() = runTest(dispatcher) {
		world.note(1, "Nota", "Antes")
		val editor = EditNoteViewModel(repository, SavedStateHandle(), 1, false)
		advanceUntilIdle()
		editor.onEvent(EditNoteEvent.EnteredTitle("Cambio sin guardar"))
		repository.deleteNotes(setOf(1))
		advanceUntilIdle()
		assertTrue(repository.notes.isEmpty())
		assertTrue(editor.uiState.value.exitRequested)
	}
}
