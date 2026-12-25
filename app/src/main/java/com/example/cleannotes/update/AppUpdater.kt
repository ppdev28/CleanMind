package com.example.cleannotes.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import com.example.cleannotes.model.blocks.BlockText
import com.example.cleannotes.model.blocks.MarkdownBlocks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** A published version that is newer than the installed one. */
@Serializable
data class AppRelease(val version: String, val notes: String, val url: String, val size: Long, val sha256: String)

enum class UpdateStep { IDLE, CHECKING, DOWNLOADING, READY }

data class UpdateState(
	val installed: String,
	val release: AppRelease? = null,
	val step: UpdateStep = UpdateStep.IDLE,
	/** From 0 to 1 while downloading. */
	val progress: Float = 0f,
	/** When the releases were last read, or 0. */
	val checkedAt: Long = 0,
	val error: String? = null,
	/** The version whose card was closed on Inicio. */
	val dismissed: String? = null,
)

/** Where the versions are published, and the only place an APK is accepted from. */
internal data class UpdateSource(val latest: String, val downloads: String)

private val GitHub = UpdateSource(
	"https://api.github.com/repos/ppdev28/CleanMind/releases/latest",
	"https://github.com/ppdev28/CleanMind/releases/download/",
)

/** Finds, downloads and checks new versions. Android installs them, and only over the same signature. */
@Singleton
class AppUpdater internal constructor(
	private val context: Context,
	private val source: UpdateSource,
	private val scope: CoroutineScope,
) {
	@Inject
	constructor(@ApplicationContext context: Context) :
		this(context, GitHub, CoroutineScope(SupervisorJob() + Dispatchers.IO))

	@Suppress("DEPRECATION")
	private val installed: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
	private val prefs = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
	private val json = Json { ignoreUnknownKeys = true }
	private val client by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.MINUTES).build() }
	private var job: Job? = null
	private var triedAt = 0L

	private val _state = MutableStateFlow(
		UpdateState(
			installed.versionName.orEmpty(),
			prefs.getString("release", null)
				?.let { runCatching { json.decodeFromString<AppRelease>(it) }.getOrNull() }
				?.takeIf { isNewer(it.version, installed.versionName.orEmpty()) },
			checkedAt = prefs.getLong("checkedAt", 0),
			dismissed = prefs.getString("dismissed", null),
		)
	)
	val state = _state.asStateFlow()

	/** Quiet, and at most twice a day: a failure only matters to someone who asked. */
	fun checkIfDue(now: Long = System.currentTimeMillis()) {
		if (now - _state.value.checkedAt in 0 until CHECK_EVERY || now - triedAt in 0 until RETRY_AFTER) return
		check(quiet = true)
	}

	fun check(quiet: Boolean = false) {
		if (job?.isActive == true) return
		triedAt = System.currentTimeMillis()
		_state.update { it.copy(step = UpdateStep.CHECKING, error = null) }
		job = scope.launch {
			val result = attempt { latest() }
			result.onSuccess { found ->
				val release = found?.takeIf { isNewer(it.version, installed.versionName.orEmpty()) }
				if (release == null) directory().deleteRecursively()
				remember(release)
				_state.update { it.copy(step = UpdateStep.IDLE) }
			}.onFailure { e ->
				_state.update { it.copy(step = UpdateStep.IDLE, error = if (quiet) null else message(e)) }
			}
		}
	}

	private fun remember(release: AppRelease?) {
		prefs.edit {
			putLong("checkedAt", triedAt)
			if (release == null) remove("release") else putString("release", json.encodeToString(release))
		}
		_state.update { it.copy(release = release, checkedAt = triedAt) }
	}

	/** The one found may be hours old: another could have been published, or this one replaced. */
	private suspend fun refreshed(known: AppRelease): AppRelease {
		val now = attempt { latest() }.getOrNull()?.takeIf { it != known && !isNewer(known.version, it.version) } ?: return known
		remember(now)
		return now
	}

	/** Hides the card of this version on Inicio; the menu and Ajustes still offer it. */
	fun dismissCard() {
		val version = _state.value.release?.version ?: return
		prefs.edit { putString("dismissed", version) }
		_state.update { it.copy(dismissed = version) }
	}

	fun download() {
		val release = _state.value.release ?: return
		if (job?.isActive == true) return
		_state.update { it.copy(step = UpdateStep.DOWNLOADING, progress = 0f, error = null) }
		job = scope.launch {
			attempt { fetch(refreshed(release)) }
				.onSuccess { _state.update { it.copy(step = UpdateStep.READY) } }
				.onFailure { e -> _state.update { it.copy(step = UpdateStep.IDLE, error = message(e)) } }
		}
	}

	fun cancel() {
		if (_state.value.step != UpdateStep.DOWNLOADING) return
		job?.cancel()
		job = null
		_state.update { it.copy(step = UpdateStep.IDLE, progress = 0f) }
	}

	/** Hands the checked file to Android's installer, which asks for confirmation. */
	fun install(from: Context) {
		val file = _state.value.release?.let(::file)?.takeIf { it.exists() }
		if (file == null) {
			// Android may empty the cache while the update waits.
			_state.update { it.copy(step = UpdateStep.IDLE, error = "La descarga ya no está en el móvil. Vuelve a descargarla.") }
			return
		}
		val uri = FileProvider.getUriForFile(context, "${context.packageName}.images", file)
		try {
			from.startActivity(
				Intent(Intent.ACTION_VIEW)
					.setDataAndType(uri, "application/vnd.android.package-archive")
					.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			)
		} catch (_: ActivityNotFoundException) {
			_state.update { it.copy(error = "Este móvil no permite instalar aplicaciones descargadas.") }
		}
	}

	private suspend fun <T> attempt(action: suspend () -> T): Result<T> = try {
		Result.success(action())
	} catch (e: CancellationException) {
		throw e
	} catch (e: Exception) {
		Result.failure(e)
	}

	private fun message(e: Throwable) =
		(e as? UpdateException)?.message ?: "No se pudo conectar con GitHub. Comprueba la conexión y vuelve a intentarlo."

	private fun request(url: String) = Request.Builder().url(url).header("User-Agent", "CleanMind-Android").build()

	private fun latest(): AppRelease? {
		client.newCall(request(source.latest)).execute().use { response ->
			if (response.code == 404) return null
			if (!response.isSuccessful) throw UpdateException("GitHub no responde ahora (${response.code}). Vuelve a intentarlo más tarde.")
			val text = response.body.source().let {
				it.request(MAX_ANSWER)
				if (it.buffer.size >= MAX_ANSWER) throw UpdateException("La respuesta de GitHub no es válida.")
				it.readUtf8()
			}
			return runCatching { json.decodeFromString<GitHubRelease>(text) }
				.getOrElse { throw UpdateException("La respuesta de GitHub no es válida.") }
				.toRelease(source.downloads)
		}
	}

	private fun directory() = File(context.cacheDir, "updates").apply { mkdirs() }

	private fun file(release: AppRelease) = File(directory(), "CleanMind-${release.version}.apk")

	private suspend fun fetch(release: AppRelease) {
		val target = file(release)
		if (target.exists() && digest(target) == release.sha256) return verify(target)
		directory().listFiles()?.forEach { it.delete() }
		val temporary = File(directory(), "download.tmp")
		try {
			client.newCall(request(release.url)).execute().use { response ->
				if (!response.isSuccessful) throw UpdateException("No se pudo descargar la actualización (${response.code}).")
				response.body.byteStream().use { input ->
					temporary.outputStream().use { output ->
						val buffer = ByteArray(64 * 1024)
						var total = 0L
						while (true) {
							kotlinx.coroutines.currentCoroutineContext().ensureActive()
							val count = input.read(buffer)
							if (count < 0) break
							total += count
							if (total > release.size) throw UpdateException(DAMAGED)
							output.write(buffer, 0, count)
							_state.update {
								if (it.step == UpdateStep.DOWNLOADING) it.copy(progress = total.toFloat() / release.size) else it
							}
						}
					}
				}
			}
			if (temporary.length() != release.size || digest(temporary) != release.sha256) throw UpdateException(DAMAGED)
			verify(temporary)
			if (!temporary.renameTo(target)) throw UpdateException("No se pudo guardar la descarga en el móvil.")
		} finally {
			temporary.delete()
		}
	}

	/** Android checks the signature; this only avoids starting an installation that cannot end well. */
	private fun verify(apk: File) {
		val info = context.packageManager.getPackageArchiveInfo(apk.path, 0)
		if (info == null || info.packageName != context.packageName ||
			PackageInfoCompat.getLongVersionCode(info) <= PackageInfoCompat.getLongVersionCode(installed)
		) throw UpdateException("El archivo publicado no es una versión más nueva de esta app.")
	}

	private fun digest(file: File): String {
		val hash = MessageDigest.getInstance("SHA-256")
		file.inputStream().use { input ->
			val buffer = ByteArray(64 * 1024)
			while (true) {
				val count = input.read(buffer)
				if (count < 0) break
				hash.update(buffer, 0, count)
			}
		}
		return hash.digest().joinToString("") { "%02x".format(it) }
	}

	private companion object {
		const val CHECK_EVERY = 12 * 60 * 60 * 1000L
		const val RETRY_AFTER = 15 * 60 * 1000L
		const val MAX_ANSWER = 1024 * 1024L
		const val DAMAGED = "La descarga ha llegado dañada. Vuelve a intentarlo."
	}
}

