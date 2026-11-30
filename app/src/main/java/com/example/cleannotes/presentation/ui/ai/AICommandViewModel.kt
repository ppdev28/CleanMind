package com.example.cleannotes.presentation.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AICommandUiState(
	val input: String = "",
	val mode: AIMode = AIMode.ASK,
	val stepMinutes: Int = 15,
	val running: Boolean = false,
	val activity: String? = null,
	val response: String = "",
	val error: AIErrorKind? = null,
	val notice: String? = null,
	val proposals: List<ActionProposal> = emptyList(),
	val references: List<AIReference> = emptyList(),
	val tokens: Int = 0,
	val applying: Boolean = false,
)

/** Holds one command surface. Closing it cancels the request but keeps the proposals to review. */
@HiltViewModel
class AICommandViewModel
@Inject
constructor(
	settings: AISettingsRepository,
	private val service: AIService,
	private val executor: ActionExecutor,
) : ViewModel() {
	/** False hides every entry point; the rest of the app is unaffected. */
	val enabled =
		settings.settings
			.map { it.enabled }
			.catch { emit(false) }
			.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

	private val _state = MutableStateFlow(AICommandUiState())
	val state = _state.asStateFlow()

	private val changed = Channel<Set<Int>>(Channel.UNLIMITED)
	/** Ids written after a confirmation, for a screen that holds its own copy of a note. */
	val changes = changed.receiveAsFlow()

	private var request: Job? = null
	private var lastCommand: AICommand? = null

	fun onInput(value: String) {
		_state.update { it.copy(input = value.take(AIService.MAX_PROMPT_CHARS)) }
	}

	/** Selecting the active mode again returns to free conversation. */
	fun selectMode(mode: AIMode) {
		_state.update { it.copy(mode = if (it.mode == mode) AIMode.ASK else mode) }
	}

	fun setStepMinutes(minutes: Int) {
		_state.update { it.copy(stepMinutes = minutes) }
	}

	fun send(screen: AIScreenContext) {
		val current = state.value
		run(AICommand(current.input.trim(), screen, current.mode, current.stepMinutes))
	}

	fun suggest(suggestion: AISuggestion, screen: AIScreenContext) {
		if (!suggestion.immediate) {
			selectMode(suggestion.mode)
			return
		}
		// Anything already typed travels with a focused action as extra guidance.
		val typed = if (suggestion.mode == AIMode.ASK) "" else state.value.input.trim()
		run(
			AICommand(
				typed.ifEmpty { suggestion.prompt },
				screen,
				suggestion.mode,
				state.value.stepMinutes,
			)
		)
	}

	fun retry() {
		lastCommand?.let(::run)
	}

	fun cancel() {
		if (!state.value.running) return
		request?.cancel()
		_state.update {
			it.copy(running = false, activity = null, notice = "Generación cancelada.")
		}
	}

	private fun run(command: AICommand) {
		if (state.value.running || state.value.applying) return
		lastCommand = command
		_state.update {
			AICommandUiState(
				input = it.input,
				// A one-tap action leaves the field as the user had it.
				mode = it.mode,
				stepMinutes = it.stepMinutes,
				running = true,
				activity = "Pensando…",
			)
		}
		request =
			viewModelScope.launch {
				service.run(command).collect { update ->
					when (update) {
						is AIUpdate.Text ->
							_state.update { it.copy(response = update.text, activity = null) }
						is AIUpdate.Activity -> _state.update { it.copy(activity = update.label) }
						is AIUpdate.Finished -> {
							finish(update.outcome, null)
							_state.update { it.copy(input = "", mode = AIMode.ASK) }
						}
						is AIUpdate.Failed -> finish(update.partial, update.kind)
					}
				}
			}
	}

	private fun finish(outcome: AIOutcome, error: AIErrorKind?) {
		_state.update {
			it.copy(
				running = false,
				activity = null,
				response = outcome.text,
				error = error,
				notice = outcome.notice,
				proposals = outcome.proposals,
				references = outcome.references,
				tokens = outcome.usage.totalTokens,
			)
		}
	}

	fun toggle(id: String) = change(id) { it.copy(selected = !it.selected) }

	fun edit(id: String, action: AIAction) = change(id) {
		it.copy(
			action = action,
			selected = true,
			warning = null,
			error = null,
			status = ProposalStatus.PENDING,
		)
	}

	fun discard(id: String) {
		if (state.value.applying) return
		_state.update { state ->
			state.copy(proposals = state.proposals.filterNot { it.id == id && it.open })
		}
	}

	/** Drops everything not applied; applied changes stay listed as done. */
	fun discardAll() {
		if (state.value.applying) return
		_state.update { state -> state.copy(proposals = state.proposals.filterNot { it.open }) }
	}

	private fun forget(noteId: Int) {
		_state.update { state ->
			state.copy(
				references = state.references.filterNot { it.noteId == noteId },
				proposals =
					state.proposals.map {
						if (it.resultNoteId == noteId) it.copy(resultNoteId = null) else it
					},
			)
		}
	}

	private fun change(id: String, transform: (ActionProposal) -> ActionProposal) {
		if (state.value.applying) return
		replace(id) { if (it.open) transform(it) else it }
	}

	private fun replace(id: String, transform: (ActionProposal) -> ActionProposal) {
		_state.update { state ->
			state.copy(proposals = state.proposals.map { if (it.id == id) transform(it) else it })
		}
	}

	/** Applies the chosen proposals in order. Each is marked done only after it is stored. */
	fun confirm(all: Boolean) {
		val current = state.value
		if (current.applying || current.running) return
		val chosen = current.proposals.filter { it.open && (all || it.selected) }
		if (chosen.isEmpty()) return
		_state.update { it.copy(applying = true) }
		viewModelScope.launch {
			try {
				chosen.forEach { proposal ->
					replace(proposal.id) {
						it.copy(status = ProposalStatus.EXECUTING, error = null)
					}
					try {
						val noteId = executor.execute(proposal)
						replace(proposal.id) {
							it.copy(
								status = ProposalStatus.DONE,
								resultNoteId = noteId,
								warning = null,
							)
						}
						val action = proposal.action
						if (action is AIAction.DeleteItem) forget(action.targetId)
						changed.trySend(action.affected + setOfNotNull(noteId))
					} catch (error: ActionException) {
						replace(proposal.id) {
							it.copy(status = ProposalStatus.FAILED, error = error.message)
						}
					}
				}
			} finally {
				_state.update { it.copy(applying = false) }
			}
		}
	}
}
