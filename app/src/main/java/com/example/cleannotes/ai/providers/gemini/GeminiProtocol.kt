package com.example.cleannotes.ai.providers.gemini

import com.example.cleannotes.ai.domain.*
import kotlinx.serialization.json.*

/** Wire format of Gemini's `generateContent` REST API (v1beta). Nothing here leaves this package. */
internal object GeminiProtocol {
	fun body(request: AIRequest): JsonObject = buildJsonObject {
		putJsonObject("systemInstruction") {
			putJsonArray("parts") { addJsonObject { put("text", request.systemPrompt) } }
		}
		put("contents", JsonArray(request.messages.map(::content)))
		if (request.tools.isNotEmpty()) {
			putJsonArray("tools") {
				addJsonObject {
					putJsonArray("functionDeclarations") {
						request.tools.forEach { tool ->
							addJsonObject {
								put("name", tool.name)
								put("description", tool.description)
								put("parametersJsonSchema", supported(tool.parameters))
							}
						}
					}
				}
			}
			if (!request.allowToolCalls)
				putJsonObject("toolConfig") {
					putJsonObject("functionCallingConfig") { put("mode", "NONE") }
				}
		}
		putJsonObject("generationConfig") {
			put("maxOutputTokens", request.maxOutputTokens)
			request.responseSchema?.let {
				put("responseMimeType", "application/json")
				put("responseJsonSchema", supported(it))
			}
			// Flash-Lite already defaults to minimal. Larger Gemini 3 Flash models spend fewer
			// quota tokens on thinking with LOW; older families reject the field.
			if (request.model.startsWith("gemini-3") && "lite" !in request.model)
				putJsonObject("thinkingConfig") { put("thinkingLevel", "LOW") }
		}
	}

	/**
	 * Gemini documents a subset of JSON Schema without string lengths, and it refuses a request
	 * whose long lists give the schema "too many states for serving". Those limits are told in the
	 * description instead and are still enforced locally on whatever comes back.
	 */
	private fun supported(schema: JsonElement): JsonElement =
		when (schema) {
			is JsonObject -> {
				// A property may itself be called like a keyword; only the keyword is a number.
				val length = schema.limit("maxLength")
				val items = schema.limit("maxItems")?.takeIf { it > MAX_WIRE_ITEMS }
				val kept =
					schema
						.filterNot { (key, value) ->
							value is JsonPrimitive &&
								(key == "maxLength" || key == "maxItems" && items != null)
						}
						.mapValues { supported(it.value) }
				val notes =
					listOfNotNull(
						length?.let { "Máximo $it caracteres." },
						items?.let { "Máximo $it elementos." },
					)
				if (notes.isEmpty()) JsonObject(kept)
				else {
					val described = (kept["description"] as? JsonPrimitive)?.content.orEmpty()
					val text = (listOf(described) + notes).joinToString(" ").trim()
					JsonObject(kept + ("description" to JsonPrimitive(text)))
				}
			}
			is JsonArray -> JsonArray(schema.map(::supported))
			else -> schema
		}

	private fun JsonObject.limit(keyword: String) = (get(keyword) as? JsonPrimitive)?.intOrNull

	private fun content(message: AIMessage): JsonObject =
		when (message) {
			is AIMessage.User -> turn("user", listOf(buildJsonObject { put("text", message.text) }))
			is AIMessage.Assistant ->
				message.providerState?.let { Json.parseToJsonElement(it).jsonObject }
					?: turn(
						"model",
						buildList {
							if (message.text.isNotEmpty())
								add(buildJsonObject { put("text", message.text) })
							message.toolCalls.forEach { call ->
								add(
									buildJsonObject {
										putJsonObject("functionCall") {
											call.id?.let { put("id", it) }
											put("name", call.name)
											put("args", call.arguments)
										}
									}
								)
							}
						},
					)
			is AIMessage.ToolResults ->
				turn(
					"user",
					message.results.map { result ->
						buildJsonObject {
							putJsonObject("functionResponse") {
								result.id?.let { put("id", it) }
								put("name", result.name)
								put("response", result.content)
							}
						}
					},
				)
		}

	private fun turn(role: String, parts: List<JsonObject>) = buildJsonObject {
		put("role", role)
		put("parts", JsonArray(parts))
	}

	/** Collects the chunks of one streamed answer. */
	class Accumulator {
		private val parts = mutableListOf<JsonObject>()
		private val text = StringBuilder()
		private val calls = mutableListOf<AIToolCall>()
		private var finish: String? = null
		var usage = AIUsage()
			private set