private class UpdateException(message: String) : IOException(message)

@Serializable
internal data class GitHubRelease(
	@SerialName("tag_name") val tag: String,
	val body: String? = null,
	val assets: List<Asset> = emptyList(),
) {
	@Serializable
	data class Asset(
		val name: String,
		val size: Long,
		val digest: String? = null,
		@SerialName("browser_download_url") val url: String,
	)

	/** Null when there is no APK that can be checked before installing it. */
	fun toRelease(downloads: String): AppRelease? {
		val version = tag.removePrefix("v")
		if (!version.matches(Regex("\\d+(\\.\\d+){0,3}"))) return null
		val apk = assets.firstOrNull { it.name.endsWith(".apk") && it.url.startsWith(downloads) } ?: return null
		val sha256 = apk.digest?.removePrefix("sha256:")?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return null
		if (apk.size !in 1..200L * 1024 * 1024) return null
		return AppRelease(version, releaseNotes(body.orEmpty(), version), apk.url, apk.size, sha256)
	}
}

/** Readable text, without the title that only repeats the version. */
internal fun releaseNotes(markdown: String, version: String): String =
	BlockText.plain(MarkdownBlocks.parse(markdown.take(8_000)).let { blocks ->
		if (blocks.firstOrNull()?.let { it.type.heading && version in it.text } == true) blocks.drop(1) else blocks
	}).trim()

internal fun isNewer(candidate: String, installed: String): Boolean {
	fun parts(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
	val new = parts(candidate)
	val old = parts(installed)
	for (index in 0 until maxOf(new.size, old.size)) {
		val difference = new.getOrElse(index) { 0 } - old.getOrElse(index) { 0 }
		if (difference != 0) return difference > 0
	}
	return false
}
