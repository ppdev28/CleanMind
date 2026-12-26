package com.example.cleannotes.presentation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.notebook.*
import com.example.cleannotes.presentation.spaces.*
import com.example.cleannotes.presentation.ui.components.SyncIndicator
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import com.example.cleannotes.sync.SyncPhase
import com.example.cleannotes.workspace.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w393dp-h852dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpacesUiTest {
	@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
	private val now = System.currentTimeMillis()

	private fun <T> tracked(id: String, value: T, minutes: Int) =
		Tracked(id, value, createdAt = isoNow(now), updatedAt = isoNow(now - minutes * 60_000L))

	private val project = Project(
		"Reforma del baño",
		cards = listOf(
			BoardCard("1", "todo", "Pedir presupuesto de fontanería", "Tres opciones antes del viernes", CardPriority.HIGH, "2026-01-10"),
			BoardCard("2", "todo", "Elegir azulejos", noteId = 70),
			BoardCard("3", "progress", "Medir el hueco de la ducha", priority = CardPriority.MEDIUM),
			BoardCard("4", "done", "Vaciar los armarios"),
		),
	)
	private val debts = SheetTemplate.DEBTS.sheet("Deudas")
		.withFormRow(1, mapOf(0 to "Ana", 1 to "Cena", 2 to "2026-12-20", 3 to "45,5", 4 to "20"))
		.withFormRow(2, mapOf(0 to "Luis", 1 to "Entradas", 2 to "2026-12-22", 3 to "60", 4 to "60"))
		.withFormRow(3, mapOf(0 to "Ana", 1 to "Taxi", 2 to "2026-12-23", 3 to "12", 4 to ""))
	private val state = SpacesState(
		Workspace(
			projects = listOf(tracked("p", project, 30), tracked("q", Project("Viaje a Lisboa"), 3000)),
			sheets = listOf(tracked("s", debts, 5)),
			documents = listOf(
				DocumentItem("d1", "Contrato de alquiler.pdf", "application/pdf", 2_400_000, 24, listOf("casa"), true,
					isoNow(now), isoNow(now), isoNow(now), DocumentReading(7), 3),
				DocumentItem("d2", "plano.jpg", "image/jpeg", 800_000, createdAt = isoNow(now - 90_000_000)),
				DocumentItem("d3", "notas.md", "text/markdown", 3_000, createdAt = isoNow(now - 200_000_000)),
			),
		),
		notes = listOf(Note(3, "Ideas de azulejos", "Verde mate", now)),
		noteIds = mapOf(3 to 70),
		loading = false,
	)

	private fun screenshot(name: String) {
		compose.waitForIdle()
		compose.runOnIdle {
			val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
			val view = dialog?.window?.decorView ?: compose.activity.window.decorView
			val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
			fun invalidate(node: android.view.View) {
				node.javaClass.methods.firstOrNull { it.name == "invalidateDescendants" && it.parameterCount == 0 }?.invoke(node)
				if (node is android.view.ViewGroup) for (i in 0 until node.childCount) invalidate(node.getChildAt(i))
			}
			invalidate(view)
			view.draw(android.graphics.Canvas(bitmap))
			java.io.File("/tmp/cleanmind-ui-$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
		}
	}

	private fun main(dark: Boolean = true, initial: NotesTab = NotesTab.SPACES, state: SpacesState = this.state, actions: SpaceActions = NoSpaceActions, phase: SyncPhase = SyncPhase.SYNCED) {
		compose.setContent {
			var tab by remember { mutableStateOf(initial) }
			var query by remember { mutableStateOf("") }
			CleanMindTheme(dark) {
				NotebookScreen(
					NotesUiState(allNotes = state.notes, selectedTab = tab, query = query, isLoading = false),
					{ tab = it }, { query = it }, {}, {}, {}, {}, {},
					onAssistant = {}, sync = SyncIndicator(phase, "Sincronizado"), onUploadDocuments = { "" },
					spaces = state, spaceActions = actions,
				)
			}
		}
	}

	@Test
	fun theHubLeadsToEachSpaceAndBack() {
		main()
		screenshot("spaces-dark")
		compose.onNodeWithContentDescription("Proyectos, 1 tarea vence").performClick()
		compose.onNodeWithText("Viaje a Lisboa").assertIsDisplayed()
		compose.onNodeWithContentDescription("Espacios").assertIsSelected()
		screenshot("projects-dark")
		compose.onNodeWithContentDescription("Volver a Espacios").performClick()
		compose.onNodeWithContentDescription("Cuentas, 1 hoja").performClick()
		compose.onNodeWithText("Deudas").assertIsDisplayed()
		screenshot("sheets-dark")
		// The bar always returns to the hub.
		compose.onNodeWithContentDescription("Espacios").performClick()
		compose.onNodeWithContentDescription("Archivos, 3 archivos").performClick()
		screenshot("documents-dark")
		compose.onNodeWithText("Favoritos").performClick()
		compose.onNodeWithText("plano.jpg").assertDoesNotExist()
		compose.onNodeWithText("Contrato de alquiler.pdf").assertIsDisplayed()
	}

	@Test
	fun lightHubWithoutALinkOffersToMakeOne() {
		main(dark = false, state = state.copy(workspace = state.workspace.copy(documents = emptyList())), phase = SyncPhase.UNLINKED)
		compose.onNodeWithText("Vincular con la web").performScrollTo().assertIsDisplayed()
		screenshot("spaces-light")
		compose.onNodeWithContentDescription("Archivos, Vincula la web").performScrollTo().performClick()
		compose.onNodeWithText("Tus archivos viven en la web").assertIsDisplayed()
	}

	@Test
	@Config(qualifiers = "es-w320dp-h640dp-mdpi")
	fun theHubFitsLargeTextOnASmallPhone() {
		org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
		main()
		screenshot("spaces-large-text")
		compose.onNodeWithContentDescription("Estudio, Crea un cuaderno").performScrollTo().assertIsDisplayed()
	}

	@Test
	fun searchingFindsATaskAndOpensItsBoard() {
		var opened: Pair<String, String?>? = null
		main(actions = object : SpaceActions {
			override fun openProject(id: String, cardId: String?) { opened = id to cardId }
		})
		compose.onNodeWithContentDescription("Buscar").performClick()
		compose.onNode(hasSetTextAction()).performTextInput("azulejos")
		compose.onNodeWithText("Ideas de azulejos").assertIsDisplayed()
		screenshot("search-all-dark")
		compose.onNodeWithText("Elegir azulejos").performClick()
		assertEquals("p" to "2", opened)
	}

	@Test
	fun creatingStartsWithWhatTheSectionHolds() {
		var made: Sheet? = null
		main(initial = NotesTab.SHEETS, actions = object : SpaceActions {
			override fun createSheet(sheet: Sheet) { made = sheet }
		})
		compose.onNodeWithContentDescription("Crear").performClick()
		screenshot("create-dark")
		val top = compose.onNodeWithText("Nueva hoja").fetchSemanticsNode().boundsInRoot.top
		assertTrue(top < compose.onNodeWithText("Nueva nota").fetchSemanticsNode().boundsInRoot.top)
		compose.onNodeWithText("Nueva hoja").performClick()
		screenshot("new-sheet-dark")
		compose.onNodeWithText("Gastos").performClick()
		assertEquals("Gastos", made?.name)
	}

	@Test
	fun theBoardCompletesMovesAndEditsTasks() {
		var board by mutableStateOf(project)
		var note: Int? = null
		compose.setContent {
			CleanMindTheme(true) { ProjectBoardScreen(board, state, null, {}, { board = it(board) }, {}, { note = it }) }
		}
		screenshot("board-dark")
		compose.onNodeWithContentDescription("Completar Elegir azulejos").performClick()
		assertTrue(board.isDone(board.cards.single { it.id == "2" }))
		compose.onNodeWithText("Pedir presupuesto de fontanería").performClick()
		screenshot("card-dark")
		compose.onNode(hasText("Pedir presupuesto de fontanería") and hasSetTextAction()).performTextReplacement("Pedir tres presupuestos")
		compose.onNode(hasText("En curso") and hasAnyAncestor(isDialog())).performClick()
		compose.onNodeWithText("Listo").performScrollTo().performClick()
		compose.waitForIdle()
		assertEquals("Pedir tres presupuestos" to "progress", board.cards.single { it.id == "1" }.let { it.title to it.columnId })
		compose.onNodeWithContentDescription("Añadir tarea").performClick()
		compose.onNode(hasText("Título") and hasSetTextAction()).performTextInput("Llamar")
		compose.onNodeWithText("Añadir").performScrollTo().performClick()
		assertEquals("Llamar", board.cards.last().title)
		compose.onNodeWithContentDescription("Columnas del tablero").performClick()
		screenshot("columns-dark")
		assertNull(note)
	}

	@Test
	fun theSheetEditsCellsBuildsFormulasAndFillsRows() {
		var sheet by mutableStateOf(debts)
		compose.setContent {
			CleanMindTheme(true) { SheetEditorScreen(sheet, {}, { sheet = it(sheet) }, {}, {}, {}) }
		}
		screenshot("sheet-dark")
		compose.onNodeWithContentDescription("A2: Ana").performClick()
		screenshot("sheet-cell-dark")
		compose.onNodeWithContentDescription("Contenido de A2").performTextReplacement("Eva")
		compose.onNodeWithContentDescription("Guardar celda").performClick()
		assertEquals("Eva", sheet.raw(0, 1))
		compose.onNodeWithContentDescription("Deshacer").performClick()
		assertEquals("Ana", sheet.raw(0, 1))
		compose.onNodeWithContentDescription("Rehacer").performClick()
		assertEquals("Eva", sheet.raw(0, 1))

		// Writing a formula, a touched cell becomes its reference, and touching another replaces it.
		compose.onNodeWithContentDescription("B6: vacía").performClick()
		compose.onNodeWithContentDescription("Contenido de B6").performTextInput("=CONCATENAR(")
		screenshot("sheet-formula-dark")
		compose.onNodeWithContentDescription("A3: Luis").performClick()
		compose.onNodeWithContentDescription("A2: Eva").performClick()
		compose.onNodeWithContentDescription("Guardar celda").performClick()
		assertEquals("=CONCATENAR(A2)", sheet.raw(1, 5))
		compose.onNodeWithContentDescription("Deshacer").performClick()

		compose.onNodeWithContentDescription("Añadir fila").performClick()
		compose.onNode(hasText("Persona") and hasSetTextAction()).performTextInput("Marta")
		compose.onNode(hasText("Importe") and hasSetTextAction()).performScrollTo().performTextInput("30")
		screenshot("row-form-dark")
		compose.onNodeWithText("Guardar").performClick()
		assertEquals("Marta", sheet.raw(0, 4))
		assertEquals("30", sheet.raw(3, 4))
	}

	/** On the phone the saved sheet comes back a little after the screen has redrawn without it. */
	@Test
	fun undoWaitsForAChangeThatArrivesLate() {
		var sheet by mutableStateOf(debts)
		var stored = debts
		compose.setContent {
			CleanMindTheme(true) { SheetEditorScreen(sheet, {}, { stored = it(stored) }, {}, {}, {}) }
		}
		compose.onNodeWithContentDescription("Añadir fila").performClick()
		compose.onNode(hasText("Persona") and hasSetTextAction()).performTextInput("Marta")
		compose.onNodeWithText("Guardar").performClick()
		compose.waitForIdle()
		sheet = stored
		compose.waitForIdle()
		assertEquals("Marta", sheet.raw(0, 4))
		compose.onNodeWithContentDescription("Deshacer").assertIsEnabled().performClick()
		assertEquals("", stored.raw(0, 4))
	}

	@Test
	fun markdownOpensInTheApp() {
		val file = java.io.File.createTempFile("doc", ".md").apply { writeText("# Título\n\nTexto **fuerte**\n\n- uno\n- dos"); deleteOnExit() }
		compose.setContent {
			CleanMindTheme(false) {
				DocumentViewerScreen(state.workspace.documents[2], object : DocumentReader {
					override suspend fun file(document: DocumentItem) = file
				}, NoSpaceActions) {}
			}
		}
		compose.waitUntil(5_000) {
			org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
			compose.onAllNodes(hasContentDescription("Descargando", substring = true) or hasContentDescription("Abriendo", substring = true))
				.fetchSemanticsNodes().isEmpty()
		}
		screenshot("document-light")
	}

	@Test
	fun aFailedDownloadSaysWhyAndCanBeRetried() {
		var tries = 0
		compose.setContent {
			CleanMindTheme(true) {
				DocumentViewerScreen(state.workspace.documents[1], object : DocumentReader {
					override suspend fun file(document: DocumentItem): java.io.File {
						tries++
						throw DocumentException("Sin conexión con la web. Vuelve a intentarlo.")
					}
				}, NoSpaceActions) {}
			}
		}
		compose.onNodeWithText("Sin conexión con la web. Vuelve a intentarlo.").assertIsDisplayed()
		compose.onNodeWithText("Reintentar").performClick()
		compose.waitForIdle()
		assertEquals(2, tries)
	}

	@Test
	fun sharedContentAsksWhereToGo() {
		var added: Int? = null
		val uri = android.net.Uri.parse("content://x/1")
		compose.setContent {
			CleanMindTheme(true) {
				com.example.cleannotes.presentation.share.ShareSheet(
					com.example.cleannotes.share.ShareState(
						"Presupuesto de la reforma", "Te paso lo que hablamos ayer sobre el baño.",
						listOf(
							com.example.cleannotes.share.SharedFile(uri, "presupuesto-definitivo.pdf", false),
							com.example.cleannotes.share.SharedFile(uri, "IMG_2041.jpg", true),
						),
						listOf(Note(3, "Ideas de azulejos", "Verde mate", now), Note(4, "Compra", "Pan", now)),
						linked = true,
					),
					onNewNote = {}, onAddTo = { added = it }, onUpload = {}, onDismiss = {},
				)
			}
		}
		compose.onNodeWithText("Subir a Archivos").assertIsDisplayed()
		screenshot("share-dark")
		compose.onNodeWithText("Añadir a una nota").performClick()
		compose.onNode(hasSetTextAction()).performTextInput("pan")
		compose.onNodeWithText("Ideas de azulejos").assertDoesNotExist()
		screenshot("share-note-dark")
		compose.onNodeWithText("Compra").performClick()
		assertEquals(4, added)
	}

	@Test
	fun anUpdateDownloadsAndThenOpensTheInstallerOnce() {
		var update by mutableStateOf(
			com.example.cleannotes.update.UpdateState(
				"1.8.0", com.example.cleannotes.update.AppRelease("1.9.0", "• Comparte desde otras apps\n• Actualizaciones desde la app", "", 4_436_085, ""),
			)
		)
		var installs = 0
		compose.setContent {
			CleanMindTheme(true) {
				com.example.cleannotes.presentation.update.UpdateSheet(
					update, onDownload = { update = update.copy(step = com.example.cleannotes.update.UpdateStep.DOWNLOADING, progress = 0.4f) },
					onCancel = {}, onInstall = { installs++ }, onDismiss = {},
				)
			}
		}
		screenshot("update-dark")
		compose.onNodeWithText("Descargar e instalar").performClick()
		compose.onNodeWithText("Descargando… 40 %").assertIsDisplayed()
		update = update.copy(step = com.example.cleannotes.update.UpdateStep.READY)
		compose.waitForIdle()
		assertEquals(1, installs)
		compose.onNodeWithText("Instalar").performClick()
		assertEquals(2, installs)
	}

	private fun picture(color: Int, width: Int, height: Int) =
		android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888).apply {
			val canvas = android.graphics.Canvas(this)
			canvas.drawColor(android.graphics.Color.WHITE)
			val ink = android.graphics.Paint().apply { this.color = color }
			for (line in 0..8) canvas.drawRect(30f, 40f + line * 40, width - 30f - line % 3 * 60, 56f + line * 40, ink)
		}

	private val pictures = object : SpaceActions {
		val deleted = mutableListOf<String>()
		var favorites = emptyList<String>()
		override suspend fun thumbnail(document: DocumentItem) = when (document.id) {
			"d1" -> picture(0xFF556070.toInt(), 340, 480)
			"d2" -> picture(0xFF6EA8FE.toInt(), 480, 360)
			else -> null
		}
		override fun deleteDocuments(documents: List<DocumentItem>) { deleted += documents.map { it.id } }
		override fun favorite(documents: List<DocumentItem>, favorite: Boolean) { favorites = documents.map { "${it.id}=$favorite" } }
	}

	private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

	@Test
	fun filesShowPicturesInAListOrAGridAndRememberWhich() {
		main(initial = NotesTab.DOCUMENTS, actions = pictures)
		screenshot("files-dark")
		compose.onNodeWithContentDescription("Ver en cuadrícula").performClick()
		screenshot("files-grid-dark")
		assertEquals(top("Contrato de alquiler.pdf").top, top("plano.jpg").top, 1f)
		assertTrue(compose.activity.getSharedPreferences("files_view", 0).getBoolean("grid", false))
		compose.onNodeWithContentDescription("Buscar por nombre o etiqueta").performTextInput("nada")
		compose.onNodeWithText("Quitar filtros").performClick()
		compose.onNodeWithText("plano.jpg").assertIsDisplayed()
	}

	@Test
	fun selectingFilesMovesNothingAndActsOnAllOfThem() {
		main(initial = NotesTab.DOCUMENTS, actions = pictures)
		for (view in listOf("list", "grid")) {
			if (view == "grid") compose.onNodeWithContentDescription("Ver en cuadrícula").performClick()
			val before = listOf("Contrato de alquiler.pdf", "plano.jpg").map(::top)
			compose.onNodeWithText("plano.jpg").performTouchInput { longClick() }
			compose.onNodeWithText("1 seleccionado").assertIsDisplayed()
			assertEquals(before, listOf("Contrato de alquiler.pdf", "plano.jpg").map(::top))
			screenshot("files-selection-$view-dark")
			compose.onNodeWithContentDescription("Cancelar selección").performClick()
			assertEquals(before, listOf("Contrato de alquiler.pdf", "plano.jpg").map(::top))
		}
		compose.onNodeWithText("plano.jpg").performTouchInput { longClick() }
		compose.onNodeWithText("Contrato de alquiler.pdf").performClick()
		compose.onNodeWithContentDescription("Marcar como favoritos").performClick()
		assertEquals(setOf("d1=true", "d2=true"), pictures.favorites.toSet())
		compose.onNodeWithText("plano.jpg").performTouchInput { longClick() }
		compose.onNodeWithContentDescription("Seleccionar visibles").performClick()
		compose.onNodeWithContentDescription("Eliminar seleccionados").performClick()
		compose.onNodeWithText("Eliminar 3 archivos").assertIsDisplayed()
		compose.onNodeWithText("Eliminar").performClick()
		assertEquals(setOf("d1", "d2", "d3"), pictures.deleted.toSet())
		compose.onNodeWithContentDescription("Cancelar selección").assertDoesNotExist()
	}
}
