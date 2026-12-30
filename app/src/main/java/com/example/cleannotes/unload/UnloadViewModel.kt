package com.example.cleannotes.unload

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.sync.SyncEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UnloadUiState(
	val snapshot: UnloadSnapshot = UnloadSnapshot(),
	val draftText: String = "",
	val isSyncing: Boolean = false,
	val isOrganizing: Boolean = false,
	val applyingProposalId: String? = null,
	val duplicateWarning: String? = null,
	val statusMessage: String? = null,
	val errorMessage: String? = null,
	val aiUnavailable: Boolean = false,
	val localFallbackHint: String? = null,
	val isLinked: Boolean = false,
) {
	val activeSession: UnloadSession?
		get() = snapshot.activeSessionId?.let { id ->
			snapshot.sessions.firstOrNull { it.id == id && !it.deleted }
		} ?: snapshot.sessions.firstOrNull { !it.deleted }

	val thoughts: List<UnloadThought>
		get() {
			val sessionId = activeSession?.id ?: return emptyList()
			return snapshot.thoughts
				.filter { !it.deleted && it.sessionId == sessionId }
				.sortedByDescending { it.createdAt }
		}

	val latestAnalysis: UnloadAnalysis?
		get() {
			val sessionId = activeSession?.id ?: return null
			return snapshot.analyses
				.filter { it.sessionId == sessionId }
				.maxByOrNull { it.createdAt }
		}

	val pendingCount: Int
		get() = snapshot.pendingCount

	val sessionDuplicates: List<UnloadDuplicate>
		get() {
			val ids = thoughts.map { it.id }.toSet()
			return snapshot.duplicates.filter { d -> d.thoughtIds.any { it in ids } }
		}
}

