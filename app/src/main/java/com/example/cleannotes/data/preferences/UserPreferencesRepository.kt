package com.example.cleannotes.data.preferences

import com.example.cleannotes.model.ThemeMode
import kotlinx.coroutines.flow.Flow

data class UserPreferences(val themeMode: ThemeMode, val biometricLockEnabled: Boolean)

interface UserPreferencesRepository {
	val preferences: Flow<UserPreferences>

	suspend fun setThemeMode(mode: ThemeMode)

	suspend fun setBiometricLockEnabled(enabled: Boolean)
}
