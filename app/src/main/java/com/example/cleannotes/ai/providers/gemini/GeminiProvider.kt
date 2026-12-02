package com.example.cleannotes.ai.providers.gemini

import com.example.cleannotes.ai.domain.*
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource

/**
 * Gemini over REST. Google publishes no supported Kotlin/Android SDK for a user-supplied key, so the
 * protocol lives here. `generateContent` is stateless: Google keeps no conversation for the app.
 */
class GeminiProvider(
	private val baseUrl: HttpUrl = BASE_URL.toHttpUrl(),
	private val client: OkHttpClient = defaultClient(),
) : AIProvider {
	override val id = AIProviderId.GEMINI

	/** Stable Flash models with a free tier on the pricing page, checked in November 2026. */
	override val models =
		listOf(
			AIModelOption(
				"gemini-3.5-flash-lite",
				"Gemini 3.5 Flash-Lite",
				"Rápido y ligero. Recomendado.",
			),
			AIModelOption("gemini-3.6-flash", "Gemini 3.6 Flash", "Para peticiones más complejas."),
			AIModelOption("gemini-3.8-flash", "Gemini 3.8 Flash", "El Flash de versión más alta."),
		)
	override val defaultModel = "gemini-3.5-flash-lite"

	override fun isSupportedModel(model: String) =
		model.length <= 80 &&
			MODEL_ID.matches(model) &&
			OTHER_MODALITIES.none { it in model }

	override fun stream(request: AIRequest, apiKey: String): Flow<AIEvent> = callbackFlow {
		val url = modelUrl(request.model, ":streamGenerateContent").newBuilder()
		val call =
			client.newCall(
				authorized(url.addQueryParameter("alt", "sse").build(), apiKey)
					// Compression could hold back chunks until a buffer fills.
					.header("Accept-Encoding", "identity")
					.post(
						GeminiProtocol.body(request)
							.toString()
							.toRequestBody("application/json; charset=utf-8".toMediaType())
					)
					.build()
			)
		launch(Dispatchers.IO) {
			val accumulator = GeminiProtocol.Accumulator()
			try {
				call.execute().use { response ->
					if (!response.isSuccessful) throw httpError(response)
					val source = response.body?.source() ?: throw AIException(AIErrorKind.INCOMPLETE)
					val data = StringBuilder()
					var received = 0L
					fun dispatch() {
						if (data.isEmpty()) return
						val chunk = parse(data.toString()) ?: throw AIException(AIErrorKind.INCOMPLETE)
						data.clear()
						val delta = accumulator.accept(chunk)
						if (delta.isNotEmpty()) trySendBlocking(AIEvent.TextDelta(delta))
					}
					while (!source.exhausted()) {
						val line = readLine(source, MAX_STREAM_BYTES - received)
						received += line.length + 1
						if (line.isEmpty()) dispatch()
						else if (line.startsWith("data:")) data.append(line.substring(5).trimStart())
					}
					dispatch()
				}
				trySendBlocking(AIEvent.Completed(accumulator.response()))
				close()
			} catch (error: Exception) {
				close(failure(error, accumulator.usage))
			}
		}
		awaitClose { call.cancel() }
	}

	/**
	 * Returns as soon as one line has arrived, so the answer is shown while it streams, and never
	 * buffers more than [limit] bytes looking for the end of a line.
	 */
	private fun readLine(source: BufferedSource, limit: Long): String {
		val end = source.indexOf('\n'.code.toByte(), 0, limit)
		if (end >= 0) return source.readUtf8LineStrict()
		if (source.buffer.size >= limit) throw AIException(AIErrorKind.TRUNCATED)
		return source.readUtf8()
	}

	override suspend fun testConnection(model: String, apiKey: String) {
		if (!isSupportedModel(model)) throw AIException(AIErrorKind.INVALID_MODEL)
		val call = client.newCall(authorized(modelUrl(model), apiKey).get().build())
		suspendCancellableCoroutine { continuation ->
			continuation.invokeOnCancellation { call.cancel() }
			call.enqueue(
				object : Callback {
					override fun onFailure(call: Call, e: IOException) {
						continuation.resumeWith(Result.failure(failure(e, null)))
					}

					override fun onResponse(call: Call, response: Response) {
						val result = runCatching {
							response.use {
								if (!it.isSuccessful) throw httpError(it)
							}
						}
						continuation.resumeWith(result)
					}
				}
			)
		}
	}

	private fun modelUrl(model: String, method: String = ""): HttpUrl {
		if (!isSupportedModel(model)) throw AIException(AIErrorKind.INVALID_MODEL)
		return baseUrl.newBuilder().addPathSegment("models").addPathSegment(model + method).build()
	}

	// The key goes in a header, never in the URL, so it cannot end up in URL logs.
	private fun authorized(url: HttpUrl, apiKey: String): Request.Builder {
		if (!isPlausibleApiKey(apiKey)) throw AIException(AIErrorKind.AUTHENTICATION)
		return Request.Builder().url(url).header("x-goog-api-key", apiKey)
	}

	private fun httpError(response: Response) =
		GeminiProtocol.error(
			response.code,
			runCatching { parse(response.peekBody(MAX_ERROR_BYTES).string()) }.getOrNull(),
		)

	private fun parse(text: String): JsonObject? =
		runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

	private fun failure(error: Exception, usage: com.example.cleannotes.ai.domain.AIUsage?) =
		when (error) {
			is CancellationException -> error
			is AIException ->
				AIException(error.kind, error.retryable, error.retryAfterMillis, error.usage ?: usage)
			is InterruptedIOException -> AIException(AIErrorKind.TIMEOUT, true, usage = usage)
			is IOException -> AIException(AIErrorKind.NETWORK, usage = usage)
			else -> AIException(AIErrorKind.INVALID_OUTPUT, usage = usage)
		}

	companion object {
		private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
		private const val MAX_STREAM_BYTES = 2_000_000L
		private const val MAX_ERROR_BYTES = 64_000L
		private val MODEL_ID = Regex("gemini-[a-z0-9.-]*flash[a-z0-9.-]*")
		private val OTHER_MODALITIES = listOf("image", "live", "tts", "audio")

		/**
		 * Redirects are refused so the key header cannot follow one, and silent connection retries
		 * are off so one tap never spends quota twice.
		 */
		fun defaultClient(): OkHttpClient =
			OkHttpClient.Builder()
				.connectTimeout(15, TimeUnit.SECONDS)
				.readTimeout(45, TimeUnit.SECONDS)
				.writeTimeout(20, TimeUnit.SECONDS)
				.callTimeout(120, TimeUnit.SECONDS)
				.followRedirects(false)
				.followSslRedirects(false)
				.retryOnConnectionFailure(false)
				.build()
	}
}
