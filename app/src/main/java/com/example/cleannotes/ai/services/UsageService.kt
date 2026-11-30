package com.example.cleannotes.ai.services

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.cleannotes.ai.domain.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

fun interface AIClock {
	fun now(): Long
}

/** Token counts are the ones Gemini reports. An aborted request may report none. */
data class AIUsageSnapshot(
	val requestsToday: Int = 0,
	val tokensToday: Long = 0,
	val totalRequests: Long = 0,
	val totalInputTokens: Long = 0,
	val totalOutputTokens: Long = 0,
)

/**
 * Limits chosen by the user, enforced before any network traffic and persisted so restarting the app
 * does not reset them. They are separate from Google's own quotas.
 */
@Singleton
class UsageService
@Inject
constructor(private val dataStore: DataStore<Preferences>, private val clock: AIClock) {
	val usage =
		dataStore.data
			.map { preferences ->
				val today = preferences[DAY] == AIDates.day(clock.now())
				AIUsageSnapshot(
					requestsToday = if (today) preferences[REQUESTS] ?: 0 else 0,
					tokensToday = if (today) preferences[TOKENS] ?: 0 else 0,
					totalRequests = preferences[TOTAL_REQUESTS] ?: 0,
					totalInputTokens = preferences[TOTAL_INPUT] ?: 0,
					totalOutputTokens = preferences[TOTAL_OUTPUT] ?: 0,
				)
			}
			.distinctUntilChanged()

	/** Atomically checks every limit and counts the request that is about to be sent. */
	suspend fun reserveRequest(settings: AISettings) {
		var refused: AIErrorKind? = null
		dataStore.edit { preferences ->
			val now = clock.now()
			startDay(preferences, now)
			val recent =
				preferences[RECENT]
					.orEmpty()
					.split(',')
					.mapNotNull { it.toLongOrNull() }
					.filter { now - it in 0 until MINUTE }
			refused =
				when {
					(preferences[REQUESTS] ?: 0) >= settings.requestsPerDay ->
						AIErrorKind.LOCAL_DAY_LIMIT
					(preferences[TOKENS] ?: 0) >= settings.dailyTokenLimit ->
						AIErrorKind.TOKEN_BUDGET
					recent.size >= settings.requestsPerMinute -> AIErrorKind.LOCAL_MINUTE_LIMIT
					else -> null
				}
			if (refused == null) {
				preferences[REQUESTS] = (preferences[REQUESTS] ?: 0) + 1
				preferences[TOTAL_REQUESTS] = (preferences[TOTAL_REQUESTS] ?: 0) + 1
				preferences[RECENT] = (recent + now).joinToString(",")
			}
		}
		refused?.let { throw AIException(it) }
	}

	suspend fun record(usage: AIUsage) {
		dataStore.edit { preferences ->
			startDay(preferences, clock.now())
			val total = maxOf(usage.totalTokens, usage.inputTokens + usage.outputTokens)
			preferences[TOKENS] = (preferences[TOKENS] ?: 0) + total
			preferences[TOTAL_INPUT] = (preferences[TOTAL_INPUT] ?: 0) + usage.inputTokens
			preferences[TOTAL_OUTPUT] = (preferences[TOTAL_OUTPUT] ?: 0) + usage.outputTokens
		}
	}

	private fun startDay(preferences: MutablePreferences, now: Long) {
		val today = AIDates.day(now)
		if (preferences[DAY] != today) {
			preferences[DAY] = today
			preferences[REQUESTS] = 0
			preferences[TOKENS] = 0
		}
	}

	private companion object {
		const val MINUTE = 60_000L
		val DAY = stringPreferencesKey("ai_usage_day")
		val REQUESTS = intPreferencesKey("ai_usage_requests")
		val TOKENS = longPreferencesKey("ai_usage_tokens")
		val RECENT = stringPreferencesKey("ai_usage_recent")
		val TOTAL_REQUESTS = longPreferencesKey("ai_usage_total_requests")
		val TOTAL_INPUT = longPreferencesKey("ai_usage_total_input")
		val TOTAL_OUTPUT = longPreferencesKey("ai_usage_total_output")
	}
}
