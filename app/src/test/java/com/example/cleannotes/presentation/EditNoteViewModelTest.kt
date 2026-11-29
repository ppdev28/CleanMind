package com.example.cleannotes.presentation

import androidx.lifecycle.SavedStateHandle
import com.example.cleannotes.model.Note
import com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent
import com.example.cleannotes.presentation.ui.edit_note.SaveStatus
import com.example.cleannotes.presentation.ui.edit_note.viewmodel.EditNoteViewModel
import com.example.cleannotes.testing.FakeNoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditNoteViewModelTest {
	private val dispatcher = StandardTestDispatcher()
	private val repository = FakeNoteRepository()

	@Before
	fun setUp() {
		Dispatchers.setMain(dispatcher)
	}

	@After
	fun tearDown() {
		Dispatchers.resetMain()
	}

	private fun editor(
		state: SavedStateHandle = SavedStateHandle(),
		noteId: Int? = null,
		reminder: Boolean = false,
	) = EditNoteViewModel(repository, state, noteId, reminder)

	@Test
	fun fileOnlyNotesPersistAndTheLastAttachmentCanBeRemoved() = runTest(dispatcher) {
		val editor = editor()
		val doc = com.example.cleannotes.model.NoteDocument(
			files = listOf(
				com.example.cleannotes.model.NoteFile(
					"test.bin",
					"Informe.pdf",
					"application/pdf",
					12
				)
			)
		)
		editor.onEvent(EditNoteEvent.EnteredContent(doc.encode())); advanceUntilIdle()
		assertEquals("Informe.pdf", repository.notes.values.single().title)
		editor.onEvent(
			EditNoteEvent.EnteredContent(
				doc.copy(files = emptyList()).encode()
			)
		); advanceUntilIdle()
		assertTrue(com.example.cleannotes.model.NoteDocument.decode(repository.notes.values.single().content).files.isEmpty())
	}

	@Test
	fun repeatedAutosavesUpdateTheInsertedNote() =
		runTest(dispatcher) {
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Una idea"))
			advanceUntilIdle()
			editor.onEvent(EditNoteEvent.EnteredContent("Primer párrafo"))
			advanceUntilIdle()
			editor.onEvent(EditNoteEvent.EnteredContent("Segundo párrafo"))
			advanceUntilIdle()
			assertEquals(1, repository.notes.size)
			assertEquals("Segundo párrafo", repository.notes.values.single().content)
			assertEquals(SaveStatus.SAVED, editor.uiState.value.saveStatus)
		}

	@Test
	fun closingImmediatelyFlushesThePendingEdit() =
		runTest(dispatcher) {
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Antes de salir"))
			editor.saveAndClose()
			advanceUntilIdle()
			assertTrue(editor.uiState.value.exitRequested)
			assertEquals("Antes de salir", repository.notes.values.single().title)
		}

	@Test
	fun typingDuringASlowInsertDoesNotCreateDuplicates() =
		runTest(dispatcher) {
			repository.writeDelay = 1_000
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Borrador"))
			advanceTimeBy(601)
			runCurrent()
			assertEquals(SaveStatus.SAVING, editor.uiState.value.saveStatus)
			editor.onEvent(EditNoteEvent.EnteredTitle("Idea terminada"))
			advanceUntilIdle()
			assertEquals(1, repository.notes.size)
			assertEquals("Idea terminada", repository.notes.values.single().title)
			assertFalse(editor.uiState.value.hasChanges)
		}

	@Test
	fun failedSaveKeepsTheDraftAndDoesNotClose() =
		runTest(dispatcher) {
			repository.failWrites = true
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("No perder"))
			editor.saveAndClose()
			advanceUntilIdle()
			assertFalse(editor.uiState.value.exitRequested)
			assertTrue(editor.uiState.value.hasChanges)
			assertEquals(SaveStatus.ERROR, editor.uiState.value.saveStatus)
			repository.failWrites = false
			editor.saveAndClose()
			advanceUntilIdle()
			assertTrue(editor.uiState.value.exitRequested)
			assertEquals("No perder", repository.notes.values.single().title)
		}

	@Test
	fun editingAReminderPreservesItsTypeWithoutDisplayingTheMarker() =
		runTest(dispatcher) {
			repository.notes[7] = Note(7, "Comprar pan", "", 0, isReminder = true)
			val editor = editor(noteId = 7)
			advanceUntilIdle()
			assertTrue(editor.uiState.value.isReminder)
			assertEquals("", editor.uiState.value.content)
			editor.onEvent(EditNoteEvent.EnteredTitle("Comprar leche"))
			advanceUntilIdle()
			assertEquals("Comprar pan", repository.notes[7]?.title)
			editor.saveAndClose()
			advanceUntilIdle()
			assertEquals(1, repository.notes.size)
			assertTrue(repository.notes[7]?.isReminder == true)
			assertEquals("Comprar leche", repository.notes[7]?.title)
		}

	@Test
	fun repeatedBackPressesCloseOnlyOnce() =
		runTest(dispatcher) {
			repository.writeDelay = 1_000
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Una sola salida"))
			editor.saveAndClose()
			editor.saveAndClose()
			advanceUntilIdle()
			assertTrue(editor.uiState.value.exitRequested)
			assertEquals(1, repository.writes)
			assertEquals(1, repository.notes.size)
		}

	@Test
	fun revertingToSavedTextShowsSavedStatus() =
		runTest(dispatcher) {
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Original"))
			advanceUntilIdle()
			editor.onEvent(EditNoteEvent.EnteredTitle("Cambio temporal"))
			editor.onEvent(EditNoteEvent.EnteredTitle("Original"))
			assertFalse(editor.uiState.value.hasChanges)
			assertEquals(SaveStatus.SAVED, editor.uiState.value.saveStatus)
			advanceUntilIdle()
			assertEquals(1, repository.notes.size)
		}

	@Test
	fun markdownFallbackTitleDoesNotExposeSourceMarkers() = runTest(dispatcher) {
		val editor = editor()
		editor.onEvent(
			EditNoteEvent.EnteredContent(
				com.example.cleannotes.model.NoteDocument(
					text = "# Ciencia\n\n**La luz**",
					markdown = true
				).encode()
			)
		)
		advanceUntilIdle()
		assertEquals("Ciencia", repository.notes.values.single().title)
	}

	@Test
	fun optionalTitleUsesBodyAsFallbackWithoutLosingContent() =
		runTest(dispatcher) {
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredContent("Una idea sin título"))
			editor.saveAndClose()
			advanceUntilIdle()
			assertTrue(editor.uiState.value.exitRequested)
			assertFalse(editor.uiState.value.hasChanges)
			assertEquals("Una idea sin título", repository.notes.values.single().title)
			assertEquals("Una idea sin título", repository.notes.values.single().content)
		}

	@Test
	fun restoredDraftRetainsItsTextAndUpdatesTheSameNote() =
		runTest(dispatcher) {
			repository.notes[7] = Note(7, "Original", "Contenido", 0)
			val state =
				SavedStateHandle(
					mapOf(
						"savedNoteId" to 7,
						"draftTitle" to "Borrador restaurado",
						"draftContent" to "Texto nuevo",
						"hasChanges" to true,
					)
				)
			val editor = editor(state)
			advanceUntilIdle()
			assertEquals("Borrador restaurado", editor.uiState.value.title)
			assertTrue(editor.uiState.value.hasChanges)
			editor.saveAndClose()
			advanceUntilIdle()
			assertEquals(1, repository.notes.size)
			assertEquals("Texto nuevo", repository.notes[7]?.content)
		}

	@Test
	fun literalRememberTextIsAnOrdinaryNote() =
		runTest(dispatcher) {
			val editor = editor()
			editor.onEvent(EditNoteEvent.EnteredTitle("Una palabra"))
			editor.onEvent(EditNoteEvent.EnteredContent("Remember"))
			advanceUntilIdle()
			assertFalse(repository.notes.values.single().isReminder)
			assertEquals("Remember", repository.notes.values.single().content)
		}

	@Test
	fun failedLoadCannotOverwriteAnExistingNote() =
		runTest(dispatcher) {
			repository.failReads = true
			val editor = editor(noteId = 7)
			advanceUntilIdle()
			editor.onEvent(EditNoteEvent.EnteredTitle("No sobrescribir"))
			editor.saveAndClose()
			advanceUntilIdle()
			assertTrue(editor.uiState.value.loadFailed)
			assertFalse(editor.uiState.value.exitRequested)
			assertEquals(0, repository.writes)
		}

	@Test
	fun newNoteRetainsTheSelectedFolderAcrossAutosaves() =
		runTest(dispatcher) {
			val editor = editor()
			editor.setInitialFolder(4)
			editor.setInitialFolder(7)
			editor.onEvent(EditNoteEvent.EnteredTitle("Idea del trabajo"))
			advanceUntilIdle()
			assertEquals(4, repository.notes.values.single().folderId)
			editor.onEvent(EditNoteEvent.EnteredContent("Más información"))
			advanceUntilIdle()
			assertEquals(4, repository.notes.values.single().folderId)
			assertEquals(1, repository.notes.size)
		}

	private fun blocks(vararg text: String) =
		com.example.cleannotes.model.NoteDocument(
			blocks =
				text.mapIndexed { index, value ->
					com.example.cleannotes.model.blocks.textBlock(value, id = "b$index")
				}
		)

	@Test
	fun blockDocumentsAreSavedAndReopenedAsTheyWere() = runTest(dispatcher) {
		val first = editor()
		val document = blocks("Primera línea", "Segunda")
		first.onEvent(EditNoteEvent.EnteredDocument(document))
		advanceUntilIdle()
		val saved = repository.notes.values.single()
		assertEquals("Primera línea", saved.title)
		assertEquals(document, saved.document)
		val reopened = editor(noteId = saved.id)
		advanceUntilIdle()
		assertEquals(document, reopened.uiState.value.body.document)
		assertEquals(1, reopened.uiState.value.revision)
		assertEquals(1, repository.writes)
	}

	@Test
	fun aNewNoteWithOnlyAnEmptyBlockIsNotStored() = runTest(dispatcher) {
		val editor = editor()
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("")))
		editor.saveAndClose()
		advanceUntilIdle()
		assertTrue(editor.uiState.value.exitRequested)
		assertEquals(0, repository.writes)
	}

	@Test
	fun continuousTypingIsStillSavedWithinTheDeadline() = runTest(dispatcher) {
		val editor = editor()
		repeat(30) { index ->
			editor.onEvent(EditNoteEvent.EnteredDocument(blocks("palabra $index")))
			advanceTimeBy(300)
		}
		runCurrent()
		assertTrue(repository.writes >= 1)
		assertTrue(repository.writes < 5)
		advanceUntilIdle()
		assertEquals("palabra 29", repository.notes.values.single().document.bodyText)
		assertEquals(1, repository.notes.size)
	}

	@Test
	fun leavingTheAppStoresPendingChangesAtOnce() = runTest(dispatcher) {
		val state = SavedStateHandle()
		val editor = editor(state)
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("Antes de salir")))
		editor.flush()
		runCurrent()
		assertEquals(1, repository.writes)
		assertEquals(repository.notes.values.single().document.bodyText, "Antes de salir")
		assertTrue(state.get<String>("draftContent")!!.contains("Antes de salir"))
		// Nothing pending: nothing is written again.
		editor.flush()
		advanceUntilIdle()
		assertEquals(1, repository.writes)
	}

	@Test
	fun returningToTheStoredBodyWritesNothing() = runTest(dispatcher) {
		val stored = com.example.cleannotes.model.NoteDocument("Antigua").encode()
		repository.notes[3] = Note(3, "Vieja", stored, 5)
		val editor = editor(noteId = 3)
		advanceUntilIdle()
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("Cambio")))
		editor.onEvent(
			EditNoteEvent.EnteredDocument(
				com.example.cleannotes.model.NoteDocument.decode(stored)
			)
		)
		editor.saveAndClose()
		advanceUntilIdle()
		assertEquals(0, repository.writes)
		assertEquals(stored, repository.notes[3]!!.content)
	}

	@Test
	fun anUnreadableNoteOpensAsAFailureAndStaysUntouched() = runTest(dispatcher) {
		val damaged = "\u001eCleanMind:document:2\n{\"blocks\":"
		repository.notes[3] = Note(3, "Dañada", damaged, 5)
		val editor = editor(noteId = 3)
		advanceUntilIdle()
		assertTrue(editor.uiState.value.loadFailed)
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("Encima")))
		editor.flush()
		editor.saveAndClose()
		advanceUntilIdle()
		assertEquals(0, repository.writes)
		assertEquals(damaged, repository.notes[3]!!.content)
	}

	@Test
	fun deletingDuringASlowSaveDoesNotBringTheNoteBack() = runTest(dispatcher) {
		repository.writeDelay = 1_000
		val editor = editor()
		editor.onEvent(EditNoteEvent.EnteredTitle("Temporal"))
		advanceTimeBy(700)
		editor.delete()
		editor.onEvent(EditNoteEvent.EnteredTitle("Tarde"))
		advanceUntilIdle()
		assertTrue(repository.notes.isEmpty())
		assertTrue(editor.uiState.value.exitRequested)
		editor.flush()
		advanceUntilIdle()
		assertTrue(repository.notes.isEmpty())
	}

	@Test
	fun aFailedDeletionKeepsTheNoteAndSaysSo() = runTest(dispatcher) {
		repository.notes[3] = Note(3, "Nota", "Texto", 5)
		val editor = editor(noteId = 3)
		advanceUntilIdle()
		repository.failDeletes = true
		editor.delete()
		advanceUntilIdle()
		assertFalse(editor.uiState.value.exitRequested)
		assertNotNull(editor.uiState.value.actionError)
		editor.onEvent(EditNoteEvent.EnteredTitle("Sigue viva"))
		advanceUntilIdle()
		assertEquals("Sigue viva", repository.notes[3]!!.title)
	}

	@Test
	fun discardedChangesAreNeverWritten() = runTest(dispatcher) {
		repository.failWrites = true
		val editor = editor()
		editor.onEvent(EditNoteEvent.EnteredTitle("Descartar"))
		advanceUntilIdle()
		repository.failWrites = false
		editor.discard()
		editor.flush()
		advanceUntilIdle()
		assertEquals(0, repository.writes)
	}

	@Test
	fun aDraftWithoutStoredBodyRestoresTheDatabaseContent() = runTest(dispatcher) {
		repository.notes[7] = Note(7, "Original", "Contenido largo", 0)
		val editor =
			editor(
				SavedStateHandle(
					mapOf("savedNoteId" to 7, "draftTitle" to "Original", "hasChanges" to false)
				)
			)
		advanceUntilIdle()
		assertEquals("Contenido largo", editor.uiState.value.content)
		assertFalse(editor.uiState.value.hasChanges)
	}

	@Test
	fun anOutsideChangeReloadsTheEditorOnlyWithoutPendingEdits() = runTest(dispatcher) {
		val editor = editor()
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("Uno")))
		advanceUntilIdle()
		val id = repository.notes.keys.single()
		// The repository adds the creation date when storing.
		val stored = repository.notes.getValue(id)
		repository.notes[id] =
			stored.copy(content = stored.document.copy(createdAt = 9).encode())
		editor.refreshFromStorage()
		advanceUntilIdle()
		assertEquals(0, editor.uiState.value.revision)
		repository.notes[id] =
			stored.copy(content = stored.document.appendText("Del asistente").encode())
		editor.reloadAfterExternalChange(setOf(id))
		advanceUntilIdle()
		assertEquals(1, editor.uiState.value.revision)
		assertTrue(editor.uiState.value.body.document.bodyText.contains("Del asistente"))
	}

	@Test
	fun anOldDraftWithoutPendingChangesNeverOverridesStorage() = runTest(dispatcher) {
		repository.notes[7] = Note(7, "Más reciente", "Contenido nuevo", 0)
		val editor =
			editor(
				SavedStateHandle(
					mapOf(
						"savedNoteId" to 7,
						"draftTitle" to "Antiguo",
						"draftContent" to "Contenido viejo",
						"hasChanges" to false,
					)
				)
			)
		advanceUntilIdle()
		assertEquals("Más reciente", editor.uiState.value.title)
		assertEquals("Contenido nuevo", editor.uiState.value.content)
		editor.flush()
		advanceUntilIdle()
		assertEquals(0, repository.writes)
	}

	@Test
	fun aNewNoteEmptiedAgainHasNothingPending() = runTest(dispatcher) {
		val editor = editor()
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("a")))
		assertTrue(editor.uiState.value.hasChanges)
		editor.onEvent(EditNoteEvent.EnteredDocument(blocks("")))
		assertFalse(editor.uiState.value.hasChanges)
		advanceUntilIdle()
		assertEquals(0, repository.writes)
	}

	@Test
	fun comparingWithTheStoredBodyNeverEncodesTheEditedDocument() {
		val edited = blocks("Uno", "Dos")
		val stored = com.example.cleannotes.presentation.ui.edit_note.NoteBody.of(edited.encode())
		val typed = com.example.cleannotes.presentation.ui.edit_note.NoteBody.of(edited)
		assertEquals(stored, typed)
		assertEquals(stored.hashCode(), typed.hashCode())
		assertNotEquals(
			stored,
			com.example.cleannotes.presentation.ui.edit_note.NoteBody.of(blocks("Uno", "dos")),
		)
	}

	@Test
	fun theChosenFolderAppliesToNewAndSavedNotes() = runTest(dispatcher) {
		val editor = editor()
		editor.moveToFolder(4)
		advanceUntilIdle()
		editor.onEvent(EditNoteEvent.EnteredTitle("En carpeta"))
		advanceUntilIdle()
		assertEquals(4, repository.notes.values.single().folderId)
		editor.moveToFolder(null)
		advanceUntilIdle()
		assertNull(repository.notes.values.single().folderId)
	}
}