@HiltViewModel
class UnloadViewModel @Inject constructor(
	@param:ApplicationContext private val context: Context,
	val store: UnloadStore,
) : ViewModel() {

	private val _uiState = MutableStateFlow(
		UnloadUiState(isLinked = SyncEngine.configured(context))
	)
	val uiState: StateFlow<UnloadUiState> = _uiState.asStateFlow()

	init {
		viewModelScope.launch {
			store.state.collect { snapshot ->
				_uiState.update {
					it.copy(
						snapshot = snapshot,
						isLinked = SyncEngine.configured(context),
					)
				}
			}
		}
	}

	fun updateDraft(value: String) {
		_uiState.update { it.copy(draftText = value) }
	}

	fun dismissMessages() {
		_uiState.update {
			it.copy(
				duplicateWarning = null,
				statusMessage = null,
				errorMessage = null,
			)
		}
	}

	fun captureThought(
		text: String = _uiState.value.draftText,
		inputMode: String = "text",
		clearDraft: Boolean = true,
	) {
		val trimmed = text.trim()
		if (trimmed.isEmpty()) return
		val operationId = UUID.randomUUID().toString()
		val deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "android"
		viewModelScope.launch {
			val added = runCatching {
				store.addThought(
					text = trimmed,
					inputMode = inputMode,
					sourceDevice = deviceName,
					operationId = operationId,
				)
			}.getOrNull() ?: return@launch

			_uiState.update { state ->
				state.copy(
					draftText = if (clearDraft) "" else state.draftText,
					duplicateWarning = if (added.duplicate) {
						"Este pensamiento parece duplicado de otro en esta sesión."
					} else null,
					statusMessage = if (added.replayed) null else "Guardado en tu bandeja.",
					errorMessage = null,
				)
			}

			// Best-effort quick capture push when linked.
			val config = SyncEngine.linkedConfig(context)
			if (config != null) {
				val res = UnloadSync.captureQuick(
					urls = config.first,
					token = config.second,
					request = UnloadCaptureRequest(
						operationId = added.thought.operationId,
						text = added.thought.text,
						inputMode = added.thought.inputMode,
						sourceDevice = added.thought.sourceDevice,
						sessionId = null,
						createdAt = added.thought.createdAt.takeIf { it.isNotBlank() },
					),
					store = store,
					context = context,
				)
				if (res is UnloadSyncResult.Success) {
					store.applyRemoteCapture(res.value)
				}
			}
		}
	}

	fun editThought(id: String, newText: String) {
		viewModelScope.launch {
			if (store.editThought(id, newText)) {
				_uiState.update {
					it.copy(statusMessage = "Pensamiento actualizado (texto original conservado).", errorMessage = null)
				}
				SyncEngine.request(context)
			}
		}
	}

	fun archiveThought(id: String) {
		viewModelScope.launch {
			if (store.archiveThought(id)) {
				_uiState.update { it.copy(statusMessage = "Pensamiento archivado.", errorMessage = null) }
				SyncEngine.request(context)
			}
		}
	}

	fun deleteThought(id: String) {
		viewModelScope.launch {
			if (store.deleteThought(id)) {
				_uiState.update { it.copy(statusMessage = "Pensamiento eliminado.", errorMessage = null) }
				SyncEngine.request(context)
			}
		}
	}

	fun createSession(title: String = "") {
		viewModelScope.launch {
			store.createSession(title = title, source = "android")
			_uiState.update { it.copy(statusMessage = "Nueva sesión iniciada.", errorMessage = null) }
		}
	}

	fun selectSession(id: String) {
		viewModelScope.launch {
			store.selectSession(id)
		}
	}

	fun syncNow() {
		if (_uiState.value.isSyncing) return
		val config = SyncEngine.linkedConfig(context)
		if (config == null) {
			_uiState.update {
				it.copy(
					isLinked = false,
					errorMessage = "Vincula este teléfono con Clean Mind Web en Ajustes para sincronizar.",
				)
			}
			return
		}
		viewModelScope.launch {
			_uiState.update { it.copy(isSyncing = true, errorMessage = null) }
			when (val result = UnloadSync.sync(config.first, config.second, store, context)) {
				is UnloadSyncResult.Success -> _uiState.update {
					it.copy(
						isSyncing = false,
						isLinked = true,
						aiUnavailable = !(result.value.ai.configured && result.value.ai.enabled),
						statusMessage = "Mind Unload sincronizado.",
					)
				}
				is UnloadSyncResult.NotLinked -> _uiState.update {
					it.copy(isSyncing = false, isLinked = false, errorMessage = result.message)
				}
				is UnloadSyncResult.AiUnavailable -> _uiState.update {
					it.copy(isSyncing = false, aiUnavailable = true, errorMessage = result.message)
				}
				is UnloadSyncResult.Error -> _uiState.update {
					it.copy(isSyncing = false, errorMessage = result.message)
				}
			}
		}
	}

	fun organizeWithAI(prompt: String? = null) {
		if (_uiState.value.isOrganizing) return
		val session = _uiState.value.activeSession
		if (session == null || _uiState.value.thoughts.none { it.status != "archived" && it.status != "dismissed" }) {
			_uiState.update {
				it.copy(errorMessage = "Añade al menos un pensamiento antes de organizar con IA.")
			}
			return
		}
		val config = SyncEngine.linkedConfig(context)
		if (config == null) {
			_uiState.update {
				it.copy(
					isLinked = false,
					aiUnavailable = true,
					errorMessage = "Conecta con Clean Mind Web para organizar tus pensamientos con la IA del servidor.",
					localFallbackHint = "La IA local no usa claves incrustadas. Puedes seguir capturando y sincronizar cuando tengas conexión.",
				)
			}
			return
		}
		viewModelScope.launch {
			_uiState.update {
				it.copy(
					isOrganizing = true,
					errorMessage = null,
					statusMessage = null,
					localFallbackHint = null,
				)
			}
			// Sync dirty local thoughts first so backend organizes the latest session contents.
			when (val syncResult = UnloadSync.sync(config.first, config.second, store, context)) {
				is UnloadSyncResult.Error -> {
					_uiState.update {
						it.copy(
							isOrganizing = false,
							errorMessage = syncResult.message,
							localFallbackHint = "Tus pensamientos siguen guardados en local. Inténtalo de nuevo al recuperar conexión.",
						)
					}
					return@launch
				}
				is UnloadSyncResult.NotLinked -> {
					_uiState.update {
						it.copy(isOrganizing = false, isLinked = false, errorMessage = syncResult.message)
					}
					return@launch
				}
				else -> Unit
			}

			val targetSessionId = store.state.value.activeSessionId ?: session.id
			when (val result = UnloadSync.organize(config.first, config.second, targetSessionId, prompt)) {
				is UnloadSyncResult.Success -> {
					store.applyRemoteAnalysis(result.value.analysis, result.value.session)
					_uiState.update {
						it.copy(
							isOrganizing = false,
							aiUnavailable = false,
							localFallbackHint = null,
							statusMessage = "Sesión organizada con IA.",
						)
					}
				}
				is UnloadSyncResult.AiUnavailable -> _uiState.update {
					it.copy(
						isOrganizing = false,
						aiUnavailable = true,
						errorMessage = result.message,
						localFallbackHint = "Configura la IA en Clean Mind Web o utiliza el asistente local desde Ajustes → IA si ya tienes tu propia clave.",
					)
				}
				is UnloadSyncResult.NotLinked -> _uiState.update {
					it.copy(isOrganizing = false, isLinked = false, errorMessage = result.message)
				}
				is UnloadSyncResult.Error -> _uiState.update {
					it.copy(
						isOrganizing = false,
						errorMessage = result.message,
						localFallbackHint = "Tus pensamientos siguen intactos en local.",
					)
				}
			}
		}
	}

	fun applyProposal(proposal: UnloadProposal, action: String) =
		applyProposal(proposal, UnloadApplyProposalRequest(action = action))

	fun applyProposal(proposal: UnloadProposal, request: UnloadApplyProposalRequest) {
		if (_uiState.value.applyingProposalId != null) return
		val config = SyncEngine.linkedConfig(context)
		if (config == null) {
			_uiState.update {
				it.copy(errorMessage = "Vincula este teléfono con Clean Mind Web para aplicar propuestas.")
			}
			return
		}
		viewModelScope.launch {
			_uiState.update { it.copy(applyingProposalId = proposal.id, errorMessage = null) }
			when (val result = UnloadSync.applyProposal(config.first, config.second, proposal.id, request)) {
				is UnloadSyncResult.Success -> {
					store.applyRemoteProposal(result.value.proposal)
					_uiState.update {
						it.copy(
							applyingProposalId = null,
							statusMessage = when (request.action) {
								"reject" -> "Propuesta descartada."
								"modify" -> "Propuesta modificada y aplicada."
								else -> "Propuesta aplicada."
							},
						)
					}
					SyncEngine.request(context)
				}
				is UnloadSyncResult.NotLinked -> _uiState.update {
					it.copy(applyingProposalId = null, errorMessage = result.message)
				}
				is UnloadSyncResult.AiUnavailable -> _uiState.update {
					it.copy(applyingProposalId = null, errorMessage = result.message)
				}
				is UnloadSyncResult.Error -> _uiState.update {
					it.copy(applyingProposalId = null, errorMessage = result.message)
				}
			}
		}
	}
}
