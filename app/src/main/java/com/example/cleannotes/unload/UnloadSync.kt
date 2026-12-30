package com.example.cleannotes.unload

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
	): UnloadSyncResult<UnloadSyncResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		try {
			val request = store.pendingChanges()
			val sentSessionIds = request.sessions.map { it.id }.toSet()
			val sentThoughtIds = request.thoughts.map { it.id }.toSet()
			val body = UnloadJson.encodeToString(request)
			val (status, responseText) = postJson(urls, token, "/api/sync/unload", body)
			if (status == 401) {
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status !in 200..299) {
				return@withContext UnloadSyncResult.Error(
					parseErrorMessage(responseText, "El servidor respondió $status al sincronizar Mind Unload."),
					status,
				)
			}
			val response = UnloadJson.decodeFromString<UnloadSyncResponse>(responseText)
			store.applyRemoteSync(response, sentSessionIds, sentThoughtIds)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			UnloadSyncResult.Error(SyncEngine.explain(e) ?: "Sin conexión con el servidor.")
		}
	}

	suspend fun captureQuick(
		urls: String,
		token: String,
		request: UnloadCaptureRequest,
	): UnloadSyncResult<UnloadCaptureResponse> = withContext(Dispatchers.IO) {
		if (urls.isBlank() || token.isBlank()) return@withContext UnloadSyncResult.NotLinked()
		try {
			val body = UnloadJson.encodeToString(request)
			val (status, responseText) = postJson(urls, token, "/api/sync/unload/captures", body)
			if (status == 401) {
				return@withContext UnloadSyncResult.Error(
					"Dispositivo desvinculado. Vuelve a vincularlo en Ajustes.",
					status,
				)
			}
			if (status !in 200..299) {
				return@withContext UnloadSyncResult.Error(
					parseErrorMessage(responseText, "No se pudo enviar la captura ($status)."),
					status,
				)
			}
			val response = UnloadJson.decodeFromString<UnloadCaptureResponse>(responseText)
			UnloadSyncResult.Success(response)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			UnloadSyncResult.Error(SyncEngine.explain(e) ?: "Sin conexión con el servidor.")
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
