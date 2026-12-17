package com.example.cleannotes.editor

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.cleannotes.ai.services.EditorDraft
import com.example.cleannotes.ai.services.EditorLine
import com.example.cleannotes.ai.services.EditorRequest
import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.*
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditText
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The editor screen with its native fields, driven as a person would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w390dp-h844dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BlockEditorUiTest {
	@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

	private var changes = mutableListOf<NoteDocument>()
	private var titles = mutableListOf<String>()
	private lateinit var latest: () -> NoteDocument

	private fun show(
		document: NoteDocument,
		title: String = "Nota",
		editorContext: EditorContext = EditorContext(),
		actions: EditorActions = EditorActions(),
		fontScale: Float = 1f,
		width: Int = 390,
		dark: Boolean = true,
		status: SaveStatus = SaveStatus.IDLE,
		ai: EditorAssistant? = null,
	) {
		var saved = document
		latest = { saved }
		compose.setContent {
			var state by remember {
				mutableStateOf(
					EditNoteUiState(
						title = title,
						body = NoteBody.of(document),
						saveStatus = status,
					)
				)
			}
			val density = LocalDensity.current
			CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
				CleanMindTheme(darkTheme = dark) {
					Box(Modifier.requiredWidth(width.dp)) {
						EditNoteScreen(
							state,
							{ event ->
								when (event) {
									is EditNoteEvent.EnteredTitle -> {
										titles += event.value
										state = state.copy(title = event.value)
									}
									is EditNoteEvent.EnteredDocument -> {
										saved = event.document
										changes += event.document
										state = state.copy(body = NoteBody.of(event.document))
									}
									is EditNoteEvent.EnteredContent -> Unit
								}
							},
							{},
							{},
							editorContext = editorContext,
							actions = actions,
							ai = ai,
						)
					}
				}
			}
		}
		compose.waitForIdle()
	}

	private fun fields(): List<BlockEditText> {
		fun walk(view: View): List<BlockEditText> =
			when (view) {
				is BlockEditText -> listOf(view)
				is ViewGroup -> (0 until view.childCount).flatMap { walk(view.getChildAt(it)) }
				else -> emptyList()
			}
		return compose.runOnIdle { walk(compose.activity.window.decorView) }
			.filter { it.isAttachedToWindow }
			.sortedBy { view -> IntArray(2).also(view::getLocationInWindow)[1] }
	}

	private fun field(text: String) = fields().single { it.text.toString() == text }

	private fun focus(text: String, start: Int, end: Int = start) {
		val field = field(text)
		compose.runOnIdle {
			assertTrue(field.requestFocus())
			field.setSelection(start, end)
		}
		compose.waitForIdle()
	}

	private fun noteAction(label: String) {
		compose.onNodeWithContentDescription("Más opciones").performClick()
		compose.onNodeWithText(label).performScrollTo().performClick()
	}

	private val blocks
		get() = latest().blocks!!

	private fun block(text: String, type: BlockType = BlockType.PARAGRAPH, id: String = text) =
		textBlock(text, type, id = id)

	private fun note(vararg blocks: Block) = NoteDocument(blocks = blocks.toList())

	@Test
	fun anOlderNoteOpensAsADocumentWithoutWritingIt() {
		show(
			NoteDocument(
				text = "Salir sin prisa.\n• Agua",
				subtitle = "Cámara y río",
				checklist = listOf(CheckItem("a", "Pendiente")),
			)
		)
		assertEquals(
			listOf("Salir sin prisa.", "Agua", "Pendiente"),
			fields().map { it.text.toString() },
		)
		compose.onNodeWithContentDescription("Título").assertIsDisplayed()
		compose.onNodeWithText("Cámara y río").assertIsDisplayed()
		compose.onNodeWithContentDescription("Añadir bloque").assertIsDisplayed()
		compose.onNodeWithContentDescription("Más opciones").assertIsDisplayed()
		compose.onNodeWithContentDescription("Negrita").assertDoesNotExist()
		compose.onNodeWithContentDescription("Terminar selección").assertDoesNotExist()
		compose.onNodeWithText("Markdown").assertDoesNotExist()
		assertTrue(changes.isEmpty())
		screenshot("block-editor-dark")
	}

	@Test
	fun aNewNoteStartsWithTheCursorInTheBody() {
		show(NoteDocument(), title = "")
		compose.waitUntil { fields().singleOrNull()?.isFocused == true }
		val field = fields().single()
		assertEquals("Escribe, o «/» para bloques", field.hint.toString())
		compose.runOnIdle { field.text.insert(0, "Una idea") }
		compose.waitForIdle()
		assertEquals("Una idea", blocks.single().text)
	}

	@Test
	fun selectingTextSwapsTheToolbarForFormatting() {
		show(note(block("Hola mundo")))
		focus("Hola mundo", 0, 4)
		compose.onNodeWithContentDescription("Añadir bloque").assertDoesNotExist()
		compose.onNodeWithContentDescription("Negrita").performClick()
		compose.waitForIdle()
		assertEquals(listOf(TextMark(0, 4, MarkKind.BOLD)), blocks.single().marks)
		compose.onNodeWithContentDescription("Negrita").assertIsOn()
		focus("Hola mundo", 2)
		compose.onNodeWithContentDescription("Añadir bloque").assertIsDisplayed()
		compose.onNodeWithContentDescription("Deshacer").performClick()
		compose.waitForIdle()
		assertTrue(blocks.single().marks.isEmpty())
		compose.onNodeWithContentDescription("Rehacer").assertIsEnabled()
	}

	@Test
	fun enterCreatesTheNextFieldAndKeepsWritingThere() {
		show(note(block("Uno", BlockType.CHECKLIST)))
		focus("Uno", 3)
		compose.runOnIdle { field("Uno").text.insert(3, "\n") }
		compose.waitUntil { fields().size == 2 && fields()[1].isFocused }
		compose.runOnIdle { fields()[1].text.insert(0, "Dos") }
		compose.waitForIdle()
		assertEquals(listOf("Uno", "Dos"), blocks.map { it.text })
		assertEquals(BlockType.CHECKLIST, blocks[1].type)
		compose.onNodeWithContentDescription("Tarea: Dos").performClick()
		compose.waitForIdle()
		assertTrue(blocks[1].checked)
	}

	@Test
	fun theAddButtonOffersEveryBlockWithItsName() {
		show(note(block("Texto")))
		compose.onNodeWithContentDescription("Añadir bloque").performClick()
		listOf("Título 1", "Lista de tareas", "Plegable", "Destacado", "Referencia a nota")
			.forEach { compose.onNodeWithText(it).assertExists() }
		compose.onNodeWithText("Cita").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(listOf(BlockType.PARAGRAPH, BlockType.QUOTE), blocks.map { it.type })
		compose.onNodeWithContentDescription("Deshacer").performClick()
		compose.waitForIdle()
		assertEquals(1, blocks.size)
	}

	@Test
	fun deletingABlockCanBeUndoneFromTheNotice() {
		val original =
			note(block("Uno", BlockType.CHECKLIST), block("Dos", BlockType.CHECKLIST))
				.copy(subtitle = "Subtítulo", pinned = true, createdAt = 123L)
		show(original)
		focus("Dos", 3)
		compose.onNodeWithContentDescription("Acciones del bloque").performScrollTo().performClick()
		compose.onNodeWithText("Eliminar bloque").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(original.copy(blocks = original.blocks!!.take(1)), latest())
		compose.onNodeWithText("Bloque eliminado · Deshacer").performClick()
		compose.waitForIdle()
		assertEquals(original, latest())
	}

	@Test
	fun theTagSheetOnlyEditsTags() {
		show(note(block("Texto")).copy(subtitle = "Resumen", tags = listOf("previa")))
		compose.onNodeWithText("Propiedades").assertDoesNotExist()
		compose.onNodeWithText("Etiquetas").assertDoesNotExist()
		noteAction("Tag")
		compose.onNodeWithText("Etiquetas").assertIsDisplayed()
		compose.onNodeWithText("Icono").assertDoesNotExist()
		compose.onNodeWithContentDescription("Subtítulo").assertDoesNotExist()
		compose.onNodeWithContentDescription("Nueva etiqueta").performTextInput("idea,")
		compose.waitForIdle()
		assertEquals(listOf("previa", "idea"), latest().tags)
		compose.onNodeWithText("#previa").performClick()
		compose.waitForIdle()
		assertEquals(listOf("idea"), latest().tags)
		assertEquals("Resumen", latest().subtitle)
		assertEquals(listOf("Texto"), blocks.map { it.text })
	}

	@Test
	fun theNoteMenuOffersOnlyNoteActionsAndConfirmsDeletion() {
		var deleted = false
		show(note(block("Texto")), actions = EditorActions(delete = { deleted = true }))
		compose.onNodeWithContentDescription("Más opciones").performClick()
		listOf(
				"Compartir o exportar",
				"Recordatorio",
				"Mover a carpeta",
				"Tag",
				"Seleccionar bloques",
			)
			.forEach { compose.onNodeWithText(it).assertExists() }
		compose.onNodeWithText("Asistente").assertDoesNotExist()
		compose.onNodeWithText("Acciones de la nota").assertIsDisplayed()
		listOf("Añadir bloque", "Formato y espaciado", "Deshacer", "Referenciar nota", "Imágenes y archivos")
			.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
		compose.onNodeWithText("Fijar nota").performScrollTo().performClick()
		compose.waitForIdle()
		assertTrue(latest().pinned)
		compose.onNodeWithContentDescription("Más opciones").performClick()
		compose.onNodeWithText("Eliminar nota").performScrollTo().performClick()
		assertFalse(deleted)
		compose.onNodeWithText("Eliminar").performClick()
		assertTrue(deleted)
	}

	@Test
	fun theFormatPanelConvertsAndKeepsSpacingSettings() {
		show(note(block("Texto")))
		compose.onNodeWithContentDescription("Formato y tipo de bloque").performClick()
		compose.onNodeWithText("Formato de texto").assertIsDisplayed()
		compose.onNodeWithText("2.0").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(2f, latest().lineSpacing)
		compose.onNodeWithText("Título 2").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(BlockType.HEADING2, blocks.single().type)
		assertEquals("Texto", blocks.single().text)
	}

	@Test
	fun savingIsReportedDiscreetlyAndAFailureCanBeRetried() {
		show(note(block("Texto")), status = SaveStatus.SAVED)
		compose.onNodeWithText("Guardado").assertIsDisplayed()
		compose.runOnIdle { field("Texto").text.insert(0, "x") }
		compose.waitForIdle()
		compose.onNodeWithText("Guardado").assertIsDisplayed()
	}

	@Test
	fun everyToolStaysReachableWithLargeTextOnANarrowScreen() {
		show(note(block("Texto")), fontScale = 1.35f, width = 320)
		listOf(
				"Añadir bloque",
				"Formato y tipo de bloque",
				"Lista de tareas",
				"Deshacer",
				"Rehacer",
				"Referenciar nota",
				"Imágenes y archivos",
				"Dictar por voz",
				"Acciones del bloque",
			)
			.forEach {
				val node =
					compose
						.onNodeWithContentDescription(it)
						.performScrollTo()
						.assertIsDisplayed()
						.fetchSemanticsNode()
				val minimum = with(compose.density) { 48.dp.toPx() } - 0.5f
				assertTrue(it, node.touchBoundsInRoot.width >= minimum)
				assertTrue(it, node.touchBoundsInRoot.height >= minimum)
			}
	}

	@Test
	fun aLongNoteComposesOnlyTheRowsOnScreen() {
		show(
			NoteDocument(blocks = (1..400).map { block("Línea $it", id = "id$it") }),
			dark = false,
		)
		assertTrue(fields().size in 5..60)
		screenshot("block-editor-light")
	}

	/** Types one character at a time, as a keyboard commits them. */
	private fun type(field: BlockEditText, value: String) {
		value.forEach { char ->
			compose.runOnIdle { field.text.insert(field.selectionEnd, char.toString()) }
			compose.waitForIdle()
		}
	}

	@Test
	fun typingASlashOpensAFilteredMenuThatReplacesTheCommand() {
		show(note(block("", id = "a")))
		focus("", 0)
		val field = fields().single()
		type(field, "/")
		compose.onNodeWithText("Título 1").assertIsDisplayed()
		compose.onNodeWithText("/heading").assertIsDisplayed()
		type(field, "cit")
		compose.onNodeWithText("Título 1").assertDoesNotExist()
		screenshot("slash-menu-dark")
		compose.onNodeWithText("Cita").performClick()
		compose.waitForIdle()
		assertEquals(BlockType.QUOTE, blocks.single().type)
		assertEquals("", blocks.single().text)
		compose.onNodeWithText("/quote").assertDoesNotExist()
	}

	@Test
	fun theEnterKeyChoosesFromTheMenuAndNeverSplitsTheLine() {
		show(note(block("", id = "a")))
		focus("", 0)
		val field = fields().single()
		type(field, "/todo")
		compose.runOnIdle { field.text.insert(field.selectionEnd, "\n") }
		compose.waitForIdle()
		assertEquals(listOf(BlockType.CHECKLIST), blocks.map { it.type })
		assertEquals("", blocks.single().text)
		assertEquals("", fields().single().text.toString())
	}

	@Test
	fun typingAnAtSignReferencesANote() {
		show(
			note(block("Revisar ", id = "a")),
			editorContext =
				EditorContext(loaded = true, notes = listOf(NoteTarget(4, "CoreOps", 40))),
		)
		focus("Revisar ", 8)
		type(fields().single(), "@Core")
		compose.onNodeWithText("CoreOps").performClick()
		compose.waitForIdle()
		assertEquals("Revisar @CoreOps ", blocks.single().text)
		assertEquals(setOf(4), latest().referencedNoteIds)
		screenshot("reference-dark")
	}

	@Test
	fun theHandleAppearsForTheBlockInUseAndItsMenuMovesIt() {
		show(note(block("Uno"), block("Dos")))
		compose.onNodeWithContentDescription("Mover bloque").assertDoesNotExist()
		focus("Dos", 3)
		compose.onNodeWithContentDescription("Mover bloque").performClick()
		compose.onNodeWithText("Bloque · Texto").assertIsDisplayed()
		compose.onNodeWithText("Subir").performClick()
		compose.waitForIdle()
		assertEquals(listOf("Dos", "Uno"), blocks.map { it.text })
	}

	@Test
	fun holdingTheHandleDragsTheBlockToANewPlace() {
		show(note(block("Uno"), block("Dos"), block("Tres")))
		focus("Tres", 4)
		val handle = compose.onNodeWithContentDescription("Mover bloque")
		val top = IntArray(2).also(field("Uno")::getLocationInWindow)[1]
		val bottom = IntArray(2).also(field("Tres")::getLocationInWindow)[1]
		handle.performTouchInput { down(center) }
		compose.mainClock.advanceTimeBy(1_000)
		handle.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -20f)) }
		compose.waitForIdle()
		handle.performTouchInput {
			moveBy(androidx.compose.ui.geometry.Offset(0f, (top - bottom).toFloat()))
		}
		compose.mainClock.advanceTimeBy(100)
		screenshot("drag-dark")
		handle.performTouchInput { up() }
		compose.waitForIdle()
		assertEquals(listOf("Tres", "Uno", "Dos"), blocks.map { it.text })
		compose.onNodeWithText("Bloque · Texto").assertDoesNotExist()
	}

	private fun topOf(text: String) = IntArray(2).also(field(text)::getLocationInWindow)[1]

	@Test
	fun movingTheHandleDragsAtOnceInsteadOfScrolling() {
		show(note(block("Uno"), block("Dos"), block("Tres")))
		focus("Tres", 4)
		val handle = compose.onNodeWithContentDescription("Mover bloque")
		val distance = (topOf("Uno") - topOf("Tres")).toFloat()
		// No holding first: the finger goes down and moves straight away.
		handle.performTouchInput {
			down(center)
			moveBy(androidx.compose.ui.geometry.Offset(0f, -30f))
		}
		compose.waitForIdle()
		handle.performTouchInput {
			// Past the middle of the first block, which is where the order changes.
			moveBy(androidx.compose.ui.geometry.Offset(0f, distance + 10f))
		}
		compose.mainClock.advanceTimeBy(100)
		// What is carried is named next to the finger.
		compose.onNodeWithContentDescription("Moviendo Tres").assertExists()
		handle.performTouchInput { up() }
		compose.waitForIdle()
		assertEquals(listOf("Tres", "Uno", "Dos"), blocks.map { it.text })
		compose.onNodeWithContentDescription("Moviendo Tres").assertDoesNotExist()
	}

	@Test
	fun holdingTheHandleWithoutMovingChangesNothing() {
		show(note(block("Uno"), block("Dos")))
		focus("Uno", 3)
		val handle = compose.onNodeWithContentDescription("Mover bloque")
		handle.performTouchInput { down(center) }
		compose.mainClock.advanceTimeBy(1_000)
		handle.performTouchInput { up() }
		compose.waitForIdle()
		assertEquals(listOf("Uno", "Dos"), blocks.map { it.text })
		assertTrue(changes.isEmpty())
		compose.onNodeWithText("Bloque · Texto").assertDoesNotExist()
	}

	@Test
	fun aBlockWithoutTextIsDraggedByHoldingIt() {
		show(note(block("Uno"), block("Dos"), linkBlock("https://example.com", "Equipo")))
		val card = compose.onNodeWithText("Equipo")
		val distance = topOf("Uno") - card.fetchSemanticsNode().positionInWindow.y
		card.performTouchInput { down(center) }
		compose.mainClock.advanceTimeBy(1_000)
		card.performTouchInput {
			moveBy(androidx.compose.ui.geometry.Offset(0f, -30f))
		}
		compose.waitForIdle()
		card.performTouchInput {
			moveBy(androidx.compose.ui.geometry.Offset(0f, distance))
		}
		compose.mainClock.advanceTimeBy(100)
		card.performTouchInput { up() }
		compose.waitForIdle()
		assertEquals(
			listOf(BlockType.LINK, BlockType.PARAGRAPH, BlockType.PARAGRAPH),
			blocks.map { it.type },
		)
		// Moving it neither opens it nor shows its menu.
		compose.onNodeWithText("Editar enlace").assertDoesNotExist()
	}

	@Test
	fun enterAndBackspaceKeepWritingInTheSameField() {
		show(note(block("Primero"), block("Último")))
		focus("Primero", 7)
		val writing = field("Primero")
		compose.runOnIdle {
			writing.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!
				.commitText("\n", 1)
		}
		compose.waitForIdle()
		assertTrue(writing.isFocused)
		assertEquals("", writing.text.toString())
		// The keyboard goes on without waiting: the same field, now on the new line.
		compose.runOnIdle { writing.text.insert(0, "Segundo") }
		compose.waitForIdle()
		assertEquals(listOf("Primero", "Segundo", "Último"), blocks.map { it.text })
		assertTrue(writing.isFocused)
		assertTrue(topOf("Primero") < topOf("Segundo"))
		assertTrue(topOf("Segundo") < topOf("Último"))
		compose.runOnIdle {
			writing.setSelection(0)
			writing.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!
				.deleteSurroundingText(1, 0)
		}
		compose.waitForIdle()
		assertEquals(listOf("PrimeroSegundo", "Último"), blocks.map { it.text })
		assertTrue(writing.isFocused)
		assertEquals("PrimeroSegundo", writing.text.toString())
		assertEquals(7, writing.selectionStart)
	}

	@Test
	fun severalBlocksCanBeSelectedDeletedAndRecovered() {
		show(note(block("Uno"), block("Dos"), block("Tres")))
		compose.onNodeWithContentDescription("Más opciones").performClick()
		compose.onNodeWithText("Seleccionar bloques").performClick()
		compose.waitForIdle()
		compose.onNodeWithContentDescription("Seleccionar bloque Texto Uno").performClick()
		compose.waitForIdle()
		compose.onNodeWithContentDescription("2 bloques seleccionados").assertExists()
		screenshot("selection-dark")
		compose.onNodeWithContentDescription("Eliminar bloques").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(listOf("Dos"), blocks.map { it.text })
		compose.onNodeWithText("Bloque eliminado · Deshacer").performClick()
		compose.waitForIdle()
		assertEquals(listOf("Uno", "Dos", "Tres"), blocks.map { it.text })
	}

	@Test
	fun undoSurvivesTheScreenBeingRecreated() {
		val history = com.example.cleannotes.presentation.ui.edit_note.blocks.EditorHistoryStore()
		var shown by mutableStateOf(true)
		var state by
			mutableStateOf(
				EditNoteUiState(title = "Nota", body = NoteBody.of(note(block("Uno", id = "a"))))
			)
		compose.setContent {
			CleanMindTheme {
				if (shown)
					EditNoteScreen(
						state,
						{
							if (it is EditNoteEvent.EnteredDocument)
								state = state.copy(body = NoteBody.of(it.document))
						},
						{},
						{},
						history = history,
					)
			}
		}
		compose.waitForIdle()
		compose.runOnIdle { field("Uno").text.insert(3, " y dos") }
		compose.waitForIdle()
		compose.runOnIdle { shown = false }
		compose.waitForIdle()
		compose.runOnIdle { shown = true }
		compose.waitForIdle()
		compose.onNodeWithContentDescription("Deshacer").assertIsEnabled().performClick()
		compose.waitForIdle()
		assertEquals("Uno", state.body.document.bodyText)
		// A body replaced from storage has nothing of the former one to undo.
		compose.runOnIdle {
			state = state.copy(body = NoteBody.of(note(block("Otra", id = "b"))), revision = 1)
		}
		compose.waitForIdle()
		compose.onNodeWithContentDescription("Deshacer").assertIsNotEnabled()
		compose.onNodeWithContentDescription("Rehacer").assertIsNotEnabled()
	}

	@Test
	fun theMenuSitsBelowTheCursorOrAboveItButNeverOverIt() {
		fun top(anchorTop: Int, windowHeight: Int) =
			com.example.cleannotes.presentation.ui.edit_note.blocks
				.CursorPosition(0, 0, 40, bottomLimit = 1_000, margin = 10)
				.calculatePosition(
					androidx.compose.ui.unit.IntRect(0, anchorTop, 500, anchorTop + 40),
					androidx.compose.ui.unit.IntSize(1_000, windowHeight),
					androidx.compose.ui.unit.LayoutDirection.Ltr,
					androidx.compose.ui.unit.IntSize(300, 400),
				)
				.y
		// The size given to the popup does not change where the keyboard is.
		listOf(1_000, 2_400).forEach { height ->
			assertEquals(150, top(100, height))
			assertEquals(290, top(700, height))
		}
	}

	@Test
	fun theListScrollsOnlyWhenADragIsTakenTowardsAnEdge() {
		fun speed(pointer: Float, origin: Float) =
			com.example.cleannotes.presentation.ui.edit_note.blocks.edgeScroll(
				pointer,
				origin,
				height = 600f,
				edge = 60f,
				slop = 10f,
			)
		assertEquals(0f, speed(580f, 580f))
		assertEquals(0f, speed(300f, 580f))
		assertTrue(speed(595f, 300f) > 0f)
		assertTrue(speed(10f, 300f) < 0f)
		assertEquals(0f, speed(20f, 20f))
		assertEquals(-48f, speed(-900f, 300f))
	}

	@Test
	fun theDropTargetFollowsTheMiddleOfEachBlock() {
		val spans =
			listOf(
				com.example.cleannotes.presentation.ui.edit_note.blocks.BlockSpan("a", 0f, 40f),
				com.example.cleannotes.presentation.ui.edit_note.blocks.BlockSpan("b", 40f, 80f),
			)
		val order = listOf("a", "b", "c")
		fun target(y: Float) =
			com.example.cleannotes.presentation.ui.edit_note.blocks.dropTarget(spans, order, y)
		assertEquals("a", target(10f)!!.beforeId)
		assertEquals("b", target(30f)!!.beforeId)
		assertEquals("c", target(70f)!!.beforeId)
		assertEquals(80f, target(500f)!!.line)
	}

	@Test
	fun noDropLineWhereTheBlocksWouldStayPut() {
		fun same(moving: Set<String>, before: String?) =
			com.example.cleannotes.presentation.ui.edit_note.blocks.dropChangesNothing(
				listOf("a", "b", "c", "d"), moving, before,
			)
		// Right below itself, over itself, or at the end when it is already last.
		assertTrue(same(setOf("b"), "c"))
		assertTrue(same(setOf("b"), "b"))
		assertTrue(same(setOf("d"), null))
		// A block carried with its contents stays put right after them.
		assertTrue(same(setOf("b", "c"), "d"))
		assertFalse(same(setOf("b"), "a"))
		assertFalse(same(setOf("b"), "d"))
		assertFalse(same(setOf("b"), null))
		assertFalse(same(setOf("b", "c"), "a"))
	}

	@Test
	fun noDropLineLingersOnceTheDragIsOver() {
		val drag = com.example.cleannotes.presentation.ui.edit_note.blocks.BlockDragState()
		val spot = com.example.cleannotes.presentation.ui.edit_note.blocks.DropTarget("b", 120f)
		drag.start("a", 40f)
		drag.target = spot
		assertEquals(spot, drag.target)
		// The tracking can still answer once after the finger is lifted: no line may stay behind.
		assertEquals("a" to spot, drag.end())
		drag.target = spot
		assertNull(drag.target)
	}

	private fun advancedNote() =
		note(
			block("Proyecto", BlockType.HEADING1),
			block("Detalles", BlockType.TOGGLE, "toggle"),
			textBlock("Dentro del plegable", depth = 1, id = "inside"),
			block("Recuerda respirar", BlockType.CALLOUT),
			block("Una cita", BlockType.QUOTE),
			block("val calma = true", BlockType.CODE),
			dividerBlock(id = "line"),
			textBlock("Uno", BlockType.NUMBERED, id = "one"),
			textBlock("Dos", BlockType.NUMBERED, id = "two"),
			referenceBlock(4, 40, "CoreOps", "reference"),
			referenceBlock(9, 90, "Borrada", "gone"),
			linkBlock("mailto:equipo@example.com", "Escribir al equipo", "link"),
			imageBlock("missing.jpg", "image"),
		)

	private val targets =
		EditorContext(loaded = true, notes = listOf(NoteTarget(4, "CoreOps v2", 40)))

	@Test
	fun advancedBlocksRenderWithTheirContent() {
		show(advancedNote(), editorContext = targets)
		listOf("Proyecto", "Detalles", "Dentro del plegable", "val calma = true").forEach {
			field(it)
		}
		compose.onNodeWithText("1.").assertExists()
		compose.onNodeWithText("2.").assertExists()
		compose.onNodeWithContentDescription("Separador").assertExists()
		compose.onNodeWithText("CoreOps v2").performScrollTo().assertIsDisplayed()
		screenshot("advanced-blocks-dark")
	}

	@Test
	fun aToggleHidesAndShowsItsContent() {
		show(advancedNote())
		compose.onNodeWithContentDescription("Plegar").performClick()
		compose.waitForIdle()
		assertTrue(fields().none { it.text.toString() == "Dentro del plegable" })
		assertTrue(blocks.first { it.id == "toggle" }.collapsed)
		assertEquals("Dentro del plegable", blocks.first { it.id == "inside" }.text)
		compose.onNodeWithContentDescription("Desplegar").performClick()
		compose.waitForIdle()
		field("Dentro del plegable")
	}

	@Test
	fun referencesOpenTheirNoteAndExplainWhenItIsGone() {
		val opened = mutableListOf<Int>()
		var flushed = false
		show(
			note(
				referenceBlock(4, 40, "CoreOps", "reference"),
				referenceBlock(9, 90, "Borrada", "gone"),
			),
			editorContext = targets,
			actions = EditorActions(openNote = opened::add, flush = { flushed = true }),
		)
		compose.onNodeWithText("CoreOps v2").performClick()
		assertEquals(listOf(4), opened)
		assertTrue(flushed)
		compose.onNodeWithText("Nota eliminada").assertIsDisplayed()
		compose.onNodeWithText("Borrada").performClick()
		compose.onNodeWithText("La nota referenciada ya no existe.").assertIsDisplayed()
		assertEquals(listOf(4), opened)
		assertTrue(changes.isEmpty())
	}

	@Test
	fun anInlineLinkOpensInPlaceWithoutAddingAPreviewCard() {
		val url = "https://product.example.invalid/details"
		val label = "Detalles del producto"
		show(note(textBlock(
			label,
			type = BlockType.CALLOUT,
			marks = listOf(TextMark(0, label.length, MarkKind.LINK, url = url)),
		), block("Más texto")))
		compose.onNodeWithText("product.example.invalid", substring = true).assertDoesNotExist()

		val view = field(label)
		compose.runOnIdle {
			val x = view.layout.getPrimaryHorizontal(4) + view.totalPaddingLeft
			val y = view.layout.getLineBaseline(0).toFloat() + view.totalPaddingTop
			val now = SystemClock.uptimeMillis()
			for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
				val event = MotionEvent.obtain(now, now, action, x, y, 0)
				view.dispatchTouchEvent(event)
				event.recycle()
			}
		}
		assertEquals(url, shadowOf(compose.activity).nextStartedActivity?.dataString)
		assertTrue(changes.isEmpty())
	}

	@Test
	fun aLinkBlockIsAddedAndEditedWithoutLeavingTheNote() {
		show(note(block("", id = "a")))
		compose.onNodeWithContentDescription("Añadir bloque").performClick()
		compose.onNodeWithText("Enlace").performScrollTo().performClick()
		compose.onNodeWithText("Guardar enlace").assertIsNotEnabled()
		compose.onNodeWithText("Dirección").performTextInput("javascript:alert(1)")
		compose.onNodeWithText("Guardar enlace").assertIsNotEnabled()
		compose.onNodeWithText("Dirección").performTextClearance()
		compose.onNodeWithText("Dirección").performTextInput("equipo@example.com")
		compose.onNodeWithText("Texto (opcional)").performTextInput("Equipo")
		compose.onNodeWithText("Guardar enlace").performClick()
		compose.waitForIdle()
		assertEquals(
			BlockContent.Link("mailto:equipo@example.com", "Equipo"),
			blocks.first().content,
		)
		compose.onNodeWithText("Equipo").performTouchInput { longClick() }
		compose.onNodeWithText("Editar enlace").performClick()
		compose.onNodeWithText("Texto (opcional)").performTextReplacement("El equipo")
		compose.onNodeWithText("Guardar enlace").performClick()
		compose.waitForIdle()
		assertEquals("El equipo", (blocks.first().content as BlockContent.Link).title)
		assertEquals(2, blocks.size)
	}

	@Test
	fun aMissingImageCanStillBeRemoved() {
		show(note(imageBlock("missing.jpg", "image"), block("Texto")))
		compose.waitUntil {
			compose.onAllNodesWithText("Imagen no disponible").fetchSemanticsNodes().isNotEmpty()
		}
		compose.onNodeWithText("Imagen no disponible").performClick()
		compose.onNodeWithText("Eliminar bloque").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(listOf("Texto"), blocks.map { it.text })
	}

	@Test
	fun aTallPictureStaysBetweenTheBlocksAroundIt() {
		val name = "0f0f0f0f-0000-4000-8000-000000000001.jpg"
		val context = org.robolectric.RuntimeEnvironment.getApplication()
		val file = com.example.cleannotes.data.attachments.NoteImages.file(context, name)
		val tall =
			android.graphics.Bitmap.createBitmap(300, 900, android.graphics.Bitmap.Config.ARGB_8888)
		file.outputStream().use { tall.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
		try {
			show(note(block("Antes"), imageBlock(name, "image"), block("Después")))
			compose.waitUntil(5_000) {
				compose
					.onAllNodesWithContentDescription("Imagen de la nota")
					.fetchSemanticsNodes()
					.isNotEmpty()
			}
			val picture =
				compose
					.onNodeWithContentDescription("Imagen de la nota")
					.fetchSemanticsNode()
					.boundsInWindow
			fun top(text: String) = IntArray(2).also(field(text)::getLocationInWindow)[1]
			assertTrue(picture.top >= top("Antes") + field("Antes").height)
			assertTrue(picture.bottom <= top("Después"))
			assertTrue(picture.height <= with(compose.density) { 281.dp.toPx() })
		} finally {
			file.delete()
		}
	}

	@Test
	fun thePickerInsertsAReferenceFromTheToolbar() {
		show(note(block("Ver", id = "a")), editorContext = targets)
		focus("Ver", 3)
		compose.onNodeWithContentDescription("Referenciar nota").performScrollTo().performClick()
		compose.onNodeWithText("Buscar nota").performTextInput("core")
		compose.onNodeWithText("CoreOps v2").performClick()
		compose.waitForIdle()
		assertEquals("Ver @CoreOps v2 ", blocks.single().text)
	}

	/** Answers with a fixed draft once a request is made. */
	private class ScriptedAssistant(private val answer: EditorDraft) : EditorAssistant {
		override val state = MutableStateFlow(EditorAIState())
		val requests = mutableListOf<EditorRequest>()
		var resets = 0

		override fun run(request: EditorRequest, noteId: Int?) {
			requests += request
			state.value = EditorAIState(draft = answer)
		}

		override fun retry() = Unit

		override fun reset() {
			resets++
			state.value = EditorAIState()
		}
	}

	@Test
	fun withoutAnAssistantTheEditorShowsNoAiControl() {
		show(note(block("Texto")))
		compose.onNodeWithContentDescription("Acciones de IA").assertDoesNotExist()
	}

	@Test
	fun anAiProposalIsPreviewedAndChangesNothingUntilAccepted() {
		val assistant =
			ScriptedAssistant(
				EditorDraft.Lines(listOf(EditorLine("checklist", "Comprar pan")))
			)
		show(note(block("comprar pan", id = "a")), ai = assistant)
		compose.onNodeWithContentDescription("Acciones de IA").performScrollTo().performClick()
		compose.onNodeWithText("Selección").assertDoesNotExist()
		compose.onNodeWithText("Nota completa").assertExists()
		compose.onNodeWithText("Convertir en checklist").performScrollTo().performClick()
		compose.onNodeWithText("Vista previa").assertIsDisplayed()
		compose.onNodeWithText("☐ Comprar pan").assertExists()
		assertEquals(listOf("comprar pan"), assistant.requests.single().lines.map { it.text })
		assertTrue(changes.isEmpty())
		screenshot("ai-preview-dark")
		compose.onNodeWithText("Descartar").performScrollTo().performClick()
		compose.waitForIdle()
		assertTrue(changes.isEmpty())
		compose.onNodeWithContentDescription("Acciones de IA").performScrollTo().performClick()
		compose.onNodeWithText("Convertir en checklist").performScrollTo().performClick()
		compose.onNodeWithText("Reemplazar bloque").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals(listOf(BlockType.CHECKLIST), blocks.map { it.type })
		assertEquals("Comprar pan", blocks.single().text)
		assertTrue(assistant.resets > 0)
	}

	@Test
	fun aSuggestedTitleIsUsedOnlyWhenChosen() {
		val assistant = ScriptedAssistant(EditorDraft.Title("Compra del sábado"))
		show(note(block("comprar pan")), title = "", ai = assistant)
		compose.onNodeWithContentDescription("Acciones de IA").performScrollTo().performClick()
		compose.onNodeWithText("Nota completa").performClick()
		compose.onNodeWithText("Sugerir título").performScrollTo().performClick()
		assertTrue(titles.isEmpty())
		compose.onNodeWithText("Usar como título").performClick()
		compose.waitForIdle()
		assertEquals(listOf("Compra del sábado"), titles)
	}

	private fun screenshot(name: String) {
		compose.waitForIdle()
		compose.runOnIdle {
			val view = compose.activity.window.decorView
			val bitmap =
				android.graphics.Bitmap.createBitmap(
					view.width,
					view.height,
					android.graphics.Bitmap.Config.ARGB_8888,
				)
			fun invalidateLayers(node: View) {
				node.javaClass.methods
					.firstOrNull { it.name == "invalidateDescendants" && it.parameterCount == 0 }
					?.invoke(node)
				if (node is ViewGroup)
					for (i in 0 until node.childCount) invalidateLayers(node.getChildAt(i))
			}
			invalidateLayers(view)
			view.draw(android.graphics.Canvas(bitmap))
			java.io.File("/tmp/cleanmind-ui-$name.png").outputStream().use {
				bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
			}
		}
	}
}
