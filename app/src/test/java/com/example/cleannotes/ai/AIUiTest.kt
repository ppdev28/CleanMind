package com.example.cleannotes.ai

import com.example.cleannotes.R
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIReference
import com.example.cleannotes.ai.services.AIScreen
import com.example.cleannotes.presentation.notebook.NotebookScreen
import com.example.cleannotes.presentation.notebook.NotesUiState
import com.example.cleannotes.presentation.ui.ai.*
import com.example.cleannotes.presentation.ui.edit_note.EditNoteScreen
import com.example.cleannotes.presentation.ui.edit_note.EditNoteUiState
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w390dp-h844dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AIUiTest {
	@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

	private val proposals =
		listOf(
			ActionProposal("1", AIAction.CreateTask("Llamar al dentista")),
			ActionProposal(
				"2",
				AIAction.CreateTask("Comprar comida"),
				warning = "Ya hay una tarea pendiente con este título.",
				selected = false,
			),
		)

	private fun panel(
		state: AICommandUiState,
		callbacks: AICommandCallbacks = AICommandCallbacks(),
		screen: AIScreen = AIScreen.HOME,
		dark: Boolean = false,
		fontScale: Float = 1f,
	) {
		compose.setContent {
			val density = LocalDensity.current
			CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
				CleanMindTheme(darkTheme = dark) {
					Surface {
						AICommandPanel(state, screen, callbacks, Modifier.fillMaxSize())
					}
				}
			}
		}
	}

	@Test
	fun `empty field cannot be sent and suggestions are contextual`() {
		var chosen: AISuggestion? = null
		panel(AICommandUiState(), AICommandCallbacks(onSuggestion = { chosen = it }))
		compose.onNodeWithText("¿Qué tienes en mente?").assertIsDisplayed()
		compose.onNodeWithContentDescription("Enviar").assertIsNotEnabled()
		compose.onNodeWithText("Volcar ideas").performClick()
		assertEquals(AIMode.BRAIN_DUMP, chosen!!.mode)
		compose.onNodeWithText("Resumir").assertDoesNotExist()
	}

	@Test
	fun `editor offers note actions and step size`() {
		var minutes = 0
		panel(
			AICommandUiState(input = "hola"),
			AICommandCallbacks(onStepMinutes = { minutes = it }),
			AIScreen.EDITOR,
		)
		compose.onNodeWithContentDescription("Enviar").assertIsEnabled()
		listOf("Resumir", "Extraer tareas", "Dividir en pasos").forEach {
			compose.onNodeWithText(it).assertIsDisplayed()
		}
		compose.onNodeWithText("5 min").performClick()
		assertEquals(5, minutes)
	}

	@Test
	fun `while generating the answer is visible and can be cancelled`() {
		var cancelled = false
		panel(
			AICommandUiState(running = true, response = "Respuesta parcial"),
			AICommandCallbacks(onCancel = { cancelled = true }),
		)
		compose.onNodeWithText("Respuesta parcial").assertIsDisplayed()
		compose.onNodeWithText("Escribiendo…").assertIsDisplayed()
		compose.onNodeWithContentDescription("Enviar").assertDoesNotExist()
		compose.onNodeWithText("Volcar ideas").assertDoesNotExist()
		compose.onNodeWithContentDescription("Cancelar generación").performClick()
		assertTrue(cancelled)
	}

	@Test
	fun `errors explain themselves and offer retry and settings`() {
		var retried = false
		var settings = false
		panel(
			AICommandUiState(error = AIErrorKind.AUTHENTICATION),
			AICommandCallbacks(onRetry = { retried = true }, onSettings = { settings = true }),
		)
		compose.onNodeWithText(AIErrorKind.AUTHENTICATION.message).assertIsDisplayed()
		compose.onNodeWithText("Reintentar").performClick()
		compose.onNodeWithText("Abrir ajustes").performClick()
		assertTrue(retried && settings)
	}

	@Test
	fun `proposals can be selected discarded and confirmed`() {
		val toggled = mutableListOf<String>()
		val discarded = mutableListOf<String>()
		val confirmed = mutableListOf<Boolean>()
		panel(
			AICommandUiState(proposals = proposals),
			AICommandCallbacks(
				onToggle = { toggled += it },
				onDiscard = { discarded += it },
				onConfirm = { confirmed += it },
			),
		)
		compose.onNodeWithText("Propuesta · nada cambia hasta que confirmes").assertExists()
		compose.onNodeWithText("Ya hay una tarea pendiente con este título.").assertExists()
		compose.onNodeWithText("Nueva tarea: Comprar comida").performScrollTo().performClick()
		compose
			.onNodeWithContentDescription("Descartar Nueva tarea: Llamar al dentista")
			.performScrollTo()
			.performClick()
		compose.onNodeWithText("Confirmar selección (1)").performClick()
		compose.onNodeWithText("Confirmar todo").performClick()
		assertEquals(listOf("2"), toggled)
		assertEquals(listOf("1"), discarded)
		assertEquals(listOf(false, true), confirmed)
		compose.onNodeWithText("Hecho · Abrir").assertDoesNotExist()
		compose.onNodeWithText("Volcar ideas").assertDoesNotExist()
	}

	/**
	 * The form is tested without its dialog window: under Robolectric any text field inside an
	 * AlertDialog never reports idle.
	 */
	@Test
	fun `editing a proposal returns the new values`() {
		var edited: AIAction? = null
		compose.setContent {
			CleanMindTheme(darkTheme = false) {
				AIProposalEditor(
					proposals[0].action,
					onSave = { edited = it },
					onDismiss = {},
				) { fields, save, cancel ->
					Column {
						fields()
						save()
						cancel()
					}
				}
			}
		}
		val title = compose.onNode(hasSetTextAction() and hasText("Título"))
		title.performTextClearance()
		compose.onNodeWithText("Guardar cambios").assertIsNotEnabled()
		title.performTextInput("Pedir cita")
		compose.onNodeWithText("Elegir fecha").assertExists()
		compose.onNodeWithText("Guardar cambios").performClick()
		assertEquals(AIAction.CreateTask("Pedir cita"), edited)
	}

	@Test
	fun `deleting asks a second time and names what is lost`() {
		val confirmed = mutableListOf<Boolean>()
		panel(
			AICommandUiState(
				proposals =
					listOf(
						ActionProposal("1", AIAction.DeleteItem(7, 0, false), targetTitle = "Borrador"),
						ActionProposal("2", AIAction.CreateFolder("Casa")),
					)
			),
			AICommandCallbacks(onConfirm = { confirmed += it }),
		)
		compose.onNodeWithText("Confirmar todo").performClick()
		compose.onNodeWithText("¿Confirmar la eliminación?").assertIsDisplayed()
		compose.onNodeWithText("No se puede deshacer.").assertIsDisplayed()
		compose.onAllNodesWithText("Eliminar la nota «Borrador»").assertCountEquals(2)
		compose.onNodeWithText("Cancelar").performClick()
		assertTrue(confirmed.isEmpty())
		compose.onNodeWithText("Confirmar selección (2)").performClick()
		compose.onNodeWithText("Eliminar").performClick()
		assertEquals(listOf(false), confirmed)
		compose.onNodeWithText("¿Confirmar la eliminación?").assertDoesNotExist()
	}

	@Test
	fun `other changes are confirmed at once and done deletions offer nothing to open`() {
		var confirmed = false
		panel(
			AICommandUiState(
				proposals =
					listOf(
						proposals[0],
						ActionProposal(
							"3",
							AIAction.DeleteFolder("Vieja", 2),
							selected = false,
						),
						ActionProposal(
							"4",
							AIAction.DeleteItem(9, 0, true),
							targetTitle = "Cita",
							status = ProposalStatus.DONE,
						),
					)
			),
			AICommandCallbacks(onConfirm = { confirmed = true }),
		)
		compose.onNodeWithText("Hecho · Abrir").assertDoesNotExist()
		compose.onNodeWithText("Confirmar selección (1)").performClick()
		assertTrue(confirmed)
		compose.onNodeWithText("¿Confirmar la eliminación?").assertDoesNotExist()
	}

	@Test
	fun `only a stored change is shown as done`() {
		var opened = 0
		panel(
			AICommandUiState(
				proposals =
					listOf(
						proposals[0].copy(status = ProposalStatus.DONE, resultNoteId = 7),
						proposals[1].copy(status = ProposalStatus.EXECUTING),
					),
				applying = true,
				references = listOf(AIReference(3, "Nota encontrada", false)),
			),
			AICommandCallbacks(onOpenNote = { opened = it }),
		)
		compose.onNodeWithContentDescription("Aplicado").assertExists()
		compose.onNodeWithContentDescription("Aplicando").assertExists()
		compose.onAllNodesWithText("Hecho · Abrir").assertCountEquals(1)
		compose.onNodeWithText("Hecho · Abrir").performClick()
		assertEquals(7, opened)
		compose.onNodeWithText("Nota encontrada").performScrollTo().performClick()
		assertEquals(3, opened)
	}

	@Test
	@Config(qualifiers = "es-w320dp-h568dp-mdpi")
	fun `a small dark screen with large text keeps the actions reachable`() {
		panel(
			AICommandUiState(response = "Respuesta ".repeat(80), proposals = proposals),
			dark = true,
			fontScale = 2f,
		)
		compose.onNodeWithText("Confirmar selección (1)").assertIsDisplayed()
		compose.onNodeWithContentDescription("Petición al asistente").assertIsDisplayed()
	}

	private fun notebook(
		tab: com.example.cleannotes.presentation.notebook.NotesTab =
			com.example.cleannotes.presentation.notebook.NotesTab.NOTES,
		onAssistant: (() -> Unit)? = null,
	) {
		compose.setContent {
			CleanMindTheme(darkTheme = false) {
				NotebookScreen(
					NotesUiState(selectedTab = tab, isLoading = false),
					{},
					{},
					{},
					{},
					{},
					{},
					{},
					onAssistant = onAssistant,
				)
			}
		}
	}

	@Test
	fun `the assistant button opens the assistant`() {
		var opened = false
		notebook { opened = true }
		compose.onNodeWithContentDescription("Abrir asistente").assertIsDisplayed().performClick()
		assertTrue(opened)
	}

	@Test
	fun `home offers the assistant from its header and keeps the dock to navigation`() {
		var opened = false
		notebook(com.example.cleannotes.presentation.notebook.NotesTab.HOME) { opened = true }
		val assistant = compose.onNodeWithContentDescription("Abrir asistente").assertIsDisplayed()
		val settings = compose.onNodeWithContentDescription("Ajustes").fetchSemanticsNode().boundsInRoot
		val bounds = assistant.fetchSemanticsNode().boundsInRoot
		assertEquals(settings.center.y, bounds.center.y, 1f)
		assertTrue(bounds.right <= settings.left)
		compose.onNodeWithContentDescription("Nueva nota").assertDoesNotExist()
		assistant.performClick()
		assertTrue(opened)
	}

	@Test
	@Config(qualifiers = "es-w320dp-h740dp-mdpi")
	fun `the smaller assistant sits above creation at 320 dp`() {
		notebook(onAssistant = {})
		fun bounds(label: String) =
			compose.onNodeWithContentDescription(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
		val bottomRow = listOf(compose.activity.getString(R.string.notebook), compose.activity.getString(R.string.notes), "Recordar", "Buscar", "Nueva nota").map(::bounds)
		bottomRow.forEach { assertTrue(it.width >= 48f && it.height >= 48f) }
		bottomRow.zipWithNext().forEach { (left, right) ->
			assertEquals(left.center.y, right.center.y, 1f)
			assertTrue(left.right <= right.left)
		}
		val assistant = bounds("Abrir asistente")
		val create = bottomRow.last()
		assertEquals(48f, assistant.width, 1f)
		assertEquals(48f, assistant.height, 1f)
		assertTrue(assistant.width < create.width)
		assertEquals(create.center.x, assistant.center.x, 1f)
		assertTrue(assistant.bottom < create.top)
	}

	@Test
	fun `without ai the main screen has no trace of it`() {
		notebook()
		compose.onNodeWithContentDescription("Abrir asistente").assertDoesNotExist()
		compose.onNodeWithContentDescription("Nueva nota").assertIsDisplayed()
	}

	@Test
	fun `the note editor offers the assistant only when enabled`() {
		var opened = false
		compose.setContent {
			CleanMindTheme(darkTheme = false) {
				EditNoteScreen(
					EditNoteUiState(title = "Nota"),
					{},
					{},
					{},
					onAssistant = { opened = true },
				)
			}
		}
		compose.onNodeWithContentDescription("Más opciones").performClick()
		compose.onNodeWithText("Asistente").performScrollTo().performClick()
		assertTrue(opened)
	}
}
