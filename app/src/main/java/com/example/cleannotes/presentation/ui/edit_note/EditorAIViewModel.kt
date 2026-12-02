package com.example.cleannotes.presentation.ui.edit_note

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.services.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditorAIState(
	val running: Boolean = false,
	val activity: String? = null,
	val draft: EditorDraft? = null,
	/** An answer without anything to apply. */
	val message: String? = null,
	val error: AIErrorKind? = null,
)

/** The assistant as the editor sees it. It only ever produces drafts: it writes nothing. */
interface EditorAssistant {
	val state: StateFlow<EditorAIState>

	fun run(request: EditorRequest, noteId: Int?)

	fun retry()

	/** Cancels any request and forgets its result. */
	fun reset()
}

@HiltViewModel
class EditorAIViewModel @Inject constructor(private val service: AIService) :
	ViewModel(), EditorAssistant {
	private val _state = MutableStateFlow(EditorAIState())
	override val state = _state.asStateFlow()
	private var job: Job? = null
	private var last: AICommand? = null

	override fun run(request: EditorRequest, noteId: Int?) =
		start(
			AICommand(
				"",
				AIScreenContext(AIScreen.EDITOR, noteId),
				AIMode.EDIT,
				edit = request,
			)
		)

	override fun retry() {
		last?.let(::start)
	}

	override fun reset() {
		job?.cancel()
		last = null
		_state.value = EditorAIState()
	}

	private fun start(command: AICommand) {
		if (state.value.running) return
		last = command
		_state.value = EditorAIState(running = true, activity = "Pensando…")
		job =
			viewModelScope.launch {
				service.run(command).collect { update ->
					when (update) {
						is AIUpdate.Text -> Unit
						is AIUpdate.Activity ->
							_state.update { it.copy(activity = update.label) }
						is AIUpdate.Finished ->
							_state.value =
								EditorAIState(
									draft = update.outcome.draft,
									message =
										update.outcome.text.takeIf { update.outcome.draft == null },
								)
						is AIUpdate.Failed -> _state.value = EditorAIState(error = update.kind)
					}
				}
			}
	}
}
