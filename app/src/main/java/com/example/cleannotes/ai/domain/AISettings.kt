package com.example.cleannotes.ai.domain

import kotlinx.coroutines.flow.Flow

/** How AI requests are routed between Clean Mind Web's central backend and direct BYOK Gemini. */
enum class AIRoutingMode(val label: String, val description: String) {
	AUTO(
		"Automático (servidor)",
		"Usa Clean Mind Web al estar vinculado; si no está disponible, usa tu clave local si existe.",
	),
	CENTRAL_ONLY(
		"Solo servidor",
		"Usa únicamente la IA central de Clean Mind Web, sin clave en el teléfono.",
	),
	LOCAL_BYOK(
		"Local (BYOK)",
		"Llama directamente a Gemini desde este teléfono con tu propia clave.",
	),
}

/** Non-secret preferences. Everything that sends personal data is off until the user enables it. */
data class AISettings(
	val enabled: Boolean = false,
	val provider: AIProviderId = AIProviderId.GEMINI,
	/** Blank means the provider default, so a new default applies to users who never chose. */
	val model: String = "",
	val allowNotes: Boolean = false,
	val allowTasks: Boolean = false,
	val saveHistory: Boolean = false,
	val customInstructions: String = "",
	val requestsPerMinute: Int = 8,
	val requestsPerDay: Int = 100,
	val dailyTokenLimit: Int = 100_000,
	val maxOutputTokens: Int = 4096,
	val routingMode: AIRoutingMode = AIRoutingMode.AUTO,
) {
	fun normalized() =
		copy(
			model = model.trim(),
			customInstructions = customInstructions.trim().take(MAX_INSTRUCTIONS),
			requestsPerMinute = requestsPerMinute.coerceIn(REQUESTS_PER_MINUTE),
			requestsPerDay = requestsPerDay.coerceIn(REQUESTS_PER_DAY),
			dailyTokenLimit = dailyTokenLimit.coerceIn(DAILY_TOKENS),
			maxOutputTokens = maxOutputTokens.coerceIn(OUTPUT_TOKENS),
		)

	fun modelFor(provider: AIProvider) = model.ifBlank { provider.defaultModel }

	companion object {
		const val MAX_INSTRUCTIONS = 1_000
		val REQUESTS_PER_MINUTE = 1..30
		val REQUESTS_PER_DAY = 1..1_000
		val DAILY_TOKENS = 1_000..2_000_000
		val OUTPUT_TOKENS = 512..8_192
	}
}

interface AISettingsRepository {
	val settings: Flow<AISettings>

	suspend fun update(transform: (AISettings) -> AISettings)
}

/** Encrypted, device-only storage for secrets and personal AI data. */
interface SecureStore {
	suspend fun read(name: String): String?

	suspend fun write(name: String, value: String)

	suspend fun delete(name: String)
}

fun apiKeyName(provider: AIProviderId) = "ai_api_key_${provider.name.lowercase()}"

/** Keys travel in an HTTP header: printable ASCII only, which also catches pasted line breaks. */
fun isPlausibleApiKey(key: String) = key.length in 16..512 && key.all { it.code in 33..126 }
