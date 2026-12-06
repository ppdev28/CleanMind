package com.example.cleannotes.presentation.study

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.services.AICommand
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIService
import com.example.cleannotes.ai.services.AIUpdate
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.Note
import com.example.cleannotes.study.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class StudyAIState(
	val open: Boolean = false,
	val notebookId: String? = null,
	val prompt: String = "",
	val generating: Boolean = false,
	val ready: Boolean = false,
	val name: String = "",
	val objective: String = "",
	val topics: String = "",
	val error: AIErrorKind? = null,
)

data class StudyUiState(
	val notebooks: List<StudyNotebook> = emptyList(),
	val notes: List<Note> = emptyList(),
	val notebookId: String? = null,
	val topicId: String? = null,
	val loading: Boolean = true,
	val loadFailed: Boolean = false,
	val busy: Boolean = false,
	val error: String? = null,
	val revision: Int = 0,
	val ai: StudyAIState = StudyAIState(),
) {
	val notebook: StudyNotebook? get() = notebooks.firstOrNull { it.id == notebookId }
	val topic: StudyTopic? get() = notebook?.topics?.firstOrNull { it.id == topicId }
}

@HiltViewModel
class StudyViewModel @Inject constructor(
	private val repository: StudyRepository,
	private val notes: NoteRepository,
	private val aiService: AIService,
	private val savedState: SavedStateHandle,
) : ViewModel() {
	private val mutable = MutableStateFlow(StudyUiState(
		notebookId = savedState["studyNotebook"], topicId = savedState["studyTopic"],
	))
	val state = mutable.asStateFlow()
	private var observer: Job? = null
	private var generation: Job? = null

	init { retry() }

	fun retry() {
		observer?.cancel()
		mutable.update { it.copy(loading = true, loadFailed = false, error = null) }
		observer = viewModelScope.launch {
			combine(repository.observeNotebooks(), notes.observeNotes()) { books, notes -> books to notes }
				.catch {
					mutable.update { it.copy(loading = false, loadFailed = true,
						error = "No se pudo cargar Estudio. Vuelve a intentarlo.") }
				}
				.collect { (books, notes) ->
					mutable.update { it.copy(notebooks = books, notes = notes, loading = false, loadFailed = false) }
				}
		}
	}

	fun selectNotebook(id: String?) {
		savedState["studyNotebook"] = id
		savedState["studyTopic"] = null
		mutable.update { it.copy(notebookId = id, topicId = null, error = null) }
	}

	fun selectTopic(id: String?) {
		savedState["studyTopic"] = id
		mutable.update { it.copy(topicId = id, error = null) }
	}

	fun clearError() { mutable.update { it.copy(error = null) } }

	fun saveNotebook(id: String?, name: String, objective: String) = mutate {
		selectNotebook(repository.saveNotebook(id, name, objective))
	}

	fun deleteNotebook(id: String) = mutate {
		repository.deleteNotebook(id)
		selectNotebook(null)
	}

	fun saveTopic(id: String?, title: String) {
		val book = state.value.notebookId ?: return
		mutate {
			if (id == null) repository.saveOutline(book, StudyOutline(topics = listOf(title)))
			else repository.renameTopic(id, title)
		}
	}

	fun setStatus(topicId: String, status: StudyStatus) = mutate { repository.setStatus(topicId, status) }
	fun moveTopic(topicId: String, step: Int) = mutate { repository.moveTopic(topicId, step) }
	fun deleteTopic(topicId: String) = mutate {
		repository.deleteTopic(topicId)
		if (state.value.topicId == topicId) selectTopic(null)
	}
	fun linkNote(topicId: String, noteId: Int) = mutate { repository.linkNote(topicId, noteId) }
	fun unlinkNote(topicId: String, link: StudyNoteLink) = mutate { repository.unlinkNote(topicId, link) }

	private fun mutate(action: suspend () -> Unit) {
		if (state.value.busy) return
		mutable.update { it.copy(busy = true, error = null) }
		viewModelScope.launch {
			try {
				action()
				mutable.update { it.copy(revision = it.revision + 1) }
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				val message = if (e is IllegalArgumentException || e is IllegalStateException)
					e.message ?: "Revisa los datos."
				else "No se pudo guardar el cambio. Vuelve a intentarlo."
				mutable.update { it.copy(error = message) }
			} finally {
				mutable.update { it.copy(busy = false) }
			}
		}
	}

	fun openAI(notebookId: String?) {
		generation?.cancel()
		mutable.update { it.copy(ai = StudyAIState(open = true, notebookId = notebookId), error = null) }
	}

	fun updateAI(transform: (StudyAIState) -> StudyAIState) {
		if (!state.value.ai.generating && !state.value.busy)
			mutable.update { it.copy(ai = transform(it.ai)) }
	}

	fun cancelGeneration() {
		generation?.cancel()
		mutable.update { it.copy(ai = it.ai.copy(generating = false)) }
	}

	fun closeAI() {
		if (state.value.busy) return
		cancelGeneration()
		mutable.update { it.copy(ai = StudyAIState(), error = null) }
	}

	fun generate() {
		val ai = state.value.ai
		if (!ai.open || ai.generating || ai.prompt.isBlank() || state.value.busy) return
		val notebook = ai.notebookId?.let { id -> state.value.notebooks.firstOrNull { it.id == id } }
		if (ai.notebookId != null && notebook == null) {
			mutable.update { it.copy(error = "El cuaderno ya no está disponible.") }
			return
		}
		mutable.update { it.copy(ai = it.ai.copy(generating = true, error = null), error = null) }
		generation = viewModelScope.launch {
			aiService.run(AICommand(ai.prompt, mode = AIMode.STUDY_OUTLINE, studyNotebook = notebook))
				.collect { update ->
					when (update) {
						is AIUpdate.Finished -> {
							val draft = update.outcome.studyDraft
							mutable.update { it.copy(ai = it.ai.copy(
								generating = false, ready = draft != null,
								name = draft?.name.orEmpty(), objective = draft?.objective.orEmpty(),
								topics = draft?.topics?.joinToString("\n").orEmpty(),
								error = if (draft == null) AIErrorKind.INVALID_OUTPUT else null,
							)) }
						}
						is AIUpdate.Failed -> mutable.update {
							it.copy(ai = it.ai.copy(generating = false, error = update.kind))
						}
						else -> Unit
					}
				}
		}
	}

	fun saveAI() {
		val ai = state.value.ai
		if (!ai.open || !ai.ready || ai.generating) return
		val outline = StudyOutline(ai.name, ai.objective, ai.topics.lines())
		mutate {
			val id = repository.saveOutline(ai.notebookId, outline)
			mutable.update { it.copy(ai = StudyAIState()) }
			selectNotebook(id)
		}
	}
}
