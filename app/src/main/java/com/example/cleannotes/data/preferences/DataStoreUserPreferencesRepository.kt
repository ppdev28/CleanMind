package com.example.cleannotes.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.cleannotes.model.BiometricLockDelay
import com.example.cleannotes.model.ThemeMode
import javax.inject.Inject
import kotlinx.coroutines.flow.map

class DataStoreUserPreferencesRepository
@Inject
constructor(private val dataStore: DataStore<Preferences>) : UserPreferencesRepository {
	override val preferences =
		dataStore.data.map { preferences ->
			UserPreferences(
				themeMode = ThemeMode.entries.firstOrNull { it.name == preferences[THEME] }
					?: ThemeMode.SYSTEM,
				biometricLockEnabled = preferences[BIOMETRIC_LOCK_ENABLED] ?: false,
				biometricLockDelay = BiometricLockDelay.entries
					.firstOrNull { it.minutes == preferences[BIOMETRIC_LOCK_DELAY_MINUTES] }
					?: BiometricLockDelay.FIVE_MINUTES,
			)
		}

	override suspend fun setThemeMode(mode: ThemeMode) {
		dataStore.edit { it[THEME] = mode.name }
	}

	override suspend fun setBiometricLockEnabled(enabled: Boolean) {
		dataStore.edit { it[BIOMETRIC_LOCK_ENABLED] = enabled }
	}

	override suspend fun setBiometricLockDelay(delay: BiometricLockDelay) {
		dataStore.edit { it[BIOMETRIC_LOCK_DELAY_MINUTES] = delay.minutes }
	}

	private companion object {
		val THEME = stringPreferencesKey("theme")
		val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
		val BIOMETRIC_LOCK_DELAY_MINUTES = intPreferencesKey("biometric_lock_delay_minutes")
	}
}
