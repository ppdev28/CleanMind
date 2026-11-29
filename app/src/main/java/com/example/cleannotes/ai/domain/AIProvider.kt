package com.example.cleannotes.ai.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/** Providers are added here and bound into the Hilt set; services and UI only see [AIProvider]. */
enum class AIProviderId(val label: String) {
	GEMINI("Google Gemini"),
}

data class AIModelOption(val id: String, val label: String, val description: String)

/** [parameters] is a JSON Schema object, the common denominator of current tool APIs. */
data class AIToolSpec(val name: String, val description: String, val parameters: JsonObject)

data class AIToolCall(val id: String?, val name: String, val arguments: JsonObject)

data class AIToolResult(val id: String?, val name: String, val content: JsonObject)

sealed interface AIMessage {
	data class User(val text: String) : AIMessage

	/**
	 * [providerState] is opaque outside the provider that produced it. It carries whatever must be
	 * echoed back inside one tool loop, such as Gemini thought signatures.
	 */
	data class Assistant(
		val text: String,
		val toolCalls: List<AIToolCall> = emptyList(),
		val providerState: String? = null,
	) : AIMessage

	data class ToolResults(val results: List<AIToolResult>) : AIMessage
}

data class AIRequest(
	val model: String,
	val systemPrompt: String,
	val messages: List<AIMessage>,
	val maxOutputTokens: Int,
	val tools: List<AIToolSpec> = emptyList(),
	/** False keeps the declarations, needed to read earlier calls, but forbids new ones. */
	val allowToolCalls: Boolean = true,
	/** When present the answer must be JSON matching this schema. */
	val responseSchema: JsonObject? = null,
) {
	override fun toString() = "AIRequest(model=$model, content=[REDACTED])"
}

data class AIUsage(val inputTokens: Int = 0, val outputTokens: Int = 0, val totalTokens: Int = 0) {
	operator fun plus(other: AIUsage) =
		AIUsage(
			inputTokens + other.inputTokens,
			outputTokens + other.outputTokens,
			totalTokens + other.totalTokens,
		)
}

data class AIResponse(val message: AIMessage.Assistant, val usage: AIUsage)

sealed interface AIEvent {
	data class TextDelta(val text: String) : AIEvent

	/** Emitted once, only for an answer the provider reports as complete. */
	data class Completed(val response: AIResponse) : AIEvent
}

interface AIProvider {
	val id: AIProviderId
	val models: List<AIModelOption>
	val defaultModel: String

	/** Guards user-typed model identifiers against families outside this integration. */
	fun isSupportedModel(model: String): Boolean

	/** Cold stream: collecting sends one request, cancelling the collector aborts it. */
	fun stream(request: AIRequest, apiKey: String): Flow<AIEvent>

	/** Validates key and model without generating content, so it consumes no tokens. */
	suspend fun testConnection(model: String, apiKey: String)
}
