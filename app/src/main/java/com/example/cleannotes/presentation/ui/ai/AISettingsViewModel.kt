package com.example.cleannotes.presentation.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.AIUsageSnapshot
import com.example.cleannotes.ai.services.ConversationService
import com.example.cleannotes.ai.services.UsageService
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** [aboutKey] results stay next to the key buttons; the rest are passing notices. */
data class AIMessageLine(val text: String, val isError: Boolean = false, val aboutKey: Boolean = false)

data class AISettingsUiState(
	val loading: Boolean = true,
	val settings: AISettings = AISettings(),
	val providers: List<AIProviderId> = emptyList(),
	val models: List<AIModelOption> = emptyList(),
	val model: String = "",
	/** Only the last characters of a stored key ever reach the screen. */
	val keyEnding: String? = null,
	val keyInput: String = "",
	val testing: Boolean = false,
	val message: AIMessageLine? = null,
	val usage: AIUsageSnapshot = AIUsageSnapshot(),
	val historyTurns: Int = 0,
) {
	// A key being typed must never reach diagnostics.
	override fun toString() = "AISettingsUiState([REDACTED])"
}

@HiltViewModel
class AISettingsViewModel
@Inject
constructor(
	private val repository: AISettingsRepository,
	private val store: SecureStore,
	private val providers: Set<@JvmSuppressWildcards AIProvider>,
	usageService: UsageService,
	private val conversation: ConversationService,
) : ViewModel() {
	private val _state = MutableStateFlow(AISettingsUiState())
	val state = _state.asStateFlow()

	init {
		viewModelScope.launch {
			guarded {
				repository.settings.collect { settings ->
					val provider = provider(settings.provider)
					val first = _state.value.loading
					_state.update {
						it.copy(
							loading = false,
							settings = settings,
							providers = providers.map { item -> item.id }.sorted(),
							models = provider.models,
							model = settings.modelFor(provider),
						)
					}
					if (first) refresh(settings)
				}
			}
		}
		viewModelScope.launch {
			guarded { usageService.usage.collect { usage -> _state.update { it.copy(usage = usage) } } }
		}
	}

	/** History grows while this screen is in the background, so it is read again on return. */
	fun refreshHistory() {
		viewModelScope.launch {
			guarded {
				val turns = conversation.turns(repository.settings.first()).size
				_state.update { it.copy(historyTurns = turns) }
			}
		}
	}

	private suspend fun refresh(settings: AISettings) {
		val turns = conversation.turns(settings).size
		_state.update { it.copy(historyTurns = turns) }
		val key = store.read(apiKeyName(settings.provider))
		_state.update { it.copy(keyEnding = key?.takeLast(4)) }
	}

	private fun provider(id: AIProviderId) = providers.first { it.id == id }

	fun setEnabled(value: Boolean) = change { it.copy(enabled = value) }

	fun setModel(model: String) {
		val clean = model.trim()
		val provider = provider(state.value.settings.provider)
		if (!provider.isSupportedModel(clean)) {
			show("Escribe el identificador de un modelo Flash de texto de Gemini.", true)
			return
		}
		change("Modelo seleccionado: $clean") { it.copy(model = clean) }
	}

	/** Withdrawing access also forgets the conversation, which may quote that data. */
	fun setAllowNotes(value: Boolean) = change(forget = !value) { it.copy(allowNotes = value) }

	fun setAllowTasks(value: Boolean) = change(forget = !value) { it.copy(allowTasks = value) }

	fun setSaveHistory(value: Boolean) {
		action {
			repository.update { it.copy(saveHistory = value) }
			conversation.applySaving(repository.settings.first())
		}
	}

	fun clearHistory() = action {
		conversation.clear()
		_state.update { it.copy(historyTurns = 0) }
		show("Historial borrado.")
	}

	fun saveInstructions(value: String) =
		change("Instrucciones guardadas.") { it.copy(customInstructions = value) }

	fun saveLimits(perMinute: String, perDay: String, tokens: String, output: String) {
		val values = listOf(perMinute, perDay, tokens, output).map { it.trim().toIntOrNull() }
		if (values.any { it == null }) {
			show("Los límites deben ser números enteros.", true)
			return
		}
		change("Límites guardados. Los valores fuera de rango se ajustan.") {
			it.copy(
				requestsPerMinute = values[0]!!,
				requestsPerDay = values[1]!!,
				dailyTokenLimit = values[2]!!,
				maxOutputTokens = values[3]!!,
			)
		}
	}

	fun onKeyInput(value: String) {
		_state.update { it.copy(keyInput = value.take(600), message = null) }
	}

	fun saveKey() {
		val key = state.value.keyInput.trim()
		if (!isPlausibleApiKey(key)) {
			show("La clave no parece válida. Pégala completa, sin espacios.", true, true)
			return
		}
		action(aboutKey = true) {
			store.write(apiKeyName(state.value.settings.provider), key)
			_state.update { it.copy(keyInput = "", keyEnding = key.takeLast(4)) }
			show("Clave guardada cifrada en este dispositivo.", aboutKey = true)
		}
	}

	fun deleteKey() = action(aboutKey = true) {
		store.delete(apiKeyName(state.value.settings.provider))
		_state.update { it.copy(keyInput = "", keyEnding = null) }
		show("Clave eliminada de este dispositivo.", aboutKey = true)
	}

	/** Tests the typed key, or the stored one, without generating content. */
	fun testConnection() {
		if (state.value.testing) return
		_state.update { it.copy(testing = true, message = null) }
		viewModelScope.launch {
			try {
				guarded(aboutKey = true) {
					val settings = repository.settings.first()
					val provider = provider(settings.provider)
					val key =
						state.value.keyInput.trim().ifEmpty {
							store.read(apiKeyName(provider.id))
								?: throw AIException(AIErrorKind.NOT_CONFIGURED)
						}
					provider.testConnection(settings.modelFor(provider), key)
					show(
						"Conexión correcta: la clave y el modelo responden. No se han usado tokens.",
						aboutKey = true,
					)
				}
			} finally {
				_state.update { it.copy(testing = false) }
			}
		}
	}

	private fun change(
		message: String? = null,
		forget: Boolean = false,
		transform: (AISettings) -> AISettings,
	) = action {
		repository.update(transform)
		if (forget) {
			conversation.clear()
			_state.update { it.copy(historyTurns = 0) }
		}
		message?.let { show(it) }
	}

	private fun action(aboutKey: Boolean = false, block: suspend () -> Unit) {
		_state.update { it.copy(message = null) }
		viewModelScope.launch { guarded(aboutKey, block) }
	}

	private suspend fun guarded(aboutKey: Boolean = false, block: suspend () -> Unit) {
		try {
			block()
		} catch (error: CancellationException) {
			throw error
		} catch (error: AIException) {
			show(error.kind.message, true, aboutKey)
			_state.update { it.copy(loading = false) }
		} catch (_: Exception) {
			show(AIErrorKind.STORAGE.message, true, aboutKey)
			_state.update { it.copy(loading = false) }
		}
	}

	private fun show(text: String, isError: Boolean = false, aboutKey: Boolean = false) {
		_state.update { it.copy(message = AIMessageLine(text, isError, aboutKey)) }
	}
}
