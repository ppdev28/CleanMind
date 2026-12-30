package com.example.cleannotes.ai.providers.central

import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.domain.AIRequest
import com.example.cleannotes.ai.domain.AIToolCall
import com.example.cleannotes.ai.domain.AIUsage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal val CentralAIJson = Json {
	ignoreUnknownKeys = true
	encodeDefaults = true
	explicitNulls = false
	coerceInputValues = true
}

@Serializable
data class SyncAIProviderInfo(
	val id: String,
	val label: String = "",
	val models: List<String> = emptyList(),
	val defaultModel: String = "",
)

@Serializable
data class SyncAIPermissions(
	val allowNotes: Boolean = false,
	val allowTasks: Boolean = false,
)

@Serializable
data class SyncAILimits(
	val requestsPerMinute: Int = 8,
	val requestsPerDay: Int = 100,
	val dailyTokenLimit: Int = 100_000,
	val maxOutputTokens: Int = 4096,
)

@Serializable
data class SyncAIUsageStats(
	val day: String = "",
	val requestsToday: Int = 0,
	val tokensToday: Long = 0,
	val totalRequests: Long = 0,
	val totalInputTokens: Long = 0,
	val totalOutputTokens: Long = 0,
)

@Serializable
data class SyncAIStatusResponse(
	val configured: Boolean = false,
	val enabled: Boolean = false,
	val provider: String? = null,
	val providers: List<SyncAIProviderInfo> = emptyList(),
	val model: String? = null,
	val models: List<String> = emptyList(),
	val permissions: SyncAIPermissions = SyncAIPermissions(),
	val limits: SyncAILimits = SyncAILimits(),
	val usage: SyncAIUsageStats = SyncAIUsageStats(),
)

@Serializable
data class SyncAIAvailability(
	val configured: Boolean = false,
	val enabled: Boolean = false,
	val model: String? = null,
	val provider: String? = null,
)

@Serializable
data class SyncAIUnavailableError(
	val error: String = "",
	val code: String = "",
	val ai: SyncAIAvailability? = null,
)

@Serializable
data class SyncAIToolCall(
	val id: String? = null,
	val name: String,
	val arguments: JsonObject = JsonObject(emptyMap()),
) {
	fun toDomain() = AIToolCall(id = id, name = name, arguments = arguments)
}

@Serializable
data class SyncAIToolResult(
	val id: String? = null,
	val name: String,
	val response: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class SyncAIMessage(
	val role: String,
	val text: String? = null,
	val toolCalls: List<SyncAIToolCall>? = null,
	val providerState: JsonElement? = null,
	val results: List<SyncAIToolResult>? = null,
)

@Serializable
data class SyncAIToolSpec(
	val name: String,
	val description: String,
	val schema: JsonObject,
)

@Serializable
data class SyncAICompleteRequest(
	val model: String? = null,
	val systemPrompt: String,
	val messages: List<SyncAIMessage>,
	val maxOutputTokens: Int? = null,
	val tools: List<SyncAIToolSpec> = emptyList(),
	val allowToolCalls: Boolean? = null,
	val responseSchema: JsonObject? = null,
	val agent: String? = null,
)

@Serializable
data class SyncAIUsage(
	val inputTokens: Int = 0,
	val outputTokens: Int = 0,
	val totalTokens: Int = 0,
) {
	fun toDomain() = AIUsage(inputTokens = inputTokens, outputTokens = outputTokens, totalTokens = totalTokens)
}

@Serializable
data class SyncAICompleteEvent(
	val type: String,
	val text: String? = null,
	val toolCalls: List<SyncAIToolCall> = emptyList(),
	val providerState: JsonElement? = null,
	val usage: SyncAIUsage? = null,
	val provider: String? = null,
	val model: String? = null,
	val code: String? = null,
	val message: String? = null,
	val status: Int? = null,
)

@Serializable
data class SyncAIProposalAction(
	val name: String,
	val args: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class SyncAIProposalPreview(
	val id: Int? = null,
	val title: String = "",
	val deleted: Boolean = false,
	val folder: String? = null,
	val text: String = "",
	val truncated: Boolean = false,
)

@Serializable
data class SyncAIAppliedProposal(
	val id: String,
	val description: String = "",
	val destructive: Boolean = false,
	val status: String = "",
	val selected: Boolean = true,
	val resultIds: List<Int> = emptyList(),
	val action: SyncAIProposalAction? = null,
	val preview: List<SyncAIProposalPreview> = emptyList(),
)

@Serializable
data class SyncAIApplyRequest(
	val ids: List<String>,
	val confirmDestructive: Boolean? = null,
)

@Serializable
data class SyncAIApplyResponse(
	val proposals: List<SyncAIAppliedProposal> = emptyList(),
)

internal fun AIRequest.toCentralRequest(agent: String): SyncAICompleteRequest =
	SyncAICompleteRequest(
		model = model.trim().takeIf { it.isNotEmpty() },
		systemPrompt = systemPrompt,
		messages = messages.map { message ->
			when (message) {
				is AIMessage.User -> SyncAIMessage(role = "user", text = message.text)
				is AIMessage.Assistant -> SyncAIMessage(
					role = "assistant",
					text = message.text,
					toolCalls = message.toolCalls.takeIf { it.isNotEmpty() }?.map { call ->
						SyncAIToolCall(id = call.id, name = call.name, arguments = call.arguments)
					},
					providerState = message.providerState?.let { raw ->
						runCatching { CentralAIJson.parseToJsonElement(raw) }.getOrNull()
					},
				)
				is AIMessage.ToolResults -> SyncAIMessage(
					role = "tool_results",
					results = message.results.map { result ->
						SyncAIToolResult(id = result.id, name = result.name, response = result.content)
					},
				)
			}
		},
		maxOutputTokens = maxOutputTokens,
		tools = tools.map { tool ->
			SyncAIToolSpec(name = tool.name, description = tool.description, schema = tool.parameters)
		},
		allowToolCalls = if (tools.isNotEmpty()) allowToolCalls else null,
		responseSchema = responseSchema,
		agent = agent.takeIf { it.isNotBlank() },
	)
