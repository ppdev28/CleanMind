package com.example.cleannotes.presentation

import com.example.cleannotes.R
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.NoteFolder
import com.example.cleannotes.model.ReminderConfig
import com.example.cleannotes.presentation.notebook.*
import com.example.cleannotes.presentation.ui.edit_note.EditNoteUiState
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.compose.ui.test.onRoot
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How the bottom row's create button reads to TalkBack, on every tab. */
internal const val CreateLabel = "Crear"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w390dp-h844dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignUiTest {
	@get:Rule
	val compose = createAndroidComposeRule<ComponentActivity>()
	private val homeLabel get() = compose.activity.getString(R.string.notebook)
	private val sample =
		listOf(
			Note(
				1,
				"Para cuando me bloquee",
				NoteDocument(
					text = "CONTENIDO PRIVADO",
					subtitle = "Elegir solo el siguiente paso.\nLo demás puede esperar.",
					pinned = true,
				)
					.encode(),
				System.currentTimeMillis(),
				folderId = 1,
			),
			Note(
				2,
				"Paseo del sábado",
				NoteDocument(
					text = "OTRO CONTENIDO PRIVADO",
					subtitle = "Cámara y ruta junto al río.",
				)
					.encode(),
				System.currentTimeMillis(),
			),
			Note(
				3,
				"Idea para el salón",
				NoteDocument(subtitle = "Lámpara junto a la ventana.").encode(),
				System.currentTimeMillis(),
			),
			Note(
				4,
				"Llamar a la clínica",
				NoteDocument(
					subtitle = "Preguntar por la cita de revisión.",
					reminder =
						ReminderConfig(
							java.util.Calendar.getInstance()
								.apply { set(java.util.Calendar.HOUR_OF_DAY, 17) }
								.timeInMillis
						),
				)
					.encode(),
				System.currentTimeMillis(),
				isReminder = true,
			),
		)

	private fun screen(
		dark: Boolean = true,
		initial: NotesTab = NotesTab.HOME,
		notes: List<Note> = sample,
		onSettings: () -> Unit = {},
		onCreate: (Boolean) -> Unit = {},
	) {
		compose.setContent {
			var tab by remember { mutableStateOf(initial) }
			var folder by remember { mutableStateOf<Int?>(null) }
			var query by remember { mutableStateOf("") }
			CleanMindTheme(darkTheme = dark) {
				NotebookScreen(
					NotesUiState(
						allNotes = notes,
						folders = listOf(NoteFolder(1, "Projects"), NoteFolder(2, "AWS"), NoteFolder(3, "Personal")),
						selectedFolderId = folder,
						selectedTab = tab,
						query = query,
						isLoading = false,
					),
					onTabSelected = { tab = it },
					onQueryChange = { query = it },
					onRetry = {},
					onDismissError = {},
					onOpenNote = {},
					onCreate = onCreate,
					onSettings = onSettings,
					onFolderSelected = { folder = it },
					onAssistant = {},
				)
			}
		}
	}

	private fun screenshot(name: String, dialog: Boolean = false) {
		compose.waitForIdle()
		compose.runOnIdle {
			val view =
				if (dialog)
					requireNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
						.window!!
						.decorView
				else compose.activity.window.decorView
			val bitmap =
				android.graphics.Bitmap.createBitmap(
					view.width,
					view.height,
					android.graphics.Bitmap.Config.ARGB_8888,
				)

			// A software Canvas must replay Compose's cached layers as well as native children.
			fun invalidateLayers(node: android.view.View) {
				node.javaClass.methods.firstOrNull { it.name == "invalidateDescendants" && it.parameterCount == 0 }
					?.invoke(node)
				if (node is android.view.ViewGroup) for (i in 0 until node.childCount) invalidateLayers(
					node.getChildAt(
						i
					)
				)
			}
			invalidateLayers(view)
			view.draw(android.graphics.Canvas(bitmap))
			java.io.File("/tmp/cleanmind-ui-$name.png").outputStream().use {
				bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
			}
		}
	}

	@Test
	fun homeCanSelectSeveralNotesAndDeleteOnlyAfterConfirmation() {
		var deleted = emptySet<Int>()
		compose.setContent {
			var state by remember { mutableStateOf(NotesUiState(allNotes = sample, isLoading = false)) }
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(state, {}, {}, {}, {}, {}, {}, {}, onDeleteSelection = { ids ->
					deleted = ids
					state = state.copy(
						allNotes = state.allNotes.filterNot { it.id in ids },
						deletion = NoteDeletion(revision = 1)
					)
				})
			}
		}
		compose.onNodeWithText(sample[0].title).performTouchInput { longClick() }
		compose.onNodeWithText("1 seleccionado").assertIsDisplayed()
		compose.onAllNodes(isDialog()).assertCountEquals(0)
		compose.onNodeWithText(sample[1].title).performClick()
		screenshot("selection-home-dark")
		compose.onNodeWithText("2 seleccionados").assertIsDisplayed()
		compose.onNodeWithContentDescription("Eliminar seleccionados").performClick()
		compose.onNodeWithText("Eliminar 2 elementos").assertIsDisplayed()
		compose.onNodeWithText("Cancelar").performClick()
		assertTrue(deleted.isEmpty())
		compose.onNodeWithContentDescription("Eliminar seleccionados").performClick()
		compose.onNodeWithText("Eliminar selección").performClick()
		assertEquals(setOf(1, 2), deleted)
		compose.onNodeWithText(sample[0].title).assertDoesNotExist()
		compose.onNodeWithText(sample[2].title).assertExists()
		compose.onNodeWithContentDescription("Cancelar selección").assertDoesNotExist()
	}

	@Test
	fun reminderSelectionDoesNotCompleteOrOpenTheReminders() {
		var completed = false
		var opened = false
		var deleted = emptySet<Int>()
		val reminders = listOf(sample.last(), sample.last().copy(id = 5, title = "Segundo aviso"))
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(
						allNotes = reminders,
						selectedTab = NotesTab.REMINDERS,
						isLoading = false
					),
					{}, {}, {}, {}, { opened = true }, {}, {},
					onUpdateNote = { _, _ -> completed = true }, onDeleteSelection = { deleted = it })
			}
		}
		compose.onNodeWithText(reminders.first().title).performTouchInput { longClick() }
		compose.onNodeWithText("1 seleccionado").assertIsDisplayed()
		compose.onAllNodes(isDialog()).assertCountEquals(0)
		compose.onNodeWithContentDescription("Seleccionar Segundo aviso").performClick()
		compose.onNodeWithText("2 seleccionados").assertIsDisplayed()
		assertFalse(completed); assertFalse(opened)
		compose.onNodeWithContentDescription("Eliminar seleccionados").performClick()
		compose.onNodeWithText("Eliminar selección").performClick()
		assertEquals(setOf(4, 5), deleted)
	}

	@Test
	fun homeHidesBodyAndLongPressOffersSharing() {
		screen()
		compose.onNodeWithText(homeLabel).assertIsDisplayed()
		compose.onNodeWithText("Llamar a la clínica").assertIsDisplayed()
		compose.onNodeWithText("17:", substring = true).assertIsDisplayed()
		compose.onNodeWithText("CONTENIDO PRIVADO").assertDoesNotExist()
		compose.onNodeWithText("Para cuando me bloquee").assertIsDisplayed()
		compose.onNodeWithText("Tu agenda").assertDoesNotExist()
		screenshot("home-dark")
		compose.onNodeWithText("Para cuando me bloquee").performTouchInput { longClick() }
		compose.onNodeWithText("1 seleccionado").assertIsDisplayed()
		compose.onAllNodes(isDialog()).assertCountEquals(0)
		compose.onNodeWithContentDescription("Más acciones de selección").performClick()
		compose.onNodeWithText("Compartir nota").assertExists()
		compose.onNodeWithText("Archivar").assertDoesNotExist()
	}

	@Test
	@Config(qualifiers = "es-w390dp-h844dp-mdpi")
	fun homeCombinesTodaysTasksWithRecentNotes() {
		val day = java.util.Calendar.getInstance()
		fun at(hour: Int, minute: Int = 0, plusDays: Int = 0) = (day.clone() as java.util.Calendar).apply {
			add(java.util.Calendar.DAY_OF_YEAR, plusDays)
			set(java.util.Calendar.HOUR_OF_DAY, hour); set(java.util.Calendar.MINUTE, minute)
		}.timeInMillis
		val now = System.currentTimeMillis()
		fun task(id: Int, title: String, hour: Int, done: Boolean = false, folder: Int? = null, plusDays: Int = 0) =
			Note(id, title, NoteDocument(reminder = ReminderConfig(at(hour, 30, plusDays)), reminderCompleted = done).encode(),
				now, isReminder = true, folderId = folder)
		var notes by mutableStateOf(
			listOf(
				task(20, "Estudiar pods", 11, folder = 1),
				task(21, "Revisar NIST SP 800-82", 9, done = true),
				task(22, "Mañana no cuenta", 10, plusDays = 1),
			) + List(10) { index ->
				Note(index + 1, "Nota $index", NoteDocument(createdAt = now, subtitle = "Resumen $index", pinned = index == 7).encode(),
					now - (10 - index) * 60_000L, folderId = if (index == 0) 1 else null)
			}
		)
		var tab by mutableStateOf(NotesTab.HOME)
		var created: Boolean? = null
		var settingsOpened = 0
		var quickUnloadOpened = 0
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(
						allNotes = notes, folders = listOf(NoteFolder(1, "Apuntes de Kubernetes")),
						selectedTab = tab, isLoading = false,
					),
					onTabSelected = { tab = it }, onQueryChange = {}, onRetry = {}, onDismissError = {},
					onOpenNote = {}, onCreate = { created = it }, onSettings = { settingsOpened++ },
					onUpdateNote = { note, change ->
						notes = notes.map { if (it.id == note.id) it.copy(content = change(it.document).encode()) else it }
					},
					onQuickUnload = { quickUnloadOpened++ },
				)
			}
		}
		// Header shows Inicio, date directly underneath, and direct Settings button.
		compose.onNodeWithContentDescription("Ajustes").performClick()
		assertEquals(1, settingsOpened)
		compose.onNodeWithText(com.example.cleannotes.presentation.ui.home.todayLabel(now)).assertIsDisplayed()
		compose.onNodeWithText("Tareas de hoy y notas").assertDoesNotExist()
		compose.onNodeWithContentDescription("1 de 2 tareas hechas").assertIsDisplayed()
		compose.onNodeWithText("Mañana no cuenta").assertDoesNotExist()
		// Tasks follow their time; the folder link appears as a chip.
		val first = compose.onNodeWithText("Revisar NIST SP 800-82").fetchSemanticsNode().boundsInRoot
		val second = compose.onNodeWithText("Estudiar pods").fetchSemanticsNode().boundsInRoot
		assertTrue(first.bottom < second.top)
		compose.onNodeWithText("Apuntes de Kubernetes").assertIsDisplayed()
		compose.onNodeWithText("11:30").assertIsDisplayed()
		screenshot("home-dashboard-dark")
		// Eight recent notes, newest first, each on a full-width row.
		compose.onNodeWithText("Nota 0").assertDoesNotExist()
		compose.onNodeWithText("Nota 1").assertDoesNotExist()
		listOf("Nota 9", "Nota 8", "Nota 7", "Nota 6").map {
			compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot
		}.zipWithNext().forEach { (upper, lower) ->
			assertTrue(upper.bottom < lower.top)
		}
		listOf("Nota 5", "Nota 4", "Nota 3", "Nota 2").forEach {
			compose.onNodeWithText(it).performScrollTo().assertExists()
		}
		// Hiding finished tasks leaves the pending one; checking it off persists it.
		compose.onNodeWithText("Ocultar hechas").performScrollTo().performClick()
		compose.onNodeWithText("Revisar NIST SP 800-82").assertDoesNotExist()
		compose.onNodeWithContentDescription("Completar Estudiar pods").performClick()
		assertTrue(notes.first { it.id == 20 }.document.reminderCompleted)
		compose.onNodeWithText("Todo hecho por hoy.").assertIsDisplayed()
		compose.onNodeWithText("Ocultar hechas").performClick()
		compose.onNodeWithContentDescription("Marcar como pendiente: Estudiar pods").performClick()
		assertFalse(notes.first { it.id == 20 }.document.reminderCompleted)
		// "+ Añadir" creates a reminder/task directly from Home.
		compose.onNodeWithText("Añadir").performScrollTo().performClick()
		assertEquals(true, created)
		// Floating quick bar triggers Mind Unload capture.
		compose.onNodeWithText("Busca o captura con Mind Unload…").performClick()
		assertEquals(1, quickUnloadOpened)
		compose.onNodeWithText("Ver todas").performScrollTo().performClick()
		assertEquals(NotesTab.NOTES, tab)
	}

	@Test
	fun theHeaderKeepsOneMenuThatWarnsOnlyWhenSomethingNeedsALook() {
		var phase by mutableStateOf(com.example.cleannotes.sync.SyncPhase.SYNCED)
		var update by mutableStateOf<String?>(null)
		var synced = 0
		var settings = 0
		var updates = 0
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(allNotes = sample, selectedTab = NotesTab.NOTES, isLoading = false),
					{}, {}, {}, {}, {}, {}, onSettings = { settings++ },
					onAssistant = {},
					sync = com.example.cleannotes.presentation.ui.components.SyncIndicator(phase, "Sincronizado · 10:30"),
					onSync = { synced++ },
					update = update,
					onUpdate = { updates++ },
					homeNotice = update?.let { { com.example.cleannotes.presentation.update.UpdateCard(it, {}, {}) } },
				)
			}
		}
		val menu = compose.onNodeWithContentDescription("Más opciones")
		val state = androidx.compose.ui.semantics.SemanticsProperties.StateDescription
		menu.assert(SemanticsMatcher.keyNotDefined(state))
		screenshot("header-dark")
		menu.performClick()
		compose.onNodeWithText("Sincronizado · 10:30").assertIsDisplayed()
		compose.onNodeWithText("Sincronizar ahora").performClick()
		assertEquals(1, synced)
		menu.performClick()
		compose.onNodeWithText("Ajustes").performClick()
		assertEquals(1, settings)
		phase = com.example.cleannotes.sync.SyncPhase.OFFLINE
		update = "1.9.0"
		menu.assert(SemanticsMatcher.expectValue(state, "Sincronizado · 10:30. Versión 1.9.0 disponible"))
		screenshot("header-update-dark")
		menu.performClick()
		compose.onNodeWithText("Actualizar a la 1.9.0").performClick()
		assertEquals(1, updates)
		// Without a linked server there is nothing to report.
		phase = com.example.cleannotes.sync.SyncPhase.UNLINKED
		menu.performClick()
		compose.onNodeWithText("Sincronizar ahora").assertDoesNotExist()
	}

	@Test
	fun homeHeaderOffersDirectSyncAssistantAndSettingsActions() {
		var phase by mutableStateOf(com.example.cleannotes.sync.SyncPhase.SYNCED)
		var synced = 0
		var assistant = 0
		var settings = 0
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(allNotes = sample, selectedTab = NotesTab.HOME, isLoading = false),
					{}, {}, {}, {}, {}, {}, onSettings = { settings++ },
					onAssistant = { assistant++ },
					sync = com.example.cleannotes.presentation.ui.components.SyncIndicator(phase, "Sincronizado · 10:30"),
					onSync = { synced++ },
					update = "1.12.0",
				)
			}
		}
		compose.onNodeWithContentDescription("Sincronizar ahora").performClick()
		assertEquals(1, synced)
		compose.onNodeWithContentDescription("Asistente").performClick()
		assertEquals(1, assistant)
		compose.onNodeWithContentDescription("Ajustes").performClick()
		assertEquals(1, settings)
		phase = com.example.cleannotes.sync.SyncPhase.UNLINKED
		compose.onNodeWithContentDescription("Sincronización web").performClick()
		assertEquals(2, settings)
	}

	@Test
	@Config(qualifiers = "es-w360dp-h800dp-mdpi")
	fun homeKeepsItsRowsApartWithLargeText() {
		org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
		val now = System.currentTimeMillis()
		fun task(id: Int, title: String, done: Boolean) =
			Note(id, title, NoteDocument(reminder = ReminderConfig(now), reminderCompleted = done).encode(), now, isReminder = true)
		compose.setContent {
			CleanMindTheme(darkTheme = false) {
				NotebookScreen(
					NotesUiState(allNotes = sample + task(30, "Hecha", true) + task(31, "Pendiente", false), isLoading = false),
					{}, {}, {}, {}, {}, {}, {},
					sync = com.example.cleannotes.presentation.ui.components.SyncIndicator(
						com.example.cleannotes.sync.SyncPhase.SYNCED, "Sincronizado"),
					onUploadDocuments = { "" },
				)
			}
		}
		screenshot("home-large-text")
		fun bounds(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot
		val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
		val title = bounds(compose.onNodeWithText("Tareas de hoy"))
		val progress = bounds(compose.onNodeWithContentDescription("1 de 3 tareas hechas"))
		val filter = bounds(compose.onNodeWithText("Ocultar hechas"))
		val date = bounds(compose.onNodeWithText(com.example.cleannotes.presentation.ui.home.todayLabel(System.currentTimeMillis())))
		assertTrue(title.right <= filter.left || title.bottom <= filter.top)
		assertTrue(date.bottom <= title.top)
		assertTrue(progress.right <= width)
		assertTrue(filter.right <= width)
	}

	@Test
	fun createButtonUploadsChosenFilesToDocumentsWhileLinked() {
		var phase by mutableStateOf(com.example.cleannotes.sync.SyncPhase.SYNCED)
		val chosen = listOf(android.net.Uri.parse("content://docs/informe.pdf"), android.net.Uri.parse("content://docs/foto.jpg"))
		var asked: Array<String>? = null
		var sent: List<android.net.Uri>? = null
		// Stands in for the system picker: whatever is asked for, these two files come back.
		val registry = object : androidx.activity.result.ActivityResultRegistry() {
			override fun <I, O> onLaunch(
				requestCode: Int,
				contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
				input: I,
				options: androidx.core.app.ActivityOptionsCompat?,
			) {
				@Suppress("UNCHECKED_CAST")
				asked = input as Array<String>
				dispatchResult(requestCode, chosen)
			}
		}
		val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
			override val activityResultRegistry = registry
		}
		compose.setContent {
			androidx.compose.runtime.CompositionLocalProvider(
				androidx.activity.compose.LocalActivityResultRegistryOwner provides owner,
			) {
				CleanMindTheme(darkTheme = true) {
					NotebookScreen(
						NotesUiState(allNotes = sample, selectedTab = NotesTab.NOTES, isLoading = false),
						{}, {}, {}, {}, {}, {}, {},
						sync = com.example.cleannotes.presentation.ui.components.SyncIndicator(phase, "Sincronizado"),
						onUploadDocuments = { files -> sent = files; "2 archivos subidos a Archivos" },
					)
				}
			}
		}
		compose.onNodeWithContentDescription(CreateLabel).performClick()
		compose.onNodeWithText("Subir archivo").performClick()
		compose.waitForIdle()
		assertArrayEquals(arrayOf("*/*"), asked)
		assertEquals(chosen, sent)
		compose.onNodeWithText("2 archivos subidos a Archivos").assertIsDisplayed()
		// With no web to send them to it is not offered.
		phase = com.example.cleannotes.sync.SyncPhase.UNLINKED
		compose.onNodeWithContentDescription(CreateLabel).performClick()
		compose.onNodeWithText("Nuevo proyecto").assertExists()
		compose.onNodeWithText("Subir archivo").assertDoesNotExist()
	}

	@Test
	fun uploadResultReadsAsOneSentence() {
		fun message(added: Int = 0, reused: Int = 0, failed: List<String> = emptyList()) =
			com.example.cleannotes.sync.DocumentUpload(added, reused, failed).message
		assertEquals("1 archivo subido a Archivos", message(added = 1))
		assertEquals("3 archivos subidos a Archivos · 1 ya estaba en Archivos", message(3, 1))
		assertEquals("2 ya estaban en Archivos", message(reused = 2))
		assertEquals("No se pudo subir vídeo.mp4 (formato no compatible)", message(failed = listOf("vídeo.mp4 (formato no compatible)")))
		assertEquals(
			"1 archivo subido a Archivos · No se pudieron subir 2 archivos: a (x); b (y)",
			message(1, failed = listOf("a (x)", "b (y)")),
		)
		assertEquals("No se ha subido ningún archivo", message())
	}

	@Test
	fun homeDayKeepsOnlyTodaysTasksInTimeOrder() {
		val now = java.util.Calendar.getInstance().apply { set(2026, 11, 9, 12, 0, 0) }.timeInMillis
		val tomorrow = now + 86_400_000L
		val tasks = listOf(
			Note(1, "Hoy", NoteDocument(reminder = ReminderConfig(now)).encode(), now, isReminder = true, folderId = 7),
			Note(2, "Hecha", NoteDocument(reminder = ReminderConfig(now - 3_600_000), reminderCompleted = true).encode(), now, isReminder = true),
			Note(3, "Mañana", NoteDocument(reminder = ReminderConfig(tomorrow)).encode(), now, isReminder = true, folderId = 8),
		)
		val notes = listOf(
			Note(10, "Nueva", NoteDocument(createdAt = now).encode(), now, folderId = 7),
			Note(11, "Antigua", NoteDocument(createdAt = now - 5 * 86_400_000L).encode(), now - 86_400_000L, folderId = 8),
		)
		val day = com.example.cleannotes.presentation.ui.home.homeDay(notes, tasks, now)
		assertEquals(listOf("Hecha", "Hoy"), day.tasks.map { it.title })
		assertEquals(1, day.done)
		assertEquals(listOf("Nueva", "Antigua"), day.recent.map { it.title })
		// The app is in Spanish, so the date is too, even on a phone set to English.
		val phone = java.util.Locale.getDefault()
		try {
			java.util.Locale.setDefault(java.util.Locale.ENGLISH)
			assertEquals("Miércoles, 9 de diciembre", com.example.cleannotes.presentation.ui.home.todayLabel(now))
		} finally {
			java.util.Locale.setDefault(phone)
		}
	}

	@Test
	fun searchFindsNotesByTheirContents() {
		screen(initial = NotesTab.SEARCH)
		screenshot("search-dark")
		compose.onNode(hasSetTextAction()).performTextInput("Lámpara")
		compose.onNodeWithText("Idea para el salón").assertExists()
		compose.onNodeWithText("Paseo del sábado").assertDoesNotExist()
	}

	@Test
	fun searchOpensReadyToTypeAndClosesWhereItWas() {
		screen(initial = NotesTab.NOTES)
		compose.onNodeWithContentDescription("Buscar").performClick()
		compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("lampara")
		compose.onNodeWithText("Idea para el salón").assertExists()
		compose.onNodeWithText("Paseo del sábado").assertDoesNotExist()
		compose.onNodeWithContentDescription("Notas").assertIsSelected()
		compose.onNodeWithContentDescription("Cerrar búsqueda").performClick()
		compose.onNodeWithText("Todas las notas").assertExists()
	}

	@Test
	fun lightHomeUsesTheSameLayout() {
		screen(dark = false)
		screenshot("home-light")
	}

	@Test
	fun headerReturnsOnlyAtTheTopAndKeepsContentOutsideTheBars() {
		var tab by mutableStateOf(NotesTab.HOME)
		val verticalScroll =
			hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(
						selectedTab = tab,
						allNotes = List(18) { index ->
							sample.first().copy(id = index + 1, title = "Idea $index")
						},
						isLoading = false,
					),
					{ tab = it }, {}, {}, {}, {}, {}, {},
				)
			}
		}
		compose.onNodeWithText(homeLabel).assertIsDisplayed()
		fun assertViewportBetweenBars(title: String = homeLabel) {
			val header = compose.onAllNodesWithText(title).fetchSemanticsNodes()
				.minBy { it.boundsInRoot.top }.boundsInRoot
			val viewport = compose.onNode(verticalScroll).fetchSemanticsNode().boundsInRoot

			assertTrue("The list must start below the header", viewport.top >= header.bottom)
			val bottomBar =
				compose.onNodeWithContentDescription(homeLabel).fetchSemanticsNode().boundsInRoot
			assertTrue("The list must run behind navigation", viewport.bottom >= bottomBar.bottom)

		}
		assertViewportBetweenBars()
		fun scrollPosition() = compose.onNode(verticalScroll).fetchSemanticsNode()
			.config[SemanticsProperties.VerticalScrollAxisRange].value()
		repeat(3) {
			compose.onNode(verticalScroll).performTouchInput {
				swipe(Offset(centerX, height * 0.65f), Offset(centerX, height * 0.25f), 500)
			}
		}
		screenshot("agenda-scroll-dark")
		// Home keeps its header in place.
		compose.onNodeWithText(homeLabel).assertIsDisplayed()
		repeat(8) {
			compose.onNode(verticalScroll).performTouchInput {
				swipe(Offset(centerX, height * 0.25f), Offset(centerX, height * 0.75f), 500)
			}
		}
		assertEquals(0f, scrollPosition(), 0.001f)
		compose.onNodeWithText(homeLabel).assertIsDisplayed()
		assertViewportBetweenBars()
		compose.onNodeWithContentDescription("Notas").performClick()
		assertViewportBetweenBars("Notas")
		repeat(3) {
			compose.onNode(verticalScroll).performTouchInput {
				swipe(Offset(centerX, height * 0.65f), Offset(centerX, height * 0.25f), 500)
			}
		}
		assertTrue(scrollPosition() > 0f)
		compose.onAllNodesWithText("Notas").onFirst().assertIsNotDisplayed()
		compose.onNodeWithContentDescription(CreateLabel).assertIsDisplayed()
		compose.onNode(verticalScroll).performTouchInput {
			swipe(Offset(centerX, height * 0.4f), Offset(centerX, height * 0.5f), 500)
		}
		assertTrue("A short upward return must stay away from the start", scrollPosition() > 0f)
		compose.onAllNodesWithText("Notas").onFirst().assertIsNotDisplayed()
	}

	@Test
	fun reminderCanBeCompletedWithoutDeletingItsNote() {
		var persisted = sample.last()
		compose.setContent {
			var notes by remember { mutableStateOf(listOf(persisted)) }
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(
						allNotes = notes,
						selectedTab = NotesTab.REMINDERS,
						isLoading = false,
					),
					{},
					{},
					{},
					{},
					{},
					{},
					{},
					onUpdateNote = { note, transform ->
						persisted =
							note.copy(
								content = transform(NoteDocument.decode(note.content)).encode()
							)
						notes = listOf(persisted)
					},
				)
			}
		}
		screenshot("reminders-dark")
		compose.onNodeWithContentDescription("Completar Llamar a la clínica").performClick()
		compose.onNodeWithText("Todo al día").assertExists()
		assertEquals("Llamar a la clínica", persisted.title)
		assertTrue(NoteDocument.decode(persisted.content).reminderCompleted)
	}

	@Test
	fun settingsShowAppearanceAndStorageDirectly() {
		val storage =
			com.example.cleannotes.presentation.ui.settings.StorageSettingsViewModel(
				com.example.cleannotes.testing.FakeNoteRepository(),
				org.robolectric.RuntimeEnvironment.getApplication(),
			)
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				com.example.cleannotes.presentation.ui.settings.SettingsScreen(
					com.example.cleannotes.presentation.ui.settings.SettingsUiState(
						isLoading = false
					),
					{},
					{},
					{},
					storageContent = {
						com.example.cleannotes.presentation.ui.settings.StorageSettings(storage)
					},
				)
			}
		}
		compose.onNodeWithText("Preferencias").assertExists()
		compose.onNodeWithText("Tema").assertExists()
		listOf("Temas", "Crear tema", "Original", "Gris", "Bosque", "Lavanda").forEach {
			compose.onNodeWithText(it).assertDoesNotExist()
		}
		compose.onNodeWithText("Carpeta de las notas").assertExists()
		compose.onNodeWithText("Sincronización web").assertExists()
		screenshot("settings-dark")
		compose.onNodeWithText("Tema").performClick()
		listOf("Claro", "Oscuro").forEach {
			compose.onNodeWithText(it).assertExists()
		}
	}

	@Test
	fun reminderSheetShowsQuickChoices() {
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				Surface(
					Modifier.fillMaxSize(),
					color = androidx.compose.material3.MaterialTheme.colorScheme.background,
				) {
					com.example.cleannotes.presentation.ui.edit_note.ReminderSheet(
						"Paseo del sábado",
						NoteDocument(),
						{},
						{},
					)
				}
			}
		}
		compose.onNodeWithText("Mañana").assertExists()
		screenshot("reminder-sheet-dark", dialog = true)
		// A modal sheet has its own window; interaction assertions cover the real composed sheet.
		compose.onNodeWithText("Elegir fecha y hora").performClick()
		compose.onNodeWithText("Hora local · Formato de 24 horas").assertExists()
		screenshot("reminder-date-dark", dialog = true)
	}

	@Test
	fun reminderRepeatModalIsAccessibleAndEasyToConfigure() {
		val now = System.currentTimeMillis() + 3_600_000L
		var config by mutableStateOf(ReminderConfig(now))
		var dismissed = false
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				Surface(
					Modifier.fillMaxSize(),
					color = androidx.compose.material3.MaterialTheme.colorScheme.background,
				) {
					com.example.cleannotes.presentation.ui.edit_note.ReminderRepeatSheet(
						config = config,
						onChange = { config = it },
						onDismiss = { dismissed = true },
					)
				}
			}
		}
		compose.onNodeWithText("Repetición y aviso").assertIsDisplayed()
		compose.onNodeWithText("Todos los días").performClick()
		assertEquals("day", config.repeatUnit)
		assertEquals(1, config.interval)
		compose.onNodeWithText("Personalizar…").performClick()
		compose.onNodeWithContentDescription("Aumentar intervalo").performClick()
		assertEquals(2, config.interval)
		compose.onNodeWithText("Semanas").performScrollTo().performClick()
		assertEquals("week", config.repeatUnit)
		compose.onNodeWithText("Se repetirá cada 2 semanas").assertExists()
		screenshot("repeat-modal-dark", dialog = true)
		compose.onNodeWithText("15 min").performScrollTo().performClick()
		assertEquals(15, config.snoozeMinutes)
		compose.onNodeWithText("Listo").performScrollTo().performClick()
		assertTrue(dismissed)
	}

	@Test
	@Config(qualifiers = "es-w320dp-h740dp-mdpi")
	fun bottomNavigationAndFabFitWithoutOverlapping() {
		compose.setContent {
			val density = LocalDensity.current
			CompositionLocalProvider(LocalDensity provides Density(density.density, 1.35f)) {
				CleanMindTheme(darkTheme = true) {
					NotebookScreen(
						NotesUiState(selectedTab = NotesTab.NOTES, isLoading = false),
						{}, {}, {}, {}, {}, {}, {},
					)
				}
			}
		}
		val tabs = listOf(homeLabel, "Unload", "Notas", "Recordar", "Espacios")
		val tabBounds = tabs.map {
			compose.onNodeWithContentDescription(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
		}
		val fabBounds = compose.onNodeWithContentDescription(CreateLabel).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
		(tabBounds + fabBounds).forEachIndexed { index, rect ->
			assertTrue(rect.width >= 48f && rect.height >= 48f)
			(tabBounds + fabBounds).drop(index + 1)
				.forEach { assertFalse("Navigation hit targets must not overlap", rect.overlaps(it)) }
		}
		tabBounds.zipWithNext().forEach { (left, right) ->
			assertEquals(left.center.y, right.center.y, 1f)
			assertTrue(left.right <= right.left)
		}
		assertTrue("FAB must sit above the docked bottom bar", fabBounds.bottom <= tabBounds.first().top)
		// With large text the icons keep only their accessible names.
		tabs.forEach {
			compose.onNode(
				hasText(it) and SemanticsMatcher.keyNotDefined(SemanticsProperties.Heading),
				useUnmergedTree = true,
			).assertDoesNotExist()
		}
		compose.onNodeWithContentDescription("Notas").assertIsSelected()
		compose.onAllNodes(isDialog()).assertCountEquals(0)
		screenshot("bottom-bar-compact-dark")
	}

	@Test
	fun bottomControlsAreCenteredAndTheLastNoteScrollsClearOfThem() {
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(
						allNotes =
							List(18) { index ->
								sample.first().copy(id = index + 1, title = "Idea $index")
							},
						isLoading = false,
					),
					{}, {}, {}, {}, {}, {}, {},
				)
			}
		}
		val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
		fun bounds(name: String) =
			compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
		// Docked bottom bar spans symmetrically from Inicio to Espacios; quick bar sits above it.
		assertEquals(
			bounds(homeLabel).left - root.left,
			root.right - bounds("Espacios").right,
			2f,
		)
		val quickBar = compose.onNodeWithText("Busca o captura con Mind Unload…").fetchSemanticsNode().boundsInRoot
		assertTrue(quickBar.bottom <= bounds(homeLabel).top)
		val list =
			compose.onNode(
				hasScrollAction() and
					SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
			)
		repeat(8) {
			list.performTouchInput {
				swipe(Offset(centerX, height * 0.7f), Offset(centerX, height * 0.2f), 300)
			}
		}
		// Recent notes show the eight newest; the last of them ends above the floating quick bar.
		val last = compose.onNodeWithText("Idea 10").fetchSemanticsNode().boundsInRoot
		assertTrue("$last vs $quickBar", last.bottom <= quickBar.top)
		screenshot("bottom-bar-floating-dark")
	}

	@Test
	fun bottomNavigationOpensNotesAndContextualReminderCreation() {
		var reminder: Boolean? = null
		screen(onCreate = { reminder = it })
		compose.onNodeWithContentDescription("Notas").performClick()
		compose.onNodeWithContentDescription(CreateLabel).performClick()
		compose.onNodeWithText("Crear").assertIsDisplayed()
		compose.onNodeWithText("Nuevo recordatorio").assertIsDisplayed()
		screenshot("creation-sheet-dark", dialog = true)
		compose.onNode(hasText("Nueva nota") and hasAnyAncestor(isDialog())).performClick()
		assertEquals(false, reminder)
		compose.onNodeWithContentDescription(CreateLabel).performClick()
		compose.onNodeWithText("Nuevo recordatorio").performClick()
		assertEquals(true, reminder)
		compose.onNodeWithContentDescription("Recordar").performClick()
		compose.onNodeWithContentDescription("Nuevo recordatorio").performClick()
		assertEquals(true, reminder)
		compose.onNodeWithContentDescription(homeLabel).performClick()
		compose.onNode(hasSetTextAction()).assertDoesNotExist()
		compose.onNodeWithText("Buscar en tus notas").assertDoesNotExist()
		screenshot("bottom-navigation-dark")
	}

	@Test
	fun reminderEditorIsTaskFocusedAndAsksBeforeDiscarding() {
		var back = false
		compose.setContent {
			var state by remember { mutableStateOf(EditNoteUiState(isReminder = true)) }
			CleanMindTheme(darkTheme = true) {
				com.example.cleannotes.presentation.ui.edit_note.ReminderEditorScreen(
					state,
					{ event ->
						state =
							when (event) {
								is com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent.EnteredTitle ->
									state.copy(title = event.value, hasChanges = true)

								is com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent.EnteredContent ->
									state.copy(
										body =
											com.example.cleannotes.presentation.ui.edit_note.NoteBody.of(
												event.value
											),
										hasChanges = true,
									)

								else -> state
							}
					},
					{},
					{ back = true },
				)
			}
		}
		compose.onNodeWithText("¿Qué quieres recordar?").performTextInput("Llamar mañana")
		compose.onNodeWithText("Guardar recordatorio").assertExists()
		compose.onNodeWithText("Concentrarme").assertDoesNotExist()
		compose.onNodeWithText("Imagen").assertDoesNotExist()
		screenshot("reminder-editor-dark")
		compose.onNodeWithContentDescription("Volver").performClick()
		assertFalse(back)
		compose.onNodeWithText("Descartar").performClick()
		assertTrue(back)
	}

	@Test
	fun foldersFilterNotesAndMoveOnlyAfterPersistence() {
		val inside = Note(301, "Reunión del equipo", "Cuerpo privado", 100, folderId = 4)
		val outside = Note(302, "Comprar café", "Otro cuerpo", 90)
		compose.setContent {
			var state by remember {
				mutableStateOf(
					NotesUiState(
						allNotes = listOf(inside, outside),
						folders = listOf(com.example.cleannotes.model.NoteFolder(4, "Trabajo")),
						selectedTab = NotesTab.NOTES,
						isLoading = false,
					)
				)
			}
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					state,
					{},
					{},
					{},
					{},
					{},
					{},
					{},
					onFolderSelected = { state = state.copy(selectedFolderId = it) },
					onMoveNote = { note, folder ->
						state =
							state.copy(
								allNotes =
									state.allNotes.map {
										if (it.id == note.id) it.copy(folderId = folder) else it
									},
								folderOperation =
									state.folderOperation.copy(
										revision = state.folderOperation.revision + 1
									),
							)
					},
				)
			}
		}
		compose.onNodeWithContentDescription("Abrir carpeta Trabajo").performClick()
		compose.onNode(hasScrollToIndexAction()).performScrollToKey(301)
		compose.onNodeWithText("Reunión del equipo").assertExists()
		compose.onNodeWithText("Comprar café").assertDoesNotExist()
		screenshot("folders-dark")
		compose.onNodeWithText("Reunión del equipo").performTouchInput { longClick() }
		compose.onNodeWithContentDescription("Más acciones de selección").performClick()
		compose.onNodeWithText("Mover a carpeta").performClick()
		compose.onNodeWithContentDescription("Mover a Sin carpeta").performClick()
		compose.onNodeWithText("Reunión del equipo").assertDoesNotExist()
		compose.onNode(hasScrollToIndexAction()).performScrollToKey("folder-filters")
		compose.onNodeWithContentDescription("Abrir carpeta Sin carpeta").performClick()
		compose.onNode(hasScrollToIndexAction()).performScrollToKey(302)
		compose.onNodeWithText("Comprar café").assertExists()
		compose.onNode(hasScrollToIndexAction()).performScrollToKey("folder-header")

		compose.onNodeWithContentDescription("Gestionar carpetas").performClick()
		compose.onNodeWithText("Tus carpetas").assertExists()
		screenshot("folder-manager-dark", dialog = true)
	}

	@Test
	fun aHiddenNotebookDoesNotInterceptBackFromAnotherDestination() {
		var fallbackHandled = false
		var tabChanged = false
		compose.setContent {
			androidx.activity.compose.BackHandler { fallbackHandled = true }
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(selectedTab = NotesTab.NOTES, isLoading = false),
					{ tabChanged = true },
					{},
					{},
					{},
					{},
					{},
					{},
					active = false,
				)
			}
		}
		compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
		assertTrue(fallbackHandled)
		assertFalse(tabChanged)
	}

	@Test
	fun folderChipsShowCountsAndKeepNoteFiltersAvailable() {
		var settingsOpened = false
		screen(dark = false, onSettings = { settingsOpened = true })
		compose.onNodeWithContentDescription("Ajustes").performClick()
		assertTrue(settingsOpened)
		compose.onNodeWithContentDescription("Notas").performClick()
		listOf("Ver en cuadrícula", "Ver como lista").forEach {
			compose.onNodeWithContentDescription("Más opciones").performClick()
			compose.onNodeWithText(it).performClick()
		}
		compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
		compose.onNodeWithContentDescription("Abrir carpeta Todas las notas").assertIsSelected()
		compose.onNodeWithText("Projects  1").assertIsDisplayed()
		compose.onNodeWithText("Sin carpeta  2").assertIsDisplayed()
		compose.onNodeWithText("3 notas").assertIsDisplayed()
		compose.onNodeWithContentDescription("Abrir carpeta Projects").performClick()
		compose.onNodeWithText("1 nota").assertIsDisplayed()
		compose.onNodeWithText("Paseo del sábado").assertDoesNotExist()
		screenshot("folders-light")
		compose.onNodeWithContentDescription("Abrir carpeta Todas las notas").performClick()
		compose.onNodeWithContentDescription("Filtrar notas").performClick()
		compose.onNodeWithText("Fijadas").performClick()
		compose.onNodeWithText("Todas las notas · Fijadas").assertIsDisplayed()
		compose.onNodeWithText("1 nota").assertIsDisplayed()
		compose.onNodeWithText("Paseo del sábado").assertDoesNotExist()
	}

	@Test
	@Config(qualifiers = "es-w360dp-h800dp-xhdpi")
	fun selectingNotesNeverMovesThem() {
		val folders = listOf(NoteFolder(1, "Trabajo"), NoteFolder(2, "Recetas de la abuela"))
		val notes = listOf(
			Note(1, "Reunión del equipo con un título largo que ocupa dos líneas", NoteDocument().encode(), 3, folderId = 1),
			Note(2, "Croquetas", NoteDocument(pinned = true).encode(), 2, folderId = 2),
			Note(3, "Suelta", NoteDocument().encode(), 1),
		)
		var tab by mutableStateOf(NotesTab.NOTES)
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(allNotes = notes, folders = folders, selectedTab = tab, isLoading = false),
					{ tab = it }, {}, {}, {}, {}, {}, {},
				)
			}
		}
		fun places() = notes.map { compose.onNodeWithText(it.title).fetchSemanticsNode().boundsInRoot }
		fun check(name: String) {
			compose.waitForIdle()
			val before = places()
			compose.onNodeWithText("Croquetas").performTouchInput { longClick() }
			compose.onNodeWithText("1 seleccionado").assertIsDisplayed()
			assertEquals(name, before, places())
			screenshot("selecting-$name-dark")
			compose.onNodeWithContentDescription("Cancelar selección").performClick()
			assertEquals(name, before, places())
		}
		// The chip, the note and nothing for the one that has no folder.
		compose.onAllNodesWithText("Recetas de la abuela", substring = true, useUnmergedTree = true).assertCountEquals(2)
		screenshot("notes-folders-dark")
		check("list")
		compose.onNodeWithContentDescription("Más opciones").performClick()
		compose.onNodeWithText("Ver en cuadrícula").performClick()
		check("grid")
		compose.onNodeWithContentDescription("Inicio").performClick()
		check("home")
	}
}
