package com.example.cleannotes.presentation

import com.example.cleannotes.data.preferences.UserPreferences
import com.example.cleannotes.data.preferences.UserPreferencesRepository
import com.example.cleannotes.model.ThemeMode
import com.example.cleannotes.presentation.ui.settings.BiometricAction
import com.example.cleannotes.presentation.ui.settings.SettingsViewModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
	private val dispatcher = StandardTestDispatcher()

	@Before
	fun setUp() {
		Dispatchers.setMain(dispatcher)
	}

	@After
	fun tearDown() {
		Dispatchers.resetMain()
	}

	@Test
	fun failedWritePreservesTheStoredThemeAndAllowsRetry() =
		runTest(dispatcher) {
			val repository = PreferencesFixture().apply { failWrites = true }
			val viewModel = SettingsViewModel(repository)
			runCurrent()
			viewModel.setThemeMode(ThemeMode.LIGHT)
			runCurrent()
			assertEquals(ThemeMode.DARK, viewModel.uiState.value.themeMode)
			assertTrue(viewModel.uiState.value.hasError)
			repository.failWrites = false
			viewModel.setThemeMode(ThemeMode.LIGHT)
			runCurrent()
			assertEquals(ThemeMode.LIGHT, viewModel.uiState.value.themeMode)
			assertFalse(viewModel.uiState.value.hasError)
		}

	@Test
	fun lockChangesRequireSuccessfulAuthenticationAndTheSessionRelocks() = runTest(dispatcher) {
		val repository = PreferencesFixture()
		val viewModel = SettingsViewModel(repository)
		runCurrent()

		assertTrue(viewModel.beginAuthentication(BiometricAction.ENABLE))
		viewModel.authenticationFailed(null)
		viewModel.authenticationSucceeded()
		assertFalse(repository.stored.value.biometricLockEnabled)

		assertTrue(viewModel.beginAuthentication(BiometricAction.ENABLE))
		viewModel.authenticationSucceeded()
		runCurrent()
		assertTrue(repository.stored.value.biometricLockEnabled)
		assertFalse(viewModel.uiState.value.isLocked)

		val restarted = SettingsViewModel(repository)
		runCurrent()
		assertTrue(restarted.uiState.value.isLocked)

		viewModel.lock()
		assertTrue(viewModel.uiState.value.isLocked)
		assertFalse(viewModel.beginAuthentication(BiometricAction.DISABLE))
		assertTrue(viewModel.beginAuthentication(BiometricAction.UNLOCK))
		assertFalse(viewModel.beginAuthentication(BiometricAction.UNLOCK))
		viewModel.authenticationFailed("Authentication failed")
		assertTrue(viewModel.uiState.value.isLocked)

		assertTrue(viewModel.beginAuthentication(BiometricAction.UNLOCK))
		viewModel.authenticationSucceeded()
		assertTrue(viewModel.beginAuthentication(BiometricAction.DISABLE))
		viewModel.authenticationSucceeded()
		runCurrent()
		viewModel.lock()
		assertFalse(repository.stored.value.biometricLockEnabled)
		assertFalse(viewModel.uiState.value.isLocked)
	}

	private class PreferencesFixture : UserPreferencesRepository {
		val stored = MutableStateFlow(UserPreferences(ThemeMode.DARK, false))
		var failWrites = false
		override val preferences = stored.asStateFlow()

		override suspend fun setThemeMode(mode: ThemeMode) {
			if (failWrites) throw IOException("Write failed")
			stored.update { it.copy(themeMode = mode) }
		}

		override suspend fun setBiometricLockEnabled(enabled: Boolean) {
			stored.update { it.copy(biometricLockEnabled = enabled) }
		}
	}
}
