package com.example.cleannotes.presentation

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.example.cleannotes.ai.AIWorld
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.notebook.NotebookScreen
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.notebook.NotesViewModel
import com.example.cleannotes.presentation.study.StudyScreen
import com.example.cleannotes.presentation.study.StudyViewModel
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import com.example.cleannotes.study.StudyOutline
import com.example.cleannotes.study.StudyRepository
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w320dp-h740dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyUiTest {
	@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
	private lateinit var database: NoteDatabase
	private lateinit var vm: StudyViewModel
	private lateinit var notebook: NotesViewModel

	private fun openStudy() {
		compose.onNodeWithContentDescription("Espacios").performClick()
		compose.onNodeWithContentDescription("Estudio, ", substring = true).performClick()
		compose.onNodeWithContentDescription("Espacios").assertIsSelected()
	}

	private fun awaitRoom(condition: () -> Boolean) {
		compose.waitUntil(10_000) {
			shadowOf(Looper.getMainLooper()).idle()
			condition()
		}
	}

	@After
	fun close() {
		if (::vm.isInitialized) vm.viewModelScope.cancel()
		if (::notebook.isInitialized) notebook.viewModelScope.cancel()
		if (::database.isInitialized) database.close()
	}

	@Test
	fun studyLinksUpdateTheGeneralLibraryAndSearchUntilTheLastLinkIsRemoved() {
		val context = compose.activity.applicationContext
		database = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		val notes = NoteRepositoryImpl(database.noteDao, context)
		val study = StudyRepository(database)
		val (noteId, firstTopic, secondTopic) = runBlocking {
			study.saveOutline(null, StudyOutline("Redes", topics = listOf("Direcciones IP", "DNS")))
			val topics = study.observeNotebooks().first().single().topics
			val folder = notes.createFolder("Práctica")
			val id = notes.saveNote(Note(title = "Ejercicios", content = "Subredes", timestamp = 10, folderId = folder))
			Triple(id, topics[0].id, topics[1].id)
		}
		val original = runBlocking { notes.getNote(noteId) }
		var opened: Int? = null
		var createdInTopic: String? = null
		compose.setContent {
			val model = remember {
				StudyViewModel(study, notes, AIWorld().service, SavedStateHandle()).also { vm = it }
			}
			val general = remember { NotesViewModel(notes, SavedStateHandle()).also { notebook = it } }
			val state by general.uiState.collectAsState()
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					state, general::onTabSelected, general::onQueryChange, {}, {}, {}, {}, {},
					onFolderSelected = general::selectFolder,
					studyNested = model.state.collectAsState().value.notebookId != null,
					studyContent = { bottomSpace ->
						StudyScreen(model, bottomSpace, state.selectedTab == NotesTab.STUDY,
							onOpenNote = { opened = it }, onCreateNote = { createdInTopic = it }, onAISettings = {})
					},
				)
			}
		}
		awaitRoom { notebook.uiState.value.allNotes.singleOrNull()?.id == noteId }
		compose.onNodeWithText("Ejercicios").assertIsDisplayed()
		compose.onNodeWithContentDescription("Buscar").performClick()
		compose.runOnIdle { notebook.onQueryChange("Subredes") }
		awaitRoom { notebook.uiState.value.selectedTab == NotesTab.SEARCH && notebook.uiState.value.query == "Subredes" }
		compose.onNodeWithText("Ejercicios").assertIsDisplayed()
		runBlocking { study.linkNote(firstTopic, noteId) }
		awaitRoom { notebook.uiState.value.allNotes.isEmpty() }
		compose.onNodeWithText("Ejercicios").assertDoesNotExist()
		compose.onNodeWithContentDescription("Inicio").performClick()
		compose.onNodeWithText("Ejercicios").assertDoesNotExist()
		compose.onNodeWithContentDescription("Notas").performClick()
		compose.onNodeWithText("Práctica  0").assertIsDisplayed()
		compose.onNodeWithContentDescription("Abrir carpeta Práctica").performClick()
		compose.onNodeWithText("Ejercicios").assertDoesNotExist()
		openStudy()
		awaitRoom { !vm.state.value.loading }
		compose.onNodeWithText("Redes").performClick()
		compose.onNodeWithContentDescription("Siguiente tema: Direcciones IP", substring = true).performClick()
		compose.onNodeWithText("Ejercicios").performClick()
		compose.onNodeWithText("Nuevo apunte").performClick()
		assertEquals(noteId, opened)
		assertEquals(vm.state.value.topic?.id, createdInTopic)
		runBlocking { study.linkNote(secondTopic, noteId) }
		awaitRoom { vm.state.value.notebook?.topics?.last()?.notes?.isNotEmpty() == true }
		val link = vm.state.value.topic!!.notes.single()
		runBlocking { study.unlinkNote(firstTopic, link) }
		awaitRoom { vm.state.value.topic?.notes?.isEmpty() == true }
		compose.onNodeWithContentDescription("Buscar").performClick()
		compose.onNodeWithText("Ejercicios").assertDoesNotExist()

		runBlocking { study.unlinkNote(secondTopic, link) }
		awaitRoom { notebook.uiState.value.allNotes.singleOrNull()?.id == noteId }
		compose.onNodeWithText("Ejercicios").assertIsDisplayed()
		assertEquals(original, notebook.uiState.value.allNotes.single())
		compose.onNodeWithContentDescription("Notas").performClick()
		compose.onNodeWithText("Práctica  1").assertIsDisplayed()
		compose.onNodeWithText("Ejercicios").assertIsDisplayed()

		runBlocking { study.linkNote(firstTopic, noteId) }
		openStudy()
		awaitRoom { vm.state.value.topic?.notes?.isNotEmpty() == true }
		runBlocking { database.noteDao.deleteNotes(listOf(noteId)) }
		awaitRoom { vm.state.value.notes.isEmpty() }
		compose.onNodeWithText("Nota no disponible").assertIsDisplayed()
		compose.onNodeWithContentDescription("Desvincular nota no disponible").performClick()
		awaitRoom { vm.state.value.topic?.notes?.isEmpty() == true }
		compose.onNodeWithText("Nota no disponible").assertDoesNotExist()
	}

	private fun screenshot(name: String) {
		compose.waitForIdle()
		compose.runOnIdle {
			val view = compose.activity.window.decorView
			val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
			fun invalidateLayers(node: android.view.View) {
				node.javaClass.methods.firstOrNull { it.name == "invalidateDescendants" && it.parameterCount == 0 }?.invoke(node)
				if (node is android.view.ViewGroup) for (i in 0 until node.childCount) invalidateLayers(node.getChildAt(i))
			}
			invalidateLayers(view)
			view.draw(android.graphics.Canvas(bitmap))
			java.io.File("/tmp/cleanmind-ui-$name.png").outputStream().use {
				bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
			}
		}
	}

	/** Two notebooks, one half studied, with notes linked to its topics. */
	private fun studyScreen(dark: Boolean = true): StudyRepository {
		val context = compose.activity.applicationContext
		database = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		val notes = NoteRepositoryImpl(database.noteDao, context)
		val study = StudyRepository(database)
		runBlocking {
			val redes = study.saveOutline(null, StudyOutline("Redes", "Aprobar el parcial de enero",
				listOf("Modelo OSI", "Direcciones IP y subredes", "DNS", "Enrutamiento dinámico", "Seguridad perimetral")))
			study.saveOutline(null, StudyOutline("Kubernetes", topics = listOf("Pods", "Servicios")))
			val topics = study.observeNotebooks().first().first { it.id == redes }.topics
			study.setStatus(topics[0].id, com.example.cleannotes.study.StudyStatus.REVIEWED)
			study.setStatus(topics[1].id, com.example.cleannotes.study.StudyStatus.STUDYING)
			listOf("Ejercicios de subredes", "Resumen de CIDR").forEach { title ->
				val id = notes.saveNote(Note(title = title, content = "", timestamp = 10))
				study.linkNote(topics[1].id, id)
			}
		}
		compose.setContent {
			val model = remember { StudyViewModel(study, notes, AIWorld().service, SavedStateHandle()).also { vm = it } }
			val general = remember { NotesViewModel(notes, SavedStateHandle()).also { notebook = it } }
			val state by general.uiState.collectAsState()
			CleanMindTheme(darkTheme = dark) {
				NotebookScreen(
					state.copy(selectedTab = NotesTab.STUDY), general::onTabSelected, general::onQueryChange, {}, {}, {}, {}, {},
					studyNested = model.state.collectAsState().value.notebookId != null,
					studyContent = { bottomSpace ->
						StudyScreen(model, bottomSpace, true, onOpenNote = {}, onCreateNote = {}, onAISettings = {})
					},
				)
			}
		}
		awaitRoom { !vm.state.value.loading && vm.state.value.notebooks.size == 2 }
		// The list draws a frame after the state arrives; wait for it before tapping a row.
		awaitRoom { compose.onAllNodesWithText("Redes").fetchSemanticsNodes().isNotEmpty() }
		return study
	}

	private fun SemanticsNodeInteraction.size() = fetchSemanticsNode().boundsInRoot

	@Test
	fun studyMovesFromNotebookToTopicWithFewTapsAndReadsWellWithTalkBack() {
		studyScreen()
		screenshot("study-notebooks")
		compose.onNodeWithContentDescription("Crear cuaderno con IA").assertIsDisplayed()
		compose.onNodeWithText("1 de 5 temas repasados").assertIsDisplayed()
		compose.onNodeWithText("Redes").performClick()
		awaitRoom { vm.state.value.notebook != null }
		screenshot("study-notebook")

		// The header works like a top app bar: a 48 dp way back and the notebook's menu.
		listOf("Volver a Cuadernos", "Acciones del cuaderno").forEach {
			val bounds = compose.onNodeWithContentDescription(it).assertIsDisplayed().size()
			assertTrue(it, bounds.width >= 48f && bounds.height >= 48f)
		}
		compose.onNodeWithContentDescription("Progreso del cuaderno: 1 de 5 temas repasados").assertIsDisplayed()
		compose.onNodeWithText("En curso · 2 apuntes").assertIsDisplayed()
		// TalkBack reorders without opening the menu; the first topic cannot go up.
		val first = compose.onNode(hasText("Modelo OSI") and hasClickAction())
		val actions = first.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
		assertEquals(listOf("Bajar tema", "Renombrar tema", "Eliminar tema"), actions)
		compose.runOnIdle {
			first.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Bajar tema" }.action()
		}
		awaitRoom { vm.state.value.notebook?.topics?.first()?.title == "Direcciones IP y subredes" }

		// The next topic is one tap away, and its status changes with one more.
		compose.onNodeWithContentDescription("Siguiente tema: Direcciones IP y subredes, en curso").performClick()
		awaitRoom { vm.state.value.topic?.title == "Direcciones IP y subredes" }
		screenshot("study-topic")
		listOf("Pendiente", "En curso", "Repasado").forEach {
			assertTrue(it, compose.onNodeWithText(it).size().height >= 48f)
		}
		compose.onNodeWithText("En curso").assertIsSelected()
		compose.onNodeWithContentDescription("Desvincular Resumen de CIDR").assertIsDisplayed()
		compose.onNodeWithText("Repasado").performClick()
		awaitRoom { vm.state.value.topic?.status == com.example.cleannotes.study.StudyStatus.REVIEWED }
		compose.onNodeWithText("Repasado").assertIsSelected()
		// Finishing a topic offers the next one right there.
		compose.onNodeWithContentDescription("Siguiente tema: DNS, pendiente").performScrollTo().performClick()
		awaitRoom { vm.state.value.topic?.title == "DNS" }
		compose.onNodeWithContentDescription("Volver a Redes").performClick()
		awaitRoom { vm.state.value.topicId == null }
		compose.onNodeWithContentDescription("Progreso del cuaderno: 2 de 5 temas repasados").assertIsDisplayed()
		compose.onNodeWithContentDescription("Volver a Cuadernos").performClick()
		awaitRoom { vm.state.value.notebookId == null }
		compose.onNodeWithText("2 de 5 temas repasados").assertIsDisplayed()
	}

	@Test
	fun studyKeepsEveryWordWithLargeText() {
		org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
		studyScreen(dark = false)
		compose.onNodeWithText("Redes").performClick()
		awaitRoom { vm.state.value.notebook != null }
		// Side by side they would not fit, so the actions stack instead of cutting their labels.
		val create = compose.onNodeWithText("Nuevo tema").size()
		val ai = compose.onNodeWithContentDescription("Añadir temas con IA").size()
		assertTrue(create.bottom <= ai.top)
		compose.onNodeWithText("Siguiente tema", substring = true, useUnmergedTree = true).assertExists()
		compose.onNodeWithContentDescription("Siguiente tema", substring = true).performClick()
		awaitRoom { vm.state.value.topic != null }
		screenshot("study-topic-large-text")
		// The status becomes a list of whole words, one radio button each.
		val options = listOf("Pendiente", "En curso", "Repasado").map { compose.onNodeWithText(it).size() }
		options.zipWithNext().forEach { (upper, lower) -> assertTrue(upper.bottom <= lower.top) }
		compose.onNodeWithText("En curso").assertIsSelected()
		compose.onNodeWithText("Repasado").performClick()
		awaitRoom { vm.state.value.topic?.status == com.example.cleannotes.study.StudyStatus.REVIEWED }
	}
}
