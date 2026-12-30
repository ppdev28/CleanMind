package com.example.cleannotes.ai.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.cleannotes.ai.domain.AIProviderId
import com.example.cleannotes.ai.domain.AIRoutingMode
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.domain.AISettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class DataStoreAISettingsRepository
@Inject
constructor(private val dataStore: DataStore<Preferences>) : AISettingsRepository {
	override val settings = dataStore.data.map(::read).distinctUntilChanged()

	override suspend fun update(transform: (AISettings) -> AISettings) {
		dataStore.edit { preferences ->
			val next = transform(read(preferences)).normalized()
			preferences[ENABLED] = next.enabled
			preferences[PROVIDER] = next.provider.name
			preferences[MODEL] = next.model
			preferences[NOTES] = next.allowNotes
			preferences[TASKS] = next.allowTasks
			preferences[HISTORY] = next.saveHistory
			preferences[INSTRUCTIONS] = next.customInstructions
			preferences[PER_MINUTE] = next.requestsPerMinute
			preferences[PER_DAY] = next.requestsPerDay
			preferences[TOKENS] = next.dailyTokenLimit
			preferences[OUTPUT] = next.maxOutputTokens
			preferences[ROUTING_MODE] = next.routingMode.name
		}
	}

	private fun read(preferences: Preferences): AISettings {
		val defaults = AISettings()
		return AISettings(
				enabled = preferences[ENABLED] ?: defaults.enabled,
				provider =
					AIProviderId.entries.firstOrNull { it.name == preferences[PROVIDER] }
						?: defaults.provider,
				model = preferences[MODEL] ?: defaults.model,
				allowNotes = preferences[NOTES] ?: defaults.allowNotes,
				allowTasks = preferences[TASKS] ?: defaults.allowTasks,
				saveHistory = preferences[HISTORY] ?: defaults.saveHistory,
				customInstructions = preferences[INSTRUCTIONS] ?: defaults.customInstructions,
				requestsPerMinute = preferences[PER_MINUTE] ?: defaults.requestsPerMinute,
				requestsPerDay = preferences[PER_DAY] ?: defaults.requestsPerDay,
				dailyTokenLimit = preferences[TOKENS] ?: defaults.dailyTokenLimit,
				maxOutputTokens = preferences[OUTPUT] ?: defaults.maxOutputTokens,
				routingMode =
					AIRoutingMode.entries.firstOrNull { it.name == preferences[ROUTING_MODE] }
						?: defaults.routingMode,
			)
			.normalized()
	}

	private companion object {
		val ENABLED = booleanPreferencesKey("ai_enabled")
		val PROVIDER = stringPreferencesKey("ai_provider")
		val MODEL = stringPreferencesKey("ai_model")
		val NOTES = booleanPreferencesKey("ai_allow_notes")
		val TASKS = booleanPreferencesKey("ai_allow_tasks")
		val HISTORY = booleanPreferencesKey("ai_save_history")
		val INSTRUCTIONS = stringPreferencesKey("ai_instructions")
		val PER_MINUTE = intPreferencesKey("ai_requests_per_minute")
		val PER_DAY = intPreferencesKey("ai_requests_per_day")
		val TOKENS = intPreferencesKey("ai_daily_tokens")
		val OUTPUT = intPreferencesKey("ai_output_tokens")
		val ROUTING_MODE = stringPreferencesKey("ai_routing_mode")
	}
}