		/** Returns the visible text added by [chunk]. */
		fun accept(chunk: JsonObject): String {
			chunk.obj("error")?.let { error ->
				throw error(error.int("code") ?: 500, buildJsonObject { put("error", error) })
			}
			chunk.obj("usageMetadata")?.let { metadata ->
				usage =
					AIUsage(
						metadata.int("promptTokenCount") ?: usage.inputTokens,
						// Thinking tokens are generated output and count against the quota.
						(metadata.int("candidatesTokenCount") ?: 0) +
							(metadata.int("thoughtsTokenCount") ?: 0),
						metadata.int("totalTokenCount") ?: usage.totalTokens,
					)
			}
			if (chunk.obj("promptFeedback")?.string("blockReason") != null)
				fail(AIErrorKind.BLOCKED)
			val candidate = (chunk["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
			candidate ?: return ""
			candidate.string("finishReason")?.let { finish = it }
			val added = StringBuilder()
			(candidate.obj("content")?.get("parts") as? JsonArray)?.forEach { element ->
				val part = element as? JsonObject ?: fail(AIErrorKind.INVALID_OUTPUT)
				parts += part
				val thought = (part["thought"] as? JsonPrimitive)?.booleanOrNull == true
				if (!thought) part.string("text")?.let(added::append)
				part.obj("functionCall")?.let { call ->
					calls +=
						AIToolCall(
							call.string("id"),
							call.string("name") ?: fail(AIErrorKind.INVALID_OUTPUT),
							call.obj("args") ?: JsonObject(emptyMap()),
						)
				}
			}
			text.append(added)
			if (text.length > MAX_TEXT_CHARS || parts.size > MAX_PARTS) fail(AIErrorKind.TRUNCATED)
			return added.toString()
		}

		fun response(): AIResponse {
			when (finish) {
				"STOP" -> Unit
				null -> fail(AIErrorKind.INCOMPLETE)
				"MAX_TOKENS" -> fail(AIErrorKind.TRUNCATED)
				"SAFETY",
				"RECITATION",
				"BLOCKLIST",
				"PROHIBITED_CONTENT",
				"SPII" -> fail(AIErrorKind.BLOCKED)
				else -> fail(AIErrorKind.INVALID_OUTPUT)
			}
			if (text.isBlank() && calls.isEmpty()) fail(AIErrorKind.INCOMPLETE)
			val state = turn("model", parts).toString()
			return AIResponse(AIMessage.Assistant(text.toString(), calls.toList(), state), usage)
		}

		private fun fail(kind: AIErrorKind): Nothing = throw AIException(kind, usage = usage)
	}

	/** Maps a Google RPC error body to a user-facing failure. */
	fun error(status: Int, body: JsonObject?): AIException {
		val error = body?.obj("error")
		val details =
			(error?.get("details") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
		val invalidKey = details.any { it.string("reason") == "API_KEY_INVALID" }
		val daily =
			details
				.flatMap { (it["violations"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty() }
				.any { it.string("quotaId")?.contains("PerDay", ignoreCase = true) == true }
		val retryAfter =
			details
				.firstNotNullOfOrNull { it.string("retryDelay") }
				?.removeSuffix("s")
				?.toDoubleOrNull()
				?.let { (it * 1_000).toLong() }
		return when {
			invalidKey || status == 401 -> AIException(AIErrorKind.AUTHENTICATION)
			status == 403 || error?.string("status") == "FAILED_PRECONDITION" ->
				AIException(AIErrorKind.ACCESS_DENIED)
			status == 404 -> AIException(AIErrorKind.MODEL_UNAVAILABLE)
			status == 429 && daily -> AIException(AIErrorKind.QUOTA_EXHAUSTED)
			status == 429 ->
				AIException(AIErrorKind.RATE_LIMIT, retryable = true, retryAfterMillis = retryAfter)
			status == 408 || status == 504 -> AIException(AIErrorKind.TIMEOUT, retryable = true)
			status >= 500 -> AIException(AIErrorKind.SERVER, retryable = true)
			else -> AIException(AIErrorKind.BAD_REQUEST)
		}
	}

	private fun JsonObject.obj(name: String) = get(name) as? JsonObject

	private fun JsonObject.string(name: String) =
		(get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

	private fun JsonObject.int(name: String) = (get(name) as? JsonPrimitive)?.intOrNull

	/** The longest list limit that is sent. The other features stay below it. */
	private const val MAX_WIRE_ITEMS = 40
	private const val MAX_TEXT_CHARS = 40_000
	private const val MAX_PARTS = 4_000
}
