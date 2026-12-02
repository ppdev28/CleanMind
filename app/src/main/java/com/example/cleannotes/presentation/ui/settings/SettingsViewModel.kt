package com.example.cleannotes.presentation.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.data.preferences.UserPreferencesRepository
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
	val isAuthenticated: Boolean = false,
	val isAuthenticating: Boolean = false,
	val authenticationError: String? = null,
) {
	val isLocked: Boolean get() = biometricLockEnabled == true && !isAuthenticated
}

enum class BiometricAction { UNLOCK, ENABLE, DISABLE }

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repository: UserPreferencesRepository) :
	ViewModel() {
	private val reload = MutableStateFlow(0)
	private val state = MutableStateFlow(SettingsUiState())
	private var pendingAuthentication: BiometricAction? = null
	val uiState = state.asStateFlow()

	init {
		viewModelScope.launch {
			reload.collectLatest {
				repository.preferences
					.catch { error ->
						if (error !is IOException) throw error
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
						state.update {
							it.copy(
								themeMode = preferences.themeMode,
								biometricLockEnabled = preferences.biometricLockEnabled,
								isLoading = false,
								hasError = false,
							)
						}
					}
			}
		}
	}

	fun setThemeMode(mode: ThemeMode) {
		viewModelScope.launch {
			try {
				repository.setThemeMode(mode)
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

	fun lock() {
		state.update { it.copy(isAuthenticated = false, authenticationError = null) }
	}

	fun retry() {
		state.update { it.copy(hasError = false) }
		reload.update { it + 1 }
	}
}
