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
import com.example.cleannotes.presentation.notebook.NotesUiState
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

	private fun awaitRoom(condition: () -> Boolean) {
		compose.waitUntil(10_000) {
			shadowOf(Looper.getMainLooper()).idle()
			condition()
		}
	}

	@After
	fun close() {
		if (::vm.isInitialized) vm.viewModelScope.cancel()
		if (::database.isInitialized) database.close()
	}

	@Test
	fun studyTabOpensNextTopicAndItsLinkedLibraryNote() {
		val context = compose.activity.applicationContext
		database = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		val notes = NoteRepositoryImpl(database.noteDao, context)
		val study = StudyRepository(database)
		val noteId = runBlocking {
			study.saveOutline(null, StudyOutline("Redes", topics = listOf("Direcciones IP", "DNS")))
			val topic = study.observeNotebooks().first().single().topics.first()
			notes.saveNote(Note(title = "Ejercicios", content = "Subredes", timestamp = 10))
				.also { study.linkNote(topic.id, it) }
		}
		var opened: Int? = null
		var createdInTopic: String? = null
		compose.setContent {
			val model = remember {
				StudyViewModel(study, notes, AIWorld().service, SavedStateHandle()).also { vm = it }
			}
			var tab by remember { mutableStateOf(NotesTab.HOME) }
			CleanMindTheme(darkTheme = true) {
				NotebookScreen(
					NotesUiState(isLoading = false, selectedTab = tab), { tab = it }, {}, {}, {}, {}, {}, {},
					studyContent = { bottomSpace ->
						StudyScreen(model, bottomSpace, tab == NotesTab.STUDY,
							onOpenNote = { opened = it }, onCreateNote = { createdInTopic = it }, onAISettings = {})
					},
				)
			}
		}
		compose.onNodeWithContentDescription("Estudio").performClick().assertIsSelected()
		awaitRoom { !vm.state.value.loading }
		compose.onNodeWithText("Redes").performClick()
		compose.onNodeWithText("Siguiente tema · Direcciones IP").performClick()
		compose.onNodeWithText("Ejercicios").performClick()
		compose.onNodeWithText("Nuevo apunte").performClick()
		assertEquals(noteId, opened)
		assertEquals(vm.state.value.topic?.id, createdInTopic)
		runBlocking { database.noteDao.deleteNotes(listOf(noteId)) }
		awaitRoom { vm.state.value.notes.isEmpty() }
		compose.onNodeWithText("Nota no disponible").assertIsDisplayed()
		compose.onNodeWithContentDescription("Desvincular nota no disponible").performClick()
		awaitRoom { vm.state.value.topic?.notes?.isEmpty() == true }
		compose.onNodeWithText("Nota no disponible").assertDoesNotExist()
	}
}
