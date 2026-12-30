package com.example.cleannotes.ai.providers.central

import android.content.Context
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIEvent
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.domain.AIRequest
import com.example.cleannotes.ai.domain.AIResponse
import com.example.cleannotes.ai.domain.AIUsage
import com.example.cleannotes.sync.SyncEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource

/** Gateway to Clean Mind Web's central AI Orchestrator endpoints. */
interface CentralAIGateway {
	fun isLinked(): Boolean

	suspend fun fetchStatus(): SyncAIStatusResponse

	fun stream(request: AIRequest, agent: String): Flow<AIEvent>

	suspend fun testConnection(): SyncAIStatusResponse
}

/**
 * OkHttp + kotlinx.serialization client for `/api/sync/ai/status` and `/api/sync/ai/complete`.
 * Authenticates exclusively with the device's encrypted Bearer token from `SyncTokenStore` and
 * never embeds or handles provider API keys on Android.
 */
@Singleton
class CentralAIClient internal constructor(
	private val configProvider: () -> Pair<String, String>?,
	private val client: OkHttpClient = defaultClient(),
) : CentralAIGateway {

	@Inject
	constructor(@ApplicationContext context: Context) : this(
		configProvider = { SyncEngine.linkedConfig(context.applicationContext) },
		client = defaultClient(),
	)

	override fun isLinked(): Boolean = configProvider() != null

	override suspend fun fetchStatus(): SyncAIStatusResponse = withContext(Dispatchers.IO) {
		val (urls, token) = configProvider() ?: throw AIException(AIErrorKind.NOT_CONFIGURED)
		var lastFailure: Exception? = null
		for (base in candidateBaseUrls(urls)) {
			val request = Request.Builder()
				.url("$base/api/sync/ai/status")
				.header("Authorization", "Bearer $token")
				.get()
				.build()
			try {
				client.newCall(request).execute().use { response ->
					if (!response.isSuccessful) throw mapHttpError(response)
					val text = response.body.string()
					return@withContext runCatching {
						CentralAIJson.decodeFromString<SyncAIStatusResponse>(text)
					}.getOrElse {
						throw AIException(AIErrorKind.INVALID_OUTPUT)
					}
				}
			} catch (e: CancellationException) {
				throw e
			} catch (e: AIException) {
				throw e
			} catch (e: Exception) {
				lastFailure = e
			}
		}
		throw mapTransportFailure(lastFailure)
	}

	override suspend fun testConnection(): SyncAIStatusResponse {
		val status = fetchStatus()
		if (!status.configured) throw AIException(AIErrorKind.NOT_CONFIGURED)
		if (!status.enabled) throw AIException(AIErrorKind.DISABLED)
		return status
	}

	override fun stream(request: AIRequest, agent: String): Flow<AIEvent> = callbackFlow {
		val config = configProvider()
		if (config == null) {
			close(AIException(AIErrorKind.NOT_CONFIGURED))
			return@callbackFlow
		}
		val (urls, token) = config
		val bases = runCatching { candidateBaseUrls(urls) }.getOrElse {
			close(AIException(AIErrorKind.NETWORK))
			return@callbackFlow
		}
		val payload = CentralAIJson.encodeToString(
			SyncAICompleteRequest.serializer(),
			request.toCentralRequest(agent),
		)
		var activeCall: Call? = null

		launch(Dispatchers.IO) {
			var lastFailure: Exception? = null
			var finished = false
			for (base in bases) {
				val httpRequest = Request.Builder()
					.url("$base/api/sync/ai/complete")
					.header("Authorization", "Bearer $token")
					.header("Accept-Encoding", "identity")
					.post(payload.toRequestBody(JSON_MEDIA_TYPE))
					.build()
				val call = client.newCall(httpRequest)
				activeCall = call
				var emittedAnyDelta = false
				try {
					call.execute().use { response ->
						if (!response.isSuccessful) throw mapHttpError(response)
						val source = response.body.source()
						val streamedText = StringBuilder()
						var completed: AIResponse? = null
						var received = 0L

						while (!source.exhausted()) {
							val line = readLine(source, MAX_STREAM_BYTES - received).trim()
							received += line.length + 1
							if (line.isEmpty()) continue
							val event = runCatching {
								CentralAIJson.decodeFromString<SyncAICompleteEvent>(line)
							}.getOrElse {
								throw AIException(AIErrorKind.INVALID_OUTPUT)
							}
							when (event.type) {
								"heartbeat" -> Unit
								"delta" -> {
									val delta = event.text.orEmpty()
									if (delta.isNotEmpty()) {
										emittedAnyDelta = true
										streamedText.append(delta)
										trySendBlocking(AIEvent.TextDelta(delta))
									}
								}
								"done" -> {
									val finalText = event.text ?: streamedText.toString()
									val calls = event.toolCalls.map { it.toDomain() }
									val providerState = event.providerState?.toString()
									val usage = event.usage?.toDomain() ?: AIUsage()
									completed = AIResponse(
										message = AIMessage.Assistant(
											text = finalText,
											toolCalls = calls,
											providerState = providerState,
										),
										usage = usage,
									)
								}
								"error" -> throw mapStreamEventError(event)
								else -> Unit
							}
						}
						val finalResponse = completed ?: throw AIException(AIErrorKind.INCOMPLETE)
						trySendBlocking(AIEvent.Completed(finalResponse))
						finished = true
						close()
						return@launch
					}
				} catch (e: CancellationException) {
					close(e)
					return@launch
				} catch (e: AIException) {
					close(e)
					return@launch
				} catch (e: Exception) {
					if (emittedAnyDelta) {
						close(mapTransportFailure(e))
						return@launch
					}
					lastFailure = e
				}
			}
			if (!finished) {
				close(mapTransportFailure(lastFailure))
			}
		}

		awaitClose { activeCall?.cancel() }
	}

	private fun readLine(source: BufferedSource, limit: Long): String {
		val end = source.indexOf('\n'.code.toByte(), 0, limit)
		if (end >= 0) return source.readUtf8LineStrict()
		if (source.buffer.size >= limit) throw AIException(AIErrorKind.TRUNCATED)
		return source.readUtf8()
	}

	private fun candidateBaseUrls(urls: String): List<String> {
		val parsed = urls.lines().map(String::trim).filter(String::isNotBlank).map { raw ->
			SyncEngine.privateUrl(raw)
		}
		if (parsed.isEmpty()) throw IOException("No server URL configured")
		return parsed
	}

	private fun mapHttpError(response: Response): AIException {
		val rawBody = runCatching { response.peekBody(MAX_ERROR_BYTES).string() }.getOrNull().orEmpty()
		val unavailable = runCatching {
			CentralAIJson.decodeFromString<SyncAIUnavailableError>(rawBody)
		}.getOrNull()
		if (response.code == 503 && unavailable?.code == "ai_unavailable") {
			val kind = when {
				unavailable.ai?.configured == false -> AIErrorKind.NOT_CONFIGURED
				unavailable.ai?.enabled == false -> AIErrorKind.DISABLED
				else -> AIErrorKind.NOT_CONFIGURED
			}
			return AIException(kind)
		}
		return when (response.code) {
			401 -> AIException(AIErrorKind.AUTHENTICATION)
			403 -> AIException(AIErrorKind.ACCESS_DENIED)
			404 -> AIException(AIErrorKind.MODEL_UNAVAILABLE)
			408, 504 -> AIException(AIErrorKind.TIMEOUT, retryable = true)
			429 -> {
				val retryAfter = response.header("Retry-After")?.toLongOrNull()?.times(1_000L)
				if (unavailable?.code == "quota_exhausted") AIException(AIErrorKind.QUOTA_EXHAUSTED)
				else AIException(AIErrorKind.RATE_LIMIT, retryable = true, retryAfterMillis = retryAfter)
			}
			in 500..599 -> AIException(AIErrorKind.SERVER, retryable = true)
			else -> AIException(AIErrorKind.BAD_REQUEST)
		}
	}

	private fun mapStreamEventError(event: SyncAICompleteEvent): AIException {
		return when {
			event.code == "ai_unavailable" -> AIException(AIErrorKind.NOT_CONFIGURED)
			event.code == "quota_exhausted" -> AIException(AIErrorKind.QUOTA_EXHAUSTED)
			event.code == "rate_limit" || event.status == 429 ->
				AIException(AIErrorKind.RATE_LIMIT, retryable = true)
			event.code == "blocked" -> AIException(AIErrorKind.BLOCKED)
			event.code == "timeout" || event.status == 408 || event.status == 504 ->
				AIException(AIErrorKind.TIMEOUT, retryable = true)
			event.status == 401 -> AIException(AIErrorKind.AUTHENTICATION)
			event.status == 403 -> AIException(AIErrorKind.ACCESS_DENIED)
			event.status == 404 -> AIException(AIErrorKind.MODEL_UNAVAILABLE)
			event.code == "provider_error" || (event.status != null && event.status >= 500) ->
				AIException(AIErrorKind.SERVER, retryable = true)
			else -> AIException(AIErrorKind.BAD_REQUEST)
		}
	}

	private fun mapTransportFailure(error: Exception?): AIException =
		when (error) {
			is AIException -> error
			is InterruptedIOException -> AIException(AIErrorKind.TIMEOUT, retryable = true)
			is IOException -> AIException(AIErrorKind.NETWORK)
			else -> AIException(AIErrorKind.NETWORK)
		}

	companion object {
		private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
		private const val MAX_STREAM_BYTES = 2_000_000L
		private const val MAX_ERROR_BYTES = 64_000L

		fun defaultClient(): OkHttpClient =
			OkHttpClient.Builder()
				.connectTimeout(15, TimeUnit.SECONDS)
				.readTimeout(90, TimeUnit.SECONDS)
				.writeTimeout(20, TimeUnit.SECONDS)
				.callTimeout(180, TimeUnit.SECONDS)
				.followRedirects(false)
				.followSslRedirects(false)
				.retryOnConnectionFailure(false)
				.build()
	}
}
