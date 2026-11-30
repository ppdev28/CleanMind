package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.providers.gemini.GeminiProtocol
import com.example.cleannotes.ai.services.*
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.*
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditorController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorAssistTest {
	private val dispatcher = StandardTestDispatcher()
	private val world = AIWorld()
	private val provider = world.provider

	@Before fun setUp() = Dispatchers.setMain(dispatcher)

	@After fun tearDown() = Dispatchers.resetMain()

	private fun reply(json: String) {
		provider.script += Step.Reply(json)
	}

	private suspend fun run(task: EditorTask, vararg lines: EditorLine, world: AIWorld = this.world) =
		world.service
			.run(
				AICommand(
					"",
					AIScreenContext(AIScreen.EDITOR, 1),
					AIMode.EDIT,
					edit = EditorRequest(task, lines.toList()),
				)
			)
			.toList()

	private val chosen = EditorLine("paragraph", "Texto elegido")

	@Test
	fun `only the chosen content leaves the device`() = runTest {
		world.note(1, "Título privado", "Resto privado de la nota")
		world.task(2, "Tarea privada", "2026-12-01T10:00")
		world.repository.createFolder("Carpeta privada")
		world.settings.update { it.copy(saveHistory = true) }
		reply("""{"blocks":[{"type":"paragraph","text":"Mejor"}]}""")
		val updates = run(EditorTask.IMPROVE, chosen)
		val request = provider.requests.single()
		assertTrue(request.sent().contains("Texto elegido"))
		assertFalse(request.sent().contains("privad"))
		assertTrue(request.tools.isEmpty())
		assertNotNull(request.responseSchema)
		assertEquals(
			EditorDraft.Lines(listOf(EditorLine("paragraph", "Mejor"))),
			updates.outcome.draft,
		)
		assertTrue(updates.outcome.proposals.isEmpty())
		// Nothing is written and nothing is remembered.
		assertEquals(0, world.repository.writes)
		assertTrue(world.conversation.messages(world.settings.value.value).isEmpty())
		assertEquals(15L, world.usage.usage.first().tokensToday)
	}

	@Test
	fun `permissions and limits apply before anything is sent`() = runTest {
		suspend fun refused(
			expected: AIErrorKind,
			settings: AISettings,
			vararg lines: EditorLine,
			key: Boolean = true,
		) {
			val world = AIWorld(settings, key)
			assertEquals(expected, run(EditorTask.IMPROVE, *lines, world = world).failure.kind)
			assertTrue(world.provider.requests.isEmpty())
		}
		val allowed = AISettings(enabled = true, allowNotes = true)
		refused(AIErrorKind.DISABLED, AISettings(allowNotes = true), chosen)
		refused(AIErrorKind.PERMISSION_REQUIRED, AISettings(enabled = true), chosen)
		refused(AIErrorKind.NOT_CONFIGURED, allowed, chosen, key = false)
		refused(AIErrorKind.EMPTY_INPUT, allowed, EditorLine("paragraph", "  "))
		refused(
			AIErrorKind.CONTENT_TOO_LONG,
			allowed,
			EditorLine("paragraph", "a".repeat(EditorAssist.MAX_CHARS + 1)),
		)
		refused(
			AIErrorKind.CONTENT_TOO_LONG,
			allowed,
			*Array(EditorAssist.MAX_LINES + 1) { chosen },
		)
	}

	@Test
	fun `answers outside the schema are refused`() = runTest {
		listOf(
				"no es json",
				"""{"otra":1}""",
				"""{"blocks":[{"type":"table","text":"x"}]}""",
				"""{"blocks":[]}""",
			)
			.forEach {
				reply(it)
				assertEquals(
					it,
					AIErrorKind.INVALID_OUTPUT,
					run(EditorTask.IMPROVE, chosen).failure.kind,
				)
			}
	}

	/** Gemini answers 400, "too many states", to a schema with long list limits. */
	@Test
	fun `no editor action sends a list limit that Gemini refuses`() = runTest {
		fun limits(schema: JsonElement): List<Int> =
			when (schema) {
				is JsonObject ->
					listOfNotNull((schema["maxItems"] as? JsonPrimitive)?.int) +
						schema.values.flatMap(::limits)
				is JsonArray -> schema.flatMap(::limits)
				else -> emptyList()
			}
		EditorTask.entries.forEach { task ->
			reply("""{"blocks":[],"title":"t","tags":["t"]}""")
			run(task, chosen)
			val body = GeminiProtocol.body(provider.requests.last())
			val sent = body["generationConfig"]!!.jsonObject["responseJsonSchema"]!!
			assertTrue(task.name, limits(sent).all { it <= 40 })
		}
	}

	@Test
	fun `a long answer is still accepted`() = runTest {
		val answer = List(120) { """{"type":"bullet","text":"Paso $it"}""" }.joinToString(",")
		reply("""{"blocks":[$answer]}""")
		val draft = run(EditorTask.ORGANIZE, chosen).outcome.draft as EditorDraft.Lines
		assertEquals(120, draft.lines.size)
	}

	@Test
	fun `titles and tags are separate drafts`() = runTest {
		reply("""{"title":"Plan del sábado"}""")
		assertEquals(
			EditorDraft.Title("Plan del sábado"),
			run(EditorTask.TITLE, chosen).outcome.draft,
		)
		reply("""{"tags":["#Casa","casa"," ocio "]}""")
		assertEquals(
			EditorDraft.Tags(listOf("Casa", "ocio")),
			run(EditorTask.TAGS, chosen).outcome.draft,
		)
	}

	@Test
	fun `no tasks found is an answer rather than an error`() = runTest {
		reply("""{"blocks":[]}""")
		val outcome = run(EditorTask.EXTRACT_TASKS, chosen).outcome
		assertNull(outcome.draft)
		assertEquals("No he encontrado tareas.", outcome.text)
	}

	@Test
	fun `provider failures keep the note untouched`() = runTest {
		provider.script += Step.Fail(AIException(AIErrorKind.TRUNCATED))
		assertEquals(AIErrorKind.TRUNCATED, run(EditorTask.IMPROVE, chosen).failure.kind)
	}

	@Test
	fun `the view model reports progress, drafts and errors and can cancel`() = runTest(dispatcher) {
		val viewModel = EditorAIViewModel(world.service)
		provider.script += Step.Hang()
		viewModel.run(EditorRequest(EditorTask.IMPROVE, listOf(chosen)), null)
		runCurrent()
		assertTrue(viewModel.state.value.running)
		viewModel.reset()
		advanceUntilIdle()
		assertTrue(provider.cancelled)
		assertEquals(EditorAIState(), viewModel.state.value)
		provider.script += Step.Fail(AIException(AIErrorKind.NETWORK))
		viewModel.run(EditorRequest(EditorTask.IMPROVE, listOf(chosen)), null)
		advanceUntilIdle()
		assertEquals(AIErrorKind.NETWORK, viewModel.state.value.error)
		reply("""{"blocks":[{"type":"paragraph","text":"Listo"}]}""")
		viewModel.retry()
		advanceUntilIdle()
		assertNotNull(viewModel.state.value.draft)
	}

	private val note =
		NoteDocument(
			blocks =
				listOf(
					textBlock("Plan", BlockType.HEADING1, id = "h"),
					textBlock(
						"llamar a @Ana mañana",
						marks =
							listOf(TextMark(9, 13, MarkKind.REFERENCE, 4, target = 40)),
						id = "a",
					),
					imageBlock("foto.jpg", "image"),
					textBlock("comprar pan", BlockType.CHECKLIST, checked = true, id = "b"),
					textBlock("", id = "empty"),
				)
		)

	private fun controller(): Pair<BlockEditorController, () -> List<Block>> {
		val controller = BlockEditorController(note)
		return controller to { controller.blocks }
	}

	private fun lines(vararg text: String) = text.map { EditorLine("paragraph", it) }

	@Test
	fun `each scope sends exactly its content`() {
		val (controller, _) = controller()
		controller.focusChanged("a", true)
		controller.selectionChanged("a", 0, 6)
		val targets = controller.aiTargets()
		assertEquals(listOf("llamar"), targets.getValue(AIScope.SELECTION).lines.map { it.text })
		assertEquals(
			listOf("llamar a @Ana mañana"),
			targets.getValue(AIScope.BLOCK).lines.map { it.text },
		)
		assertEquals(
			listOf("Plan", "llamar a @Ana mañana", "comprar pan"),
			targets.getValue(AIScope.NOTE).lines.map { it.text },
		)
		assertTrue(targets.getValue(AIScope.NOTE).lines.last().checked)
		controller.selectionChanged("a", 3, 3)
		assertFalse(AIScope.SELECTION in controller.aiTargets())
	}

	@Test
	fun `replacing the note keeps images and references and can be undone at once`() {
		val (controller, blocks) = controller()
		val target = controller.aiTargets().getValue(AIScope.NOTE)
		assertEquals(note.blocks, blocks())
		assertTrue(
			controller.applyDraft(
				target,
				listOf(
					EditorLine("heading2", "Plan de mañana"),
					EditorLine("checklist", "Llamar a @Ana"),
				),
				AIApply.REPLACE,
			)
		)
		assertEquals(
			listOf("Plan de mañana", "Llamar a @Ana", "", ""),
			blocks().map { it.text },
		)
		assertEquals("h", blocks().first().id)
		assertEquals(BlockType.IMAGE, blocks()[2].type)
		val reference = blocks()[1].marks.single()
		assertEquals(4, reference.value)
		assertEquals("@Ana", blocks()[1].text.substring(reference.start, reference.end))
		controller.undo()
		assertEquals(note.blocks, blocks())
		assertFalse(controller.canUndo)
	}

	@Test
	fun `replacing a selection changes only those words`() {
		val (controller, blocks) = controller()
		controller.focusChanged("a", true)
		controller.selectionChanged("a", 0, 6)
		val target = controller.aiTargets().getValue(AIScope.SELECTION)
		controller.applyDraft(target, listOf(EditorLine("heading1", "Telefonear")), AIApply.REPLACE)
		assertEquals("Telefonear a @Ana mañana", blocks()[1].text)
		assertEquals(BlockType.PARAGRAPH, blocks()[1].type)
		assertEquals(13, blocks()[1].marks.single().start)
	}

	@Test
	fun `insert below and add as new blocks leave the original alone`() {
		val (controller, blocks) = controller()
		controller.focusChanged("a", true)
		controller.selectionChanged("a", 0, 0)
		val target = controller.aiTargets().getValue(AIScope.BLOCK)
		controller.applyDraft(target, lines("Resumen"), AIApply.INSERT_BELOW)
		assertEquals(
			listOf("Plan", "llamar a @Ana mañana", "Resumen", "", "comprar pan", ""),
			blocks().map { it.text },
		)
		controller.applyDraft(target, lines("Final"), AIApply.APPEND)
		assertEquals(listOf("comprar pan", "Final", ""), blocks().takeLast(3).map { it.text })
		note.blocks!!.forEach { original -> assertTrue(original in blocks()) }
	}

	@Test
	fun `a draft is refused when its content has changed`() {
		val (controller, blocks) = controller()
		val target = controller.aiTargets().getValue(AIScope.NOTE)
		controller.delete("b")
		val changed = blocks()
		assertFalse(controller.applyDraft(target, lines("Tarde"), AIApply.REPLACE))
		assertEquals(changed, blocks())
	}
}
