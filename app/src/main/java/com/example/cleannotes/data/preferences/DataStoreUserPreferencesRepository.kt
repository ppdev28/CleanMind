package com.example.cleannotes.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
			)
		}

	override suspend fun setThemeMode(mode: ThemeMode) {
		dataStore.edit { it[THEME] = mode.name }
	}

	override suspend fun setBiometricLockEnabled(enabled: Boolean) {
		dataStore.edit { it[BIOMETRIC_LOCK_ENABLED] = enabled }
	}

	private companion object {
		val THEME = stringPreferencesKey("theme")
		val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
	}
}
