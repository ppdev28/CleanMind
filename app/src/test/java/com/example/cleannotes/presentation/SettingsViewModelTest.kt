package com.example.cleannotes.presentation

import com.example.cleannotes.data.preferences.UserPreferences
import com.example.cleannotes.data.preferences.UserPreferencesRepository
import com.example.cleannotes.model.BiometricLockDelay
import com.example.cleannotes.model.ThemeMode
import com.example.cleannotes.presentation.ui.settings.BiometricAction
import com.example.cleannotes.presentation.ui.settings.BiometricSession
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
			val viewModel = SettingsViewModel(repository, BiometricSession())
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
		val viewModel = SettingsViewModel(repository, BiometricSession())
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

		val restarted = SettingsViewModel(repository, BiometricSession())
		runCurrent()
		assertTrue(restarted.uiState.value.isLocked)

		viewModel.onBackground(0)
		viewModel.onForeground(300_000)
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
		viewModel.onBackground(400_000)
		viewModel.onForeground(1_000_000)
		assertFalse(repository.stored.value.biometricLockEnabled)
		assertFalse(viewModel.uiState.value.isLocked)
	}

	@Test
	fun quickReturnsKeepTheSessionAndStartAFreshWindowOnTheNextExit() = runTest(dispatcher) {
		val viewModel = SettingsViewModel(PreferencesFixture(lockEnabled = true), BiometricSession())
		runCurrent()
		assertTrue(viewModel.beginAuthentication(BiometricAction.UNLOCK))
		viewModel.authenticationSucceeded()

		viewModel.onBackground(1_000)
		viewModel.onForeground(300_999)
		assertFalse(viewModel.uiState.value.isLocked)
		viewModel.onForeground(1_000_000)
		assertFalse(viewModel.uiState.value.isLocked)

		viewModel.onBackground(1_001_000)
		viewModel.onBackground(1_002_000)
		viewModel.onForeground(1_301_000)
		assertTrue(viewModel.uiState.value.isLocked)
	}

	@Test
	fun tenMinutePreferenceControlsTheNextReturn() = runTest(dispatcher) {
		val viewModel = SettingsViewModel(PreferencesFixture(lockEnabled = true), BiometricSession())
		runCurrent()
		assertTrue(viewModel.beginAuthentication(BiometricAction.UNLOCK))
		viewModel.authenticationSucceeded()
		viewModel.setBiometricLockDelay(BiometricLockDelay.TEN_MINUTES)
		runCurrent()

		viewModel.onBackground(0)
		viewModel.onForeground(599_999)
		assertFalse(viewModel.uiState.value.isLocked)
		viewModel.onBackground(600_000)
		viewModel.onForeground(1_200_000)
		assertTrue(viewModel.uiState.value.isLocked)
	}

	@Test
	fun activityRecreationKeepsAuthenticationOnlyWithinTheCurrentProcessWindow() = runTest(dispatcher) {
		val repository = PreferencesFixture(lockEnabled = true)
		val session = BiometricSession()
		val first = SettingsViewModel(repository, session)
		runCurrent()
		assertTrue(first.beginAuthentication(BiometricAction.UNLOCK))
		first.authenticationSucceeded()
		first.setBiometricLockDelay(BiometricLockDelay.TEN_MINUTES)
		runCurrent()

		first.onBackground(0)
		val second = SettingsViewModel(repository, session)
		second.onForeground(500_000)
		runCurrent()
		assertFalse(second.uiState.value.isLocked)

		second.onBackground(600_000)
		val third = SettingsViewModel(repository, session)
		third.onForeground(1_200_000)
		runCurrent()
		assertTrue(third.uiState.value.isLocked)
	}

	private class PreferencesFixture(lockEnabled: Boolean = false) : UserPreferencesRepository {
		val stored = MutableStateFlow(UserPreferences(ThemeMode.DARK, lockEnabled))
		var failWrites = false
		override val preferences = stored.asStateFlow()

		override suspend fun setThemeMode(mode: ThemeMode) {
			if (failWrites) throw IOException("Write failed")
			stored.update { it.copy(themeMode = mode) }
		}

		override suspend fun setBiometricLockEnabled(enabled: Boolean) {
			stored.update { it.copy(biometricLockEnabled = enabled) }
		}

		override suspend fun setBiometricLockDelay(delay: BiometricLockDelay) {
			stored.update { it.copy(biometricLockDelay = delay) }
		}
	}
}
