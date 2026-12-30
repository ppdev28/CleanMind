package com.example.cleannotes.unload

import android.content.Context
import com.example.cleannotes.sync.SyncEngine
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed class UnloadSyncResult<out T> {
	data class Success<T>(val value: T) : UnloadSyncResult<T>()
	data class AiUnavailable(val message: String, val ai: UnloadAiInfo? = null) : UnloadSyncResult<Nothing>()
	data class NotLinked(val message: String = "Vincula este teléfono con Clean Mind Web en Ajustes.") :
		UnloadSyncResult<Nothing>()
	data class Error(val message: String, val status: Int? = null) : UnloadSyncResult<Nothing>()
}

/**
 * Bearer-token HTTP client for Mind Unload sync endpoints.
 * Mirrors `WorkspaceSync` / `SyncEngine` conventions and never embeds or exposes AI API keys.
 */
object UnloadSync {
	private fun postJson(
		urls: String,
		token: String,
		route: String,
		jsonBody: String,
		readTimeoutMs: Int = 20_000,
	): Pair<Int, String> {
		var failure: Exception? = null
		val payload = jsonBody.toByteArray(Charsets.UTF_8)
		for (rawUrl in urls.lines().map(String::trim).filter(String::isNotBlank)) {
			var connection: HttpURLConnection? = null
			try {
				val base = SyncEngine.privateUrl(rawUrl)
				connection = (URL(base + route).openConnection() as HttpURLConnection).apply {
					requestMethod = "POST"
					instanceFollowRedirects = false
					connectTimeout = 6_000
					readTimeout = readTimeoutMs
					doOutput = true
					setRequestProperty("Authorization", "Bearer $token")
					setRequestProperty("Content-Type", "application/json")
					setFixedLengthStreamingMode(payload.size)
				}
				connection.outputStream.use { it.write(payload) }
				val code = connection.responseCode
				val stream = if (code in 200..299) connection.inputStream else connection.errorStream
				val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
				return code to text
			} catch (e: CancellationException) {
				throw e
			} catch (e: IllegalArgumentException) {
				throw e
			} catch (e: Exception) {
				failure = e
			} finally {
				connection?.disconnect()
			}
		}
		throw failure ?: IOException("No hay dirección de servidor configurada.")
	}

	private fun parseErrorCode(body: String): String? =
		runCatching {
			UnloadJson.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.content
		}.getOrNull()

	private fun parseErrorMessage(body: String, fallback: String): String =
		runCatching {
			UnloadJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content
				?.takeIf { it.isNotBlank() }
		}.getOrNull() ?: fallback

	private fun parseErrorAi(body: String): UnloadAiInfo? =
		runCatching {
			val aiElement = UnloadJson.parseToJsonElement(body).jsonObject["ai"] ?: return null
			UnloadJson.decodeFromJsonElement<UnloadAiInfo>(aiElement)
		}.getOrNull()

