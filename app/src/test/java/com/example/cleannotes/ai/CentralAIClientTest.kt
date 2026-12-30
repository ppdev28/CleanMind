package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIEvent
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.domain.AIRequest
import com.example.cleannotes.ai.domain.AIToolCall
import com.example.cleannotes.ai.domain.AIToolResult
import com.example.cleannotes.ai.domain.AIToolSpec
import com.example.cleannotes.ai.providers.central.CentralAIClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CentralAIClientTest {
	private fun sampleRequest(providerState: String? = null) = AIRequest(
		model = "gemini-3.5-flash-lite",
		systemPrompt = "Asistente Clean Mind",
		messages = buildList {
			add(AIMessage.User("Resume mis notas"))
			if (providerState != null) {
				add(
					AIMessage.Assistant(
						text = "",
						toolCalls = listOf(AIToolCall("c1", "search_notes", buildJsonObject { put("q", "sync") })),
						providerState = providerState,
					)
				)
				add(
					AIMessage.ToolResults(
						listOf(AIToolResult("c1", "search_notes", buildJsonObject { put("count", 1) }))
					)
				)
			}
		},
		maxOutputTokens = 1024,
		tools = listOf(
			AIToolSpec(
				name = "search_notes",
				description = "Buscar notas",
				parameters = buildJsonObject { put("type", "object") },
			)
		),
	)

	@Test
	fun fetchStatusAndTestConnectionSendBearerAndValidateAvailability() = runBlocking {
		MockWebServer().use { server ->
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					"""{"configured":true,"enabled":true,"provider":"gemini","model":"gemini-3.5-flash-lite"}"""
				)
			)
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					"""{"configured":true,"enabled":false,"provider":"gemini","model":"gemini-3.5-flash-lite"}"""
				)
			)
			val client = CentralAIClient(configProvider = { server.url("/").toString() to "bearer-123" })

			val status = client.testConnection()
			assertTrue(status.configured && status.enabled)
			assertEquals("gemini", status.provider)
			val req = server.takeRequest()
			assertEquals("GET", req.method)
			assertEquals("/api/sync/ai/status", req.path)
			assertEquals("Bearer bearer-123", req.getHeader("Authorization"))

			val disabledErr = runCatching { client.testConnection() }.exceptionOrNull() as? AIException
			assertEquals(AIErrorKind.DISABLED, disabledErr?.kind)
		}
	}

	@Test
	fun streamHandlesNdjsonHeartbeatDeltaDoneToolCallsAndOpaqueProviderState() = runBlocking {
		val opaqueState = """[{"thoughtSignature":"sig-abc-123","part":1}]"""
		MockWebServer().use { server ->
			val ndjson = listOf(
				"""{"type":"heartbeat"}""",
				"""{"type":"delta","text":"Hola "}""",
				"""{"type":"delta","text":"mundo"}""",
				"""{"type":"done","text":"Hola mundo","toolCalls":[{"id":"call-9","name":"create_note","arguments":{"title":"Test"}}],"providerState":$opaqueState,"usage":{"inputTokens":50,"outputTokens":20,"totalTokens":70},"provider":"gemini","model":"gemini-3.5-flash-lite"}""",
			).joinToString("\n") + "\n"
			server.enqueue(MockResponse().setResponseCode(200).setBody(ndjson))

			val client = CentralAIClient(configProvider = { server.url("/").toString() to "tok-stream" })
			val events = client.stream(sampleRequest(providerState = opaqueState), agent = "notes").toList()

			assertEquals(3, events.size)
			assertEquals(AIEvent.TextDelta("Hola "), events[0])
			assertEquals(AIEvent.TextDelta("mundo"), events[1])
			val completed = (events[2] as AIEvent.Completed).response
			assertEquals("Hola mundo", completed.message.text)
			assertEquals(1, completed.message.toolCalls.size)
			assertEquals("create_note", completed.message.toolCalls.single().name)
			assertEquals(70, completed.usage.totalTokens)
			assertNotNull(completed.message.providerState)
			assertEquals(
				"sig-abc-123",
				Json.parseToJsonElement(completed.message.providerState!!).jsonArray[0].jsonObject["thoughtSignature"]!!.jsonPrimitive.content,
			)

			val recorded = server.takeRequest()
			assertEquals("POST", recorded.method)
			assertEquals("/api/sync/ai/complete", recorded.path)
			assertEquals("Bearer tok-stream", recorded.getHeader("Authorization"))
			val sent = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
			assertEquals("notes", sent["agent"]!!.jsonPrimitive.content)
			val assistantMsg = sent["messages"]!!.jsonArray[1].jsonObject
			assertEquals(
				"sig-abc-123",
				assistantMsg["providerState"]!!.jsonArray[0].jsonObject["thoughtSignature"]!!.jsonPrimitive.content,
			)
		}
	}

	@Test
	fun mapsHttpErrors503AiUnavailable401_403_429AndNdjsonErrorEvent() = runBlocking {
		MockWebServer().use { server ->
			server.enqueue(
				MockResponse().setResponseCode(503).setBody(
					"""{"error":"No configurada","code":"ai_unavailable","ai":{"configured":false,"enabled":false}}"""
				)
			)
			server.enqueue(
				MockResponse().setResponseCode(503).setBody(
					"""{"error":"Desactivada","code":"ai_unavailable","ai":{"configured":true,"enabled":false}}"""
				)
			)
			server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))
			server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Forbidden"}"""))
			server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "5").setBody("""{"error":"Rate limit"}"""))
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					"""{"type":"error","code":"provider_error","message":"Upstream fail","status":502}""" + "\n"
				)
			)

			val client = CentralAIClient(configProvider = { server.url("/").toString() to "tok-err" })
			val req = sampleRequest()

			assertEquals(
				AIErrorKind.NOT_CONFIGURED,
				(runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException).kind,
			)
			assertEquals(
				AIErrorKind.DISABLED,
				(runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException).kind,
			)
			assertEquals(
				AIErrorKind.AUTHENTICATION,
				(runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException).kind,
			)
			assertEquals(
				AIErrorKind.ACCESS_DENIED,
				(runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException).kind,
			)
			val rateErr = runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException
			assertEquals(AIErrorKind.RATE_LIMIT, rateErr.kind)
			assertEquals(5_000L, rateErr.retryAfterMillis)
			assertEquals(
				AIErrorKind.SERVER,
				(runCatching { client.stream(req, "notes").toList() }.exceptionOrNull() as AIException).kind,
			)
		}
	}

	@Test
	fun mapsNetworkDisconnectAndTimeout() = runBlocking {
		val fastClient = OkHttpClient.Builder()
			.connectTimeout(1, TimeUnit.SECONDS)
			.readTimeout(200, TimeUnit.MILLISECONDS)
			.build()
		MockWebServer().use { server ->
			server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
			server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
			val client = CentralAIClient(
				configProvider = { server.url("/").toString() to "tok-net" },
				client = fastClient,
			)

			val netErr = runCatching { client.stream(sampleRequest(), "notes").toList() }.exceptionOrNull() as AIException
			assertEquals(AIErrorKind.NETWORK, netErr.kind)

			val timeoutErr = runCatching { client.stream(sampleRequest(), "notes").toList() }.exceptionOrNull() as AIException
			assertEquals(AIErrorKind.TIMEOUT, timeoutErr.kind)
			assertTrue(timeoutErr.retryable)
		}
	}
}
