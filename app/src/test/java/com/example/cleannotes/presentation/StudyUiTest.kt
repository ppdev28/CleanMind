package com.example.cleannotes.presentation

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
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
		compose.onNodeWithContentDescription("Estudio").performClick().assertIsSelected()
		awaitRoom { !vm.state.value.loading }
		compose.onNodeWithText("Redes").performClick()
		compose.onNodeWithText("Siguiente tema · Direcciones IP").performClick()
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
		compose.onNodeWithContentDescription("Estudio").performClick()
		awaitRoom { vm.state.value.topic?.notes?.isNotEmpty() == true }
		runBlocking { database.noteDao.deleteNotes(listOf(noteId)) }
		awaitRoom { vm.state.value.notes.isEmpty() }
		compose.onNodeWithText("Nota no disponible").assertIsDisplayed()
		compose.onNodeWithContentDescription("Desvincular nota no disponible").performClick()
		awaitRoom { vm.state.value.topic?.notes?.isEmpty() == true }
		compose.onNodeWithText("Nota no disponible").assertDoesNotExist()
	}
}
