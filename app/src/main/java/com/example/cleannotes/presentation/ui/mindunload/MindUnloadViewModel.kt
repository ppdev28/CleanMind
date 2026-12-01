package com.example.cleannotes.presentation.ui.mindunload

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.mindunload.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class UnloadPhase { Empty, Draft, Processing, Review, Saving, Completed, Error, Offline, QuotaExceeded }

data class MindUnloadUiState(
	val draft: UnloadDraft = UnloadDraft(),
	val phase: UnloadPhase = UnloadPhase.Empty,
	val loading: Boolean = true,
	val loadFailed: Boolean = false,
	val draftSaved: Boolean = true,
	val showReview: Boolean = false,
	val error: String? = null,
	val needsAISettings: Boolean = false,
	val savedCount: Int = 0,
) {
	val busy: Boolean get() = phase == UnloadPhase.Processing || phase == UnloadPhase.Saving
}

@HiltViewModel
class MindUnloadViewModel @Inject constructor(
	private val store: MindUnloadDraftStore,
	private val analyze: AnalyzeMindUnloadUseCase,
	private val apply: ApplyMindUnload,
) : ViewModel() {
	private val mutable = MutableStateFlow(MindUnloadUiState())
	val state = mutable.asStateFlow()
	private val writes = Mutex()
	private var autosave: Job? = null
	private var work: Job? = null
	private var leaving = false

	init { load() }

	fun load() {
		viewModelScope.launch {
			mutable.value = mutable.value.copy(loading = true, loadFailed = false, error = null)
			try {
				val draft = store.load()
				mutable.value = MindUnloadUiState(
					draft = draft,
					loading = false,
					showReview = draft.review != null,
					phase = phaseFor(draft),
					error = draft.pending?.let { "Hay un guardado pendiente. Puedes reintentarlo." },
				)
			} catch (error: CancellationException) {
				throw error
			} catch (_: Exception) {
				mutable.value = mutable.value.copy(
					phase = UnloadPhase.Error, loading = false, loadFailed = true,
					error = "No se pudo recuperar el borrador.",
				)
			}
		}
	}

	fun editText(text: String) {
		val current = mutable.value
		if (!editable(current) || text == current.draft.text) return
		updateDraft(current.draft.copy(text = text, review = null), showReview = false)
	}

	fun reviewOriginal() {
		if (!mutable.value.busy) mutable.value = mutable.value.copy(showReview = false)
	}

	fun returnToReview() {
		if (mutable.value.draft.review != null && !mutable.value.busy)
			mutable.value = mutable.value.copy(showReview = true)
	}

	fun clearDraft() {
		if (mutable.value.busy || mutable.value.loading || mutable.value.loadFailed) return
		updateDraft(UnloadDraft(), showReview = false)
		flush()
	}

	fun discardReview() {
		if (!editable(mutable.value)) return
		updateDraft(mutable.value.draft.copy(review = null), showReview = false)
		flush()
	}

	fun organize(shareContext: Boolean) {
		val current = mutable.value
		if (!editable(current) || current.draft.text.isBlank()) return
		autosave?.cancel()
		mutable.value = current.copy(phase = UnloadPhase.Processing, error = null, needsAISettings = false)
		work = viewModelScope.launch {
			if (!persist()) return@launch
			try {
				val review = analyze(current.draft.text, shareContext)
				updateDraft(current.draft.copy(review = review), showReview = true)
				persist()
			} catch (error: CancellationException) {
				throw error
			} catch (error: AIException) {
				showError(error.kind)
			} catch (_: Exception) {
				showError(AIErrorKind.STORAGE)
			}
		}
	}

	fun cancelAnalysis() {
		val current = mutable.value
		if (current.phase != UnloadPhase.Processing) return
		work?.cancel()
		mutable.value = current.copy(phase = phaseFor(current.draft))
	}

	fun updateItem(updated: UnloadItem) = updateReview { review ->
		review.copy(items = review.items.map { if (it.id == updated.id) updated else it })
	}

	fun selectAll(selected: Boolean) = updateReview { review ->
		review.copy(items = review.items.map { it.copy(selected = selected) })
	}

	fun removeItem(id: String) = updateReview { review ->
		review.copy(items = review.items.filterNot { it.id == id })
	}

	fun dismissFirstStep() = updateReview { it.copy(firstStep = null) }

	private fun updateReview(transform: (UnloadReview) -> UnloadReview) {
		val current = mutable.value
		val review = current.draft.review ?: return
		if (!editable(current)) return
		updateDraft(current.draft.copy(review = transform(review)), showReview = true)
	}

	fun save(mode: UnloadSaveMode, includeOriginal: Boolean = false) {
		val current = mutable.value
		if (!editable(current)) return
		val ids = current.draft.review?.items.orEmpty().filter { it.selected }.map { it.id }
		if (mode == UnloadSaveMode.ORIGINAL && current.draft.text.isBlank()) return
		if (mode != UnloadSaveMode.ORIGINAL && ids.isEmpty()) return
		startSave(UnloadBatch(mode, if (mode == UnloadSaveMode.ORIGINAL) emptyList() else ids, includeOriginal))
	}

	fun retrySave() {
		val current = mutable.value
		if (current.busy || current.loading || current.loadFailed || leaving) return
		current.draft.pending?.let(::startSave)
	}

	fun releasePendingSave() {
		val current = mutable.value
		if (!current.busy && current.draft.pending != null) {
			updateDraft(current.draft.copy(pending = null))
			flush()
		}
	}

	private fun startSave(batch: UnloadBatch) {
		autosave?.cancel()
		val source = mutable.value.draft.copy(pending = batch)
		mutable.value = mutable.value.copy(
			draft = source, phase = UnloadPhase.Saving, draftSaved = false,
			error = null, needsAISettings = false, savedCount = 0,
		)
		work = viewModelScope.launch {
			if (!persist()) return@launch
			val successes = mutableSetOf<String>()
			var failure: AIErrorKind? = null
			var failed = false
			suspend fun attempt(write: suspend () -> Unit): Boolean {
				return try {
					write()
					true
				} catch (error: CancellationException) {
					throw error
				} catch (error: AIException) {
					failed = true
					failure = error.kind
					false
				} catch (_: Exception) {
					failed = true
					false
				}
			}

			val items = source.review?.items.orEmpty().filter { it.id in batch.itemIds }
			val count = when (batch.mode) {
				UnloadSaveMode.ORIGINAL -> if (attempt { apply.original(source) }) 1 else 0
				UnloadSaveMode.INDIVIDUAL -> {
					items.forEach { if (attempt { apply.item(source, it) }) successes += it.id }
					successes.size
				}
				UnloadSaveMode.GROUPED -> {
					if (attempt { apply.grouped(source, items, batch.includeOriginal) })
						items.forEach { successes += it.id }
					successes.size
				}
			}
			val remaining = source.review?.copy(items = source.review.items.filterNot { it.id in successes })
			val next = when {
				!failed && (batch.mode == UnloadSaveMode.ORIGINAL || remaining?.items.isNullOrEmpty()) ->
					UnloadDraft()
				else -> source.copy(
					review = remaining,
					pending = batch.takeIf { failed && batch.mode != UnloadSaveMode.INDIVIDUAL },
				)
			}
			persistResult(source, next) {
				mutable.value = mutable.value.copy(
					draft = next, draftSaved = true, savedCount = count, showReview = next.review != null,
					phase = if (failed) UnloadPhase.Error else UnloadPhase.Completed,
					error = if (failed) failure?.message ?: "Quedan elementos sin guardar. Revisa o reintenta." else null,
					needsAISettings = failure?.needsSettings == true,
				)
			}
		}
	}

	private fun updateDraft(draft: UnloadDraft, showReview: Boolean = mutable.value.showReview) {
		mutable.value = mutable.value.copy(
			draft = draft, draftSaved = false, showReview = showReview,
			phase = phaseFor(draft), error = null, needsAISettings = false, savedCount = 0,
		)
		autosave?.cancel()
		autosave = viewModelScope.launch {
			delay(350)
			persist()
		}
	}

	/** Called on app backgrounding, including when a biometric lock hides the screen. */
	fun flush() {
		if (mutable.value.loading || mutable.value.loadFailed || mutable.value.draftSaved) return
		autosave?.cancel()
		viewModelScope.launch { persist() }
	}

	fun leave(onBack: () -> Unit) {
		if (leaving) return
		leaving = true
		autosave?.cancel()
		work?.cancel()
		viewModelScope.launch {
			try {
				work?.join()
				val current = mutable.value
				if (current.busy) mutable.value = current.copy(phase = phaseFor(current.draft))
				if (current.loading || current.loadFailed || persist()) onBack()
			} finally {
				leaving = false
			}
		}
	}

	private suspend fun persist(): Boolean = writes.withLock {
		val snapshot = mutable.value.draft
		try {
			store.save(snapshot)
			if (mutable.value.draft == snapshot) mutable.value = mutable.value.copy(draftSaved = true)
			true
		} catch (error: CancellationException) {
			throw error
		} catch (_: Exception) {
			storageError()
			false
		}
	}

	private suspend fun persistResult(source: UnloadDraft, next: UnloadDraft, onSaved: () -> Unit) {
		withContext(NonCancellable) {
			writes.withLock {
				try {
					store.save(next)
					onSaved()
				} catch (error: CancellationException) {
					throw error
				} catch (_: Exception) {
					mutable.value = mutable.value.copy(draft = source)
					storageError()
				}
			}
		}
	}

	private fun storageError() {
		mutable.value = mutable.value.copy(
			phase = UnloadPhase.Error, draftSaved = false,
			error = "No se pudo guardar el borrador. Tu texto sigue en esta pantalla.",
		)
	}

	private fun showError(kind: AIErrorKind) {
		val phase = when (kind) {
			AIErrorKind.NETWORK -> UnloadPhase.Offline
			AIErrorKind.RATE_LIMIT, AIErrorKind.QUOTA_EXHAUSTED, AIErrorKind.LOCAL_DAY_LIMIT,
			AIErrorKind.LOCAL_MINUTE_LIMIT, AIErrorKind.TOKEN_BUDGET -> UnloadPhase.QuotaExceeded
			else -> UnloadPhase.Error
		}
		mutable.value = mutable.value.copy(
			phase = phase, error = kind.message, needsAISettings = kind.needsSettings,
		)
	}

	private fun editable(current: MindUnloadUiState) =
		!current.loading && !current.loadFailed && !current.busy && current.draft.pending == null && !leaving

	private fun phaseFor(draft: UnloadDraft) = when {
		draft.pending != null -> UnloadPhase.Error
		draft.review != null -> UnloadPhase.Review
		draft.text.isEmpty() -> UnloadPhase.Empty
		else -> UnloadPhase.Draft
	}
}
