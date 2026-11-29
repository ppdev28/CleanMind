package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.providers.gemini.GeminiProvider
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Exercises the real HTTP client against a local server; no Gemini quota is used. */
class GeminiProviderTest {
	private val server = MockWebServer()
	private lateinit var provider: GeminiProvider
	private val key = "test-key-0123456789abcdef"

	@Before
	fun start() {
		server.start()
		provider = GeminiProvider(server.url("/v1beta"))
	}

	@After fun stop() = server.shutdown()

	private fun request(
		model: String = "gemini-3.5-flash-lite",
		messages: List<AIMessage> = listOf(AIMessage.User("hola")),
		tools: List<AIToolSpec> = emptyList(),
		schema: JsonObject? = null,
		allowCalls: Boolean = true,
	) = AIRequest(model, "reglas", messages, 1024, tools, allowCalls, schema)

	private fun sse(vararg chunks: String) =
		MockResponse()
			.setHeader("Content-Type", "text/event-stream")
			.setBody(chunks.joinToString("") { "data: $it\r\n\r\n" })

	private fun textChunk(text: String, finish: String? = null) =
		"""{"candidates":[{"content":{"role":"model","parts":[{"text":"$text"}]}""" +
			(finish?.let { ""","finishReason":"$it"""" } ?: "") +
			"""}],"usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":3,""" +
			""""thoughtsTokenCount":2,"totalTokenCount":17}}"""

	private fun events(request: AIRequest = request()) = runBlocking {
		provider.stream(request, key).toList()
	}

	private fun failureOf(response: MockResponse): AIException {
		server.enqueue(response)
		return assertThrows(AIException::class.java) { events() }
	}

	private fun errorBody(code: Int, status: String, details: String = "") =
		MockResponse()
			.setResponseCode(code)
			.setBody(
				"""{"error":{"code":$code,"status":"$status","message":"secreto eco",""" +
					""""details":[$details]}}"""
			)

	@Test
	fun `streams text in order and reports usage including thinking`() {
		server.enqueue(sse(textChunk("Hola "), textChunk("mundo", "STOP")))
		val result = events()
		assertEquals(
			listOf("Hola ", "mundo"),
			result.filterIsInstance<AIEvent.TextDelta>().map { it.text },
		)
		val response = (result.last() as AIEvent.Completed).response
		assertEquals("Hola mundo", response.message.text)
		assertEquals(AIUsage(12, 5, 17), response.usage)
	}

	@Test
	fun `sends the key only in a header and the documented request shape`() {
		server.enqueue(sse(textChunk("ok", "STOP")))
		val schema = buildJsonObject { put("type", "object") }
		val bounded = buildJsonObject {
			put("type", "object")
			putJsonObject("properties") {
				putJsonObject("maxLength") {
					put("type", "string")
					put("maxLength", 5)
				}
			}
		}
		server.enqueue(sse(textChunk("ok", "STOP")))
		events(request(schema = schema))
		val sent = server.takeRequest()
		assertEquals(
			"/v1beta/models/gemini-3.5-flash-lite:streamGenerateContent?alt=sse",
			sent.path,
		)
		assertEquals(key, sent.getHeader("x-goog-api-key"))
		assertFalse(sent.path!!.contains(key))
		val body = Json.parseToJsonElement(sent.body.readUtf8()).jsonObject
		assertEquals(
			"reglas",
			body["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!
				.jsonPrimitive
				.content,
		)
		val config = body["generationConfig"]!!.jsonObject
		assertEquals(1024, config["maxOutputTokens"]!!.jsonPrimitive.int)
		assertEquals("application/json", config["responseMimeType"]!!.jsonPrimitive.content)
		assertEquals(schema, config["responseJsonSchema"])
		assertNull(config["thinkingConfig"])
		assertNull(config["temperature"])
		assertNull(body["tools"])
		// String lengths are removed from the wire schema, but a property may use that name.
		events(request(schema = bounded))
		val wire =
			Json.parseToJsonElement(server.takeRequest().body.readUtf8())
				.jsonObject["generationConfig"]!!
				.jsonObject["responseJsonSchema"]!!
				.jsonObject["properties"]!!
				.jsonObject["maxLength"]!!
				.jsonObject
		assertEquals(setOf("type", "description"), wire.keys)
		assertEquals("Máximo 5 caracteres.", wire["description"]!!.jsonPrimitive.content)
	}

	@Test
	fun `long list limits are described instead of sent`() {
		server.enqueue(sse(textChunk("ok", "STOP")))
		fun list(limit: Int) = buildJsonObject {
			put("type", "array")
			put("description", "Líneas.")
			putJsonObject("items") { put("type", "string") }
			put("maxItems", limit)
		}
		val schema = buildJsonObject {
			put("type", "object")
			putJsonObject("properties") {
				put("short", list(40))
				put("long", list(41))
			}
		}
		events(request(schema = schema))
		val wire =
			Json.parseToJsonElement(server.takeRequest().body.readUtf8())
				.jsonObject["generationConfig"]!!
				.jsonObject["responseJsonSchema"]!!
				.jsonObject["properties"]!!
				.jsonObject
		assertEquals(list(40), wire["short"])
		val long = wire["long"]!!.jsonObject
		assertEquals(setOf("type", "description", "items"), long.keys)
		assertEquals("Líneas. Máximo 41 elementos.", long["description"]!!.jsonPrimitive.content)
	}

	@Test
	fun `limits thinking on larger flash models and can forbid new tool calls`() {
		server.enqueue(sse(textChunk("ok", "STOP")))
		val tool = AIToolSpec("search_notes", "Busca", buildJsonObject { put("type", "object") })
		events(request("gemini-3.8-flash", tools = listOf(tool), allowCalls = false))
		val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
		assertEquals(
			"LOW",
			body["generationConfig"]!!.jsonObject["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!
				.jsonPrimitive
				.content,
		)
		val declaration =
			body["tools"]!!.jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray[0].jsonObject
		assertEquals("search_notes", declaration["name"]!!.jsonPrimitive.content)
		assertNotNull(declaration["parametersJsonSchema"])
		assertEquals(
			"NONE",
			body["toolConfig"]!!.jsonObject["functionCallingConfig"]!!.jsonObject["mode"]!!
				.jsonPrimitive
				.content,
		)
	}

	@Test
	fun `function calls keep ids and thought signatures when sent back`() {
		server.enqueue(
			sse(
				"""{"candidates":[{"content":{"parts":[{"functionCall":{"id":"c1",""" +
					""""name":"search_notes","args":{"query":"código"}},""" +
					""""thoughtSignature":"firma-opaca"}]},"finishReason":"STOP"}]}"""
			)
		)
		val message = (events().last() as AIEvent.Completed).response.message
		val call = message.toolCalls.single()
		assertEquals("c1", call.id)
		assertEquals("código", call.arguments["query"]!!.jsonPrimitive.content)
		server.takeRequest()
		server.enqueue(sse(textChunk("listo", "STOP")))
		val result = AIToolResult("c1", "search_notes", buildJsonObject { put("total", 0) })
		events(
			request(
				messages =
					listOf(
						AIMessage.User("busca"),
						message,
						AIMessage.ToolResults(listOf(result)),
					)
			)
		)
		val contents =
			Json.parseToJsonElement(server.takeRequest().body.readUtf8())
				.jsonObject["contents"]!!
				.jsonArray
		val modelPart = contents[1].jsonObject["parts"]!!.jsonArray[0].jsonObject
		assertEquals("firma-opaca", modelPart["thoughtSignature"]!!.jsonPrimitive.content)
		val response =
			contents[2].jsonObject["parts"]!!.jsonArray[0].jsonObject["functionResponse"]!!
				.jsonObject
		assertEquals("c1", response["id"]!!.jsonPrimitive.content)
		assertEquals(0, response["response"]!!.jsonObject["total"]!!.jsonPrimitive.int)
	}

	@Test
	fun `the first words arrive while the answer is still being sent`() = runBlocking {
		val first = "data: ${textChunk("Primero ")}\r\n\r\n"
		val rest = "data: ${textChunk("después", "STOP")}\r\n\r\n"
		// One piece per period: the second half is held back for two seconds.
		server.enqueue(
			MockResponse()
				.setBody(first + rest)
				.throttleBody(first.toByteArray().size.toLong(), 2, TimeUnit.SECONDS)
		)
		val started = System.nanoTime()
		val times = mutableListOf<Long>()
		provider.stream(request(), key).collect {
			times += TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
		}
		assertTrue("primer texto a ${times.first()} ms", times.first() < 1_500)
		assertTrue("final a ${times.last()} ms", times.last() >= 1_800)
	}

	@Test
	fun `an oversized stream is cut off`() {
		val error = failureOf(MockResponse().setBody("data: " + "x".repeat(2_100_000)))
		assertEquals(AIErrorKind.TRUNCATED, error.kind)
	}

	@Test
	fun `thought text is not shown`() {
		server.enqueue(
			sse(
				"""{"candidates":[{"content":{"parts":[{"text":"pienso","thought":true},""" +
					"""{"text":"respuesta"}]},"finishReason":"STOP"}]}"""
			)
		)
		assertEquals("respuesta", (events().last() as AIEvent.Completed).response.message.text)
	}

	@Test
	fun `incomplete truncated and blocked answers are never reported as complete`() {
		assertEquals(AIErrorKind.INCOMPLETE, failureOf(sse(textChunk("a medias"))).kind)
		val truncated = failureOf(sse(textChunk("largo", "MAX_TOKENS")))
		assertEquals(AIErrorKind.TRUNCATED, truncated.kind)
		assertEquals(17, truncated.usage!!.totalTokens)
		assertEquals(AIErrorKind.BLOCKED, failureOf(sse(textChunk("x", "SAFETY"))).kind)
		assertEquals(
			AIErrorKind.BLOCKED,
			failureOf(sse("""{"promptFeedback":{"blockReason":"SAFETY"}}""")).kind,
		)
		assertEquals(
			AIErrorKind.INVALID_OUTPUT,
			failureOf(sse(textChunk("x", "MALFORMED_FUNCTION_CALL"))).kind,
		)
		assertEquals(AIErrorKind.INCOMPLETE, failureOf(sse("""{"candidates":[""")).kind)
		assertEquals(AIErrorKind.INCOMPLETE, failureOf(sse()).kind)
	}

	@Test
	fun `maps authentication access model and server errors without echoing them`() {
		val invalid =
			failureOf(errorBody(400, "INVALID_ARGUMENT", """{"reason":"API_KEY_INVALID"}"""))
		assertEquals(AIErrorKind.AUTHENTICATION, invalid.kind)
		assertFalse(invalid.message!!.contains("secreto"))
		assertEquals(
			AIErrorKind.ACCESS_DENIED,
			failureOf(errorBody(403, "PERMISSION_DENIED")).kind,
		)
		assertEquals(
			AIErrorKind.ACCESS_DENIED,
			failureOf(errorBody(400, "FAILED_PRECONDITION")).kind,
		)
		assertEquals(AIErrorKind.MODEL_UNAVAILABLE, failureOf(errorBody(404, "NOT_FOUND")).kind)
		assertEquals(AIErrorKind.BAD_REQUEST, failureOf(errorBody(400, "INVALID_ARGUMENT")).kind)
		val server = failureOf(errorBody(503, "UNAVAILABLE"))
		assertEquals(AIErrorKind.SERVER, server.kind)
		assertTrue(server.retryable)
		assertEquals(
			AIErrorKind.SERVER,
			failureOf(MockResponse().setResponseCode(500).setBody("<html>")).kind,
		)
	}

	@Test
	fun `distinguishes a short rate limit from an exhausted daily quota`() {
		val minute =
			failureOf(
				errorBody(
					429,
					"RESOURCE_EXHAUSTED",
					"""{"violations":[{"quotaId":"RequestsPerMinutePerProject"}]},""" +
						"""{"retryDelay":"7.5s"}""",
				)
			)
		assertEquals(AIErrorKind.RATE_LIMIT, minute.kind)
		assertTrue(minute.retryable)
		assertEquals(7_500L, minute.retryAfterMillis)
		val day =
			failureOf(
				errorBody(
					429,
					"RESOURCE_EXHAUSTED",
					"""{"violations":[{"quotaId":"GenerateRequestsPerDayPerProject-FreeTier"}]}""",
				)
			)
		assertEquals(AIErrorKind.QUOTA_EXHAUSTED, day.kind)
		assertFalse(day.retryable)
	}

	@Test
	fun `redirects are refused so the key cannot follow them`() {
		server.enqueue(
			MockResponse().setResponseCode(302).setHeader("Location", server.url("/robo"))
		)
		assertThrows(AIException::class.java) { events() }
		assertEquals(1, server.requestCount)
	}

	@Test
	fun `timeouts and lost connections have their own errors`() {
		provider =
			GeminiProvider(
				server.url("/v1beta"),
				OkHttpClient.Builder().readTimeout(150, TimeUnit.MILLISECONDS).build(),
			)
		assertEquals(
			AIErrorKind.TIMEOUT,
			failureOf(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)).kind,
		)
		server.shutdown()
		val offline = assertThrows(AIException::class.java) { events() }
		assertEquals(AIErrorKind.NETWORK, offline.kind)
	}

	@Test
	fun `cancelling the collector aborts the request`() = runBlocking {
		server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
		val job = launch(Dispatchers.IO) { provider.stream(request(), key).toList() }
		assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
		val cancelled = async(Dispatchers.IO) { job.cancelAndJoin() }
		kotlinx.coroutines.withTimeout(5_000) { cancelled.await() }
		assertTrue(job.isCancelled)
	}

	@Test
	fun `connection test reads the model without generating content`() = runBlocking {
		server.enqueue(MockResponse().setBody("""{"name":"models/gemini-3.5-flash-lite"}"""))
		provider.testConnection("gemini-3.5-flash-lite", key)
		val sent = server.takeRequest()
		assertEquals("GET", sent.method)
		assertEquals("/v1beta/models/gemini-3.5-flash-lite", sent.path)
		server.enqueue(errorBody(400, "INVALID_ARGUMENT", """{"reason":"API_KEY_INVALID"}"""))
		val error =
			assertThrows(AIException::class.java) {
				runBlocking { provider.testConnection("gemini-3.5-flash-lite", key) }
			}
		assertEquals(AIErrorKind.AUTHENTICATION, error.kind)
	}

	@Test
	fun `only flash text models are accepted and bad keys never leave the device`() {
		listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-flash-latest").forEach {
			assertTrue(it, provider.isSupportedModel(it))
		}
		listOf(
				"gemini-3.1-pro-preview",
				"gemini-3.8-flash-image",
				"gemini-3.8-flash-live",
				"gemini-flash/../x",
				"gpt-5",
				"",
			)
			.forEach { assertFalse(it, provider.isSupportedModel(it)) }
		assertEquals(
			AIErrorKind.INVALID_MODEL,
			assertThrows(AIException::class.java) { events(request("gemini-pro")) }.kind,
		)
		val error =
			assertThrows(AIException::class.java) {
				runBlocking { provider.stream(request(), "corta\n").toList() }
			}
		assertEquals(AIErrorKind.AUTHENTICATION, error.kind)
		assertEquals(0, server.requestCount)
	}
}
