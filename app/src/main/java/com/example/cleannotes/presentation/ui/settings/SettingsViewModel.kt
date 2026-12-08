package com.example.cleannotes.presentation.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.data.preferences.UserPreferencesRepository
import com.example.cleannotes.model.BiometricLockDelay
import com.example.cleannotes.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SettingsUiState(
	val themeMode: ThemeMode = ThemeMode.SYSTEM,
	val isLoading: Boolean = true,
	val hasError: Boolean = false,
	val biometricLockEnabled: Boolean? = null,
	val biometricLockDelay: BiometricLockDelay = BiometricLockDelay.FIVE_MINUTES,
	val isAuthenticated: Boolean = false,
	val isAuthenticating: Boolean = false,
	val authenticationError: String? = null,
) {
	val isLocked: Boolean get() = biometricLockEnabled == true && !isAuthenticated
}

enum class BiometricAction { UNLOCK, ENABLE, DISABLE }

@HiltViewModel
class SettingsViewModel @Inject constructor(
	private val repository: UserPreferencesRepository,
	private val session: BiometricSession,
) : ViewModel() {
	private val reload = MutableStateFlow(0)
	private val state = MutableStateFlow(SettingsUiState(isAuthenticated = session.isAuthenticated))
	private var pendingAuthentication: BiometricAction? = null
	val uiState = state.asStateFlow()

	init {
		viewModelScope.launch {
			reload.collectLatest {
				repository.preferences
					.catch { error ->
						if (error !is IOException) throw error
						session.clear()
						state.update {
							it.copy(
								biometricLockEnabled = null,
								isLoading = false,
								isAuthenticated = false,
								hasError = true,
							)
						}
					}
					.collect { preferences ->
						session.lockDelay = preferences.biometricLockDelay
						if (state.value.biometricLockEnabled == true && !preferences.biometricLockEnabled) {
							session.clear()
						}
						state.update {
							it.copy(
								themeMode = preferences.themeMode,
								biometricLockEnabled = preferences.biometricLockEnabled,
								biometricLockDelay = preferences.biometricLockDelay,
								isAuthenticated = session.isAuthenticated,
								isLoading = false,
								hasError = false,
							)
						}
					}
			}
		}
	}

	fun setThemeMode(mode: ThemeMode) {
		writePreference { repository.setThemeMode(mode) }
	}

	fun setBiometricLockDelay(delay: BiometricLockDelay) {
		writePreference { repository.setBiometricLockDelay(delay) }
	}

	private fun writePreference(write: suspend () -> Unit) {
		viewModelScope.launch {
			try {
				write()
				state.update { it.copy(hasError = it.biometricLockEnabled == null) }
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				state.update { it.copy(hasError = true) }
			}
		}
	}

	fun beginAuthentication(action: BiometricAction): Boolean {
		val current = state.value
		if (current.isAuthenticating) return false
		val allowed = when (action) {
			BiometricAction.UNLOCK -> current.isLocked
			BiometricAction.ENABLE -> current.biometricLockEnabled == false
			BiometricAction.DISABLE -> current.biometricLockEnabled == true && !current.isLocked
		}
		if (!allowed) return false
		pendingAuthentication = action
		state.update { it.copy(isAuthenticating = true, authenticationError = null) }
		return true
	}

	fun authenticationFailed(message: String?) {
		if (pendingAuthentication == null) return
		pendingAuthentication = null
		state.update { it.copy(isAuthenticating = false, authenticationError = message) }
	}

	fun authenticationSucceeded() {
		val action = pendingAuthentication ?: return
		pendingAuthentication = null
		session.authenticate()
		state.update { it.copy(isAuthenticated = true, isAuthenticating = action != BiometricAction.UNLOCK) }
		if (action == BiometricAction.UNLOCK) return

		viewModelScope.launch {
			val enabled = action == BiometricAction.ENABLE
			try {
				repository.setBiometricLockEnabled(enabled)
				state.first { it.biometricLockEnabled == enabled || it.biometricLockEnabled == null }
				state.update { it.copy(isAuthenticating = false) }
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				state.update { it.copy(hasError = true, isAuthenticating = false) }
			}
		}
	}

	fun onBackground(elapsedMillis: Long) {
		session.onBackground(elapsedMillis)
	}

	fun onForeground(elapsedMillis: Long) {
		session.onForeground(elapsedMillis)
		state.update {
			if (it.isAuthenticated != session.isAuthenticated) {
				it.copy(isAuthenticated = session.isAuthenticated, authenticationError = null)
			} else {
				it
			}
		}
	}

	fun retry() {
		state.update { it.copy(hasError = false) }
		reload.update { it + 1 }
	}
}