	suspend fun sync(
		urls: String,
		token: String,
		store: UnloadStore,
		context: Context? = null,
		nowMs: Long = System.currentTimeMillis(),
	): UnloadSyncResult<UnloadSyncResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		var prepared: PreparedUnloadSync? = null
		try {
			prepared = store.prepareOutboxSync(nowMs)
			val body = UnloadJson.encodeToString(prepared.request)
			val (status, responseText) = postJson(urls, token, "/api/sync/unload", body)
			if (status == 401) {
				store.markOutboxRetryableError(prepared.operationIds, "Dispositivo desvinculado (401)", nowMs)
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status !in 200..299) {
				val message = parseErrorMessage(responseText, "El servidor respondió $status al sincronizar Mind Unload.")
				if (status >= 500 || status == 408 || status == 429) {
					store.markOutboxRetryableError(prepared.operationIds, message, nowMs)
					context?.let { SyncEngine.enqueuePendingSync(it) }
				}
				return@withContext UnloadSyncResult.Error(message, status)
			}
			val response = UnloadJson.decodeFromString<UnloadSyncResponse>(responseText)
			store.applyRemoteSync(response, prepared.sentSessionIds, prepared.sentThoughtIds, nowMs)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			val message = SyncEngine.explain(e) ?: "Sin conexión con el servidor."
			prepared?.let {
				try {
					store.markOutboxRetryableError(it.operationIds, message, nowMs)
				} catch (_: Exception) {
					// Preserve original network error.
				}
			}
			context?.let { SyncEngine.enqueuePendingSync(it) }
			UnloadSyncResult.Error(message)
		}
	}

	suspend fun captureQuick(
		urls: String,
		token: String,
		request: UnloadCaptureRequest,
		store: UnloadStore? = null,
		context: Context? = null,
		nowMs: Long = System.currentTimeMillis(),
	): UnloadSyncResult<UnloadCaptureResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		try {
			store?.markCaptureInFlight(request.operationId, nowMs)
			val body = UnloadJson.encodeToString(request)
			val (status, responseText) = postJson(urls, token, "/api/sync/unload/captures", body)
			if (status == 401) {
				store?.markOutboxRetryableError(listOf(request.operationId), "Dispositivo desvinculado (401)", nowMs)
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status !in 200..299) {
				val message = parseErrorMessage(responseText, "No se pudo enviar la captura ($status).")
				if (status >= 500 || status == 408 || status == 429) {
					store?.markOutboxRetryableError(listOf(request.operationId), message, nowMs)
					context?.let { SyncEngine.enqueuePendingSync(it) }
				}
				return@withContext UnloadSyncResult.Error(message, status)
			}
			val response = UnloadJson.decodeFromString<UnloadCaptureResponse>(responseText)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			val message = SyncEngine.explain(e) ?: "Sin conexión con el servidor."
			store?.let {
				try {
					it.markOutboxRetryableError(listOf(request.operationId), message, nowMs)
				} catch (_: Exception) {
					// Preserve original network error.
				}
			}
			context?.let { SyncEngine.enqueuePendingSync(it) }
			UnloadSyncResult.Error(message)
		}
	}

	suspend fun organize(
		urls: String,
		token: String,
		sessionId: String,
		prompt: String? = null,
	): UnloadSyncResult<UnloadOrganizeResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		try {
			val body = UnloadJson.encodeToString(UnloadOrganizeRequest(prompt = prompt?.trim()?.takeIf { it.isNotEmpty() }))
			val (status, responseText) = postJson(
				urls,
				token,
				"/api/sync/unload/sessions/$sessionId/organize",
				body,
				readTimeoutMs = 60_000,
			)
			if (status == 401) {
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status == 503 && parseErrorCode(responseText) == "ai_unavailable") {
				return@withContext UnloadSyncResult.AiUnavailable(
					message = parseErrorMessage(
						responseText,
						"La IA del servidor no está configurada o está desactivada.",
					),
					ai = parseErrorAi(responseText),
				)
			}
			if (status !in 200..299) {
				return@withContext UnloadSyncResult.Error(
					parseErrorMessage(responseText, "No se pudo organizar con IA ($status)."),
					status,
				)
			}
			val response = UnloadJson.decodeFromString<UnloadOrganizeResponse>(responseText)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			UnloadSyncResult.Error(SyncEngine.explain(e) ?: "Sin conexión con el servidor.")
		}
	}

	suspend fun applyProposal(
		urls: String,
		token: String,
		proposalId: String,
		request: UnloadApplyProposalRequest,
	): UnloadSyncResult<UnloadApplyProposalResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		try {
			val body = UnloadJson.encodeToString(request)
			val (status, responseText) = postJson(
				urls,
				token,
				"/api/sync/unload/proposals/$proposalId/apply",
				body,
			)
			if (status == 401) {
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status !in 200..299) {
				return@withContext UnloadSyncResult.Error(
					parseErrorMessage(responseText, "No se pudo aplicar la propuesta ($status)."),
					status,
				)
			}
			val response = UnloadJson.decodeFromString<UnloadApplyProposalResponse>(responseText)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			UnloadSyncResult.Error(SyncEngine.explain(e) ?: "Sin conexión con el servidor.")
		}
	}
}
