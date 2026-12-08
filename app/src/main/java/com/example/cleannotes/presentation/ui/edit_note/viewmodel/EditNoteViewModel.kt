package com.example.cleannotes.presentation.ui.edit_note.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.presentation.ui.edit_note.EditNoteEvent
import com.example.cleannotes.presentation.ui.edit_note.EditNoteUiState
import com.example.cleannotes.presentation.ui.edit_note.EditorContext
import com.example.cleannotes.presentation.ui.edit_note.NoteBody
import com.example.cleannotes.presentation.ui.edit_note.NoteTarget
import com.example.cleannotes.presentation.ui.edit_note.SaveStatus
import com.example.cleannotes.presentation.ui.edit_note.blocks.EditorHistoryStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@HiltViewModel(assistedFactory = EditNoteViewModel.Factory::class)
class EditNoteViewModel
@AssistedInject
constructor(
	private val repository: NoteRepository,
	private val savedStateHandle: SavedStateHandle,
	@Assisted private val noteId: Int?,
	@Assisted private val reminder: Boolean,
	@Assisted private val studyTopicId: String? = null,
) : ViewModel() {
	@AssistedFactory
	interface Factory {
		fun create(noteId: Int?, reminder: Boolean, studyTopicId: String?): EditNoteViewModel
	}

	private val _uiState =
		MutableStateFlow(
			EditNoteUiState(
				title = savedStateHandle["draftTitle"] ?: "",
				body = NoteBody.of(savedStateHandle.get<String>("draftContent") ?: ""),
				isReminder = savedStateHandle["draftReminder"] ?: reminder,
				hasChanges = savedStateHandle["hasChanges"] ?: false,
			)
		)
	val uiState = _uiState.asStateFlow()
	private val currentId = MutableStateFlow<Int?>(savedStateHandle["savedNoteId"] ?: noteId)
	private var currentNoteId: Int?
		get() = currentId.value
		set(value) {
			currentId.value = value
		}
	private val initialFolder =
		MutableStateFlow<Int>(savedStateHandle["initialFolder"] ?: 0)
	private var savedTitle = ""
	/** The name in storage, which differs from the field when the note was saved without one. */
	private var storedTitle = ""
	private var savedBody = NoteBody.EMPTY
	private var debounceJob: Job? = null
	/** Bounds the time that continuous typing can go unsaved. */
	private var deadlineJob: Job? = null
	private val saveMutex = Mutex()
	/** In memory only: it ends with the editing session and is never stored. */
	val history = EditorHistoryStore()
	/** The note was deleted or its draft discarded: nothing may write it again. */
	private var abandoned = false

	private val studyRequestId = studyTopicId?.let {
		savedStateHandle.get<String>("studyRequestId") ?: java.util.UUID.randomUUID().toString().also { id ->
			savedStateHandle["studyRequestId"] = id
		}
	}

	/** Collected only while the editor is on screen. */
	val context =
		combine(
				repository.observeLibrary(),
				repository.observeFolders(),
				currentId,
				initialFolder,
			) { library, folders, id, chosen ->
				val notes = library.notes
				val current = notes.firstOrNull { it.id == id }
				EditorContext(
					loaded = true,
					noteId = id,
					notes =
						notes
							.filter { it.id != null && it.id != id }
							.map {
								NoteTarget(
									requireNotNull(it.id),
									it.title,
									it.creationTimestamp(),
									it.isReminder,
										isStudyNote = it.id in library.studyNoteIds,
								)
							},
					folders = folders,
					folderId = if (current != null) current.folderId else chosen.takeIf { it > 0 },
					inStudy = studyTopicId != null || id in library.studyNoteIds,
				)
			}
			.catch { emit(EditorContext()) }
			.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorContext())

	init {
		currentNoteId?.let { id ->
			_uiState.update { it.copy(isLoading = true) }
			viewModelScope.launch {
				try {
					val note = repository.getNote(id) ?: error("Note not found")
					check(!NoteDocument.isUnreadable(note.content)) { "Unreadable note" }
					savedTitle = note.title
					storedTitle = note.title
					savedBody = NoteBody.of(note.content)
					// A draft without pending changes is only a copy, and storage may be newer.
					val pending = savedStateHandle.get<Boolean>("hasChanges") == true
					val restoredTitle = pending && savedStateHandle.contains("draftTitle")
					val restoredBody = pending && savedStateHandle.contains("draftContent")
					_uiState.update { state ->
						val title = if (restoredTitle) state.title else note.title
						val body = if (restoredBody) state.body else savedBody
						val changed = title != savedTitle || body != savedBody
						state.copy(
							title = title,
							body = body,
							isReminder = note.isReminder,
							hasChanges = changed,
							saveStatus = if (changed) SaveStatus.IDLE else SaveStatus.SAVED,
							revision = state.revision + 1,
						)
					}
				} catch (e: CancellationException) {
					throw e
				} catch (_: Exception) {
					_uiState.update { it.copy(loadFailed = true, saveStatus = SaveStatus.ERROR) }
				} finally {
					_uiState.update { it.copy(isLoading = false) }
				}
			}
		}
	}

	fun setInitialFolder(folderId: Int?) {
		if (currentNoteId == null && !savedStateHandle.contains("initialFolder")) {
			chooseFolder(folderId)
		}
	}

	private fun chooseFolder(folderId: Int?) {
		savedStateHandle["initialFolder"] = folderId ?: 0
		initialFolder.value = folderId ?: 0
	}

	fun moveToFolder(folderId: Int?) {
		chooseFolder(folderId)
		viewModelScope.launch {
			// Waits for a pending first save, so the choice is never lost between both writes.
			saveMutex.withLock {
				val id = currentNoteId ?: return@withLock
				try {
					repository.moveNote(id, folderId)
				} catch (e: CancellationException) {
					throw e
				} catch (_: Exception) {
					_uiState.update { it.copy(actionError = "No se pudo mover la nota.") }
				}
			}
		}
	}

	fun clearActionError() {
		_uiState.update { it.copy(actionError = null) }
	}

	fun onEvent(event: EditNoteEvent) {
		val state = uiState.value
		if (state.isLoading || state.loadFailed || state.isClosing || state.exitRequested) return
		if (abandoned) return
		val edited =
			when (event) {
				is EditNoteEvent.EnteredTitle -> state.copy(title = event.value)
				is EditNoteEvent.EnteredContent -> state.copy(body = NoteBody.of(event.value))
				is EditNoteEvent.EnteredDocument -> state.copy(body = NoteBody.of(event.document))
			}
		// A new note left empty has nothing pending: it is never stored.
		val nothing =
			!edited.isReminder &&
				currentNoteId == null &&
				edited.title.isBlank() &&
				edited.body.document.isEmpty
		val changed = !nothing && (edited.title != savedTitle || edited.body != savedBody)
		_uiState.value =
			edited.copy(
				hasChanges = changed,
				saveStatus =
					if (!changed && currentNoteId != null) SaveStatus.SAVED else SaveStatus.IDLE,
			)
		savedStateHandle["draftTitle"] = edited.title
		savedStateHandle["draftReminder"] = edited.isReminder
		savedStateHandle["hasChanges"] = changed
		debounceJob?.cancel()
		if (edited.isReminder) {
			rememberDraft()
			return
		}
		debounceJob = viewModelScope.launch {
			delay(DEBOUNCE_MILLIS)
			save()
		}
		if (changed && deadlineJob?.isActive != true)
			deadlineJob = viewModelScope.launch {
				delay(MAX_UNSAVED_MILLIS)
				save()
			}
	}

	/** Stores pending changes at once, for instance when the app goes to the background. */
	fun flush() {
		val state = uiState.value
		if (state.isLoading || state.loadFailed || abandoned || !state.hasChanges) return
		rememberDraft()
		if (state.isReminder) return
		debounceJob?.cancel()
		save()
	}

	/** Not a child of the waiting job: a write that has started is never cancelled by typing. */
	private fun save() {
		viewModelScope.launch { persist() }
	}

	fun saveAndClose() {
		if (uiState.value.isClosing || uiState.value.exitRequested) return
		_uiState.update { it.copy(isClosing = true) }
		debounceJob?.cancel()
		viewModelScope.launch {
			try {
				// Always join an in-flight write, even if the user reverted the draft.
				if (!persist()) return@launch
				_uiState.update { it.copy(exitRequested = true) }
			} finally {
				_uiState.update { it.copy(isClosing = false) }
			}
		}
	}

	/** The user chose to lose the pending changes. */
	fun discard() {
		abandoned = true
		debounceJob?.cancel()
		deadlineJob?.cancel()
	}

	fun delete() {
		if (uiState.value.isClosing || uiState.value.exitRequested) return
		_uiState.update { it.copy(isClosing = true) }
		abandoned = true
		debounceJob?.cancel()
		deadlineJob?.cancel()
		viewModelScope.launch {
			try {
				// After any write in flight, so that it cannot bring the note back.
				saveMutex.withLock {
					currentNoteId?.let { repository.deleteNotes(setOf(it)) }
				}
				_uiState.update { it.copy(exitRequested = true) }
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				abandoned = false
				_uiState.update { it.copy(actionError = "No se pudo eliminar la nota.") }
			} finally {
				_uiState.update { it.copy(isClosing = false) }
			}
		}
	}

	/** Stores the draft first, so the assistant reads and changes what is on screen. */
	fun saveForAssistant(onSaved: (noteId: Int?) -> Unit) {
		val state = uiState.value
		if (state.isLoading || state.loadFailed || state.isClosing) return
		debounceJob?.cancel()
		viewModelScope.launch { if (persist()) onSaved(currentNoteId) }
	}

	fun reloadAfterExternalChange(ids: Set<Int>) {
		if (currentNoteId in ids) refreshFromStorage()
	}

	/**
	 * Adopts a change written elsewhere, for instance by the assistant while this editor was behind
	 * another screen. Unsaved edits are never overwritten.
	 */
	fun refreshFromStorage() {
		val id = currentNoteId ?: return
		viewModelScope.launch {
			saveMutex.withLock {
				val state = uiState.value
				if (state.isLoading || state.loadFailed || abandoned) return@withLock
				val note =
					try {
						repository.getNote(id)
							?: return@withLock leaveDeleted()
					} catch (e: CancellationException) {
						throw e
					} catch (_: Exception) {
						return@withLock
					}
				// Typing may have resumed while the note was read.
				if (uiState.value.hasChanges) return@withLock
				if (NoteDocument.isUnreadable(note.content)) return@withLock
				val body = NoteBody.of(note.content)
				// The editor holds the document it wrote; storing it only adds the creation date.
				val renamed = note.title != storedTitle
				val unchanged =
					!renamed &&
						body.document.copy(createdAt = null) ==
							savedBody.document.copy(createdAt = null)
				if (unchanged) return@withLock
				if (renamed) savedTitle = note.title
				storedTitle = note.title
				savedBody = body
				_uiState.update {
					it.copy(
						title = savedTitle,
						body = body,
						saveStatus = SaveStatus.SAVED,
						revision = it.revision + 1,
					)
				}
				rememberDraft()
			}
		}
	}

	/** The note was deleted elsewhere: writing the draft would bring it back. */
	private fun leaveDeleted() {
		abandoned = true
		debounceJob?.cancel()
		deadlineJob?.cancel()
		savedStateHandle["hasChanges"] = false
		_uiState.update { it.copy(hasChanges = false, exitRequested = true) }
	}

	private suspend fun persist(): Boolean = saveMutex.withLock {
		val state = uiState.value
		if (state.isLoading || state.loadFailed) return@withLock false
		if (abandoned || !state.hasChanges) return@withLock true
		val document = state.body.document
		if (state.title.isBlank() && document.isEmpty && currentNoteId == null)
			return@withLock true
		rememberDraft()
		_uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
		try {
			// A started write completes and is recorded even if the screen goes away.
			withContext(NonCancellable) {
				val id = currentNoteId
				if (id != null && repository.getNote(id) == null) return@withContext leaveDeleted()
				val name = state.title.ifBlank { document.fallbackTitle() }
				val note = Note(
					id,
					name,
					state.content,
					System.currentTimeMillis(),
					state.isReminder,
					folderId = initialFolder.value.takeIf { it > 0 },
				)
				currentNoteId = if (id == null && studyTopicId != null)
					repository.saveStudyNote(note, studyTopicId, requireNotNull(studyRequestId))
				else repository.saveNote(note)
				savedStateHandle["savedNoteId"] = currentNoteId
				savedTitle = state.title
				storedTitle = name
				savedBody = state.body
				_uiState.update {
					val changed = it.title != savedTitle || it.body != savedBody
					it.copy(
						hasChanges = changed,
						saveStatus = if (changed) SaveStatus.IDLE else SaveStatus.SAVED,
					)
				}
				if (!uiState.value.hasChanges) deadlineJob?.cancel()
				rememberDraft()
			}
			true
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			_uiState.update { it.copy(saveStatus = SaveStatus.ERROR) }
			false
		}
	}

	/**
	 * Keeps the draft for process recreation. Very long notes are left to the database: saved
	 * instance state has a small size limit.
	 */
	private fun rememberDraft() {
		val state = uiState.value
		savedStateHandle["draftTitle"] = state.title
		if (state.content.length <= MAX_DRAFT_CHARS) savedStateHandle["draftContent"] = state.content
		else savedStateHandle.remove<String>("draftContent")
		savedStateHandle["draftReminder"] = state.isReminder
		savedStateHandle["hasChanges"] = state.hasChanges
	}

	/** A last attempt for paths that remove the editor without asking it to close. */
	@OptIn(DelicateCoroutinesApi::class)
	override fun onCleared() {
		val state = uiState.value
		if (!abandoned && state.hasChanges && !state.isReminder)
			GlobalScope.launch(Dispatchers.Main.immediate) { persist() }
	}

	companion object {
		const val DEBOUNCE_MILLIS = 600L
		const val MAX_UNSAVED_MILLIS = 5_000L
		private const val MAX_DRAFT_CHARS = 100_000
	}
}
