package com.example.cleannotes.sync

import android.app.Activity
import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.util.Base64
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import com.example.cleannotes.data.reminders.ReminderScheduler
import com.example.cleannotes.data.source.FolderEntity
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.WebPdfReference
import com.example.cleannotes.model.folderNameKey
import com.example.cleannotes.unload.UnloadStore
import com.example.cleannotes.unload.UnloadSync
import com.example.cleannotes.workspace.WorkspaceStore
import com.example.cleannotes.workspace.exchange
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncDatabaseEntry {
    fun database(): NoteDatabase

    fun workspace(): WorkspaceStore

    fun unload(): UnloadStore
}

internal class WebPdfDownloadException(val reason: Reason) : IOException() {
    enum class Reason { NOT_LINKED, UNAVAILABLE, CONNECTION }
}

/** What became of the files sent to the document library of the web. */
data class DocumentUpload(
    val added: Int = 0,
    val reused: Int = 0,
    /** Each file that could not be sent, with the reason. */
    val failed: List<String> = emptyList(),
) {
    val message: String
        get() =
            listOfNotNull(
                added.takeIf { it > 0 }?.let {
                    if (it == 1) "1 archivo subido a Archivos" else "$it archivos subidos a Archivos"
                },
                reused.takeIf { it > 0 }?.let {
                    if (it == 1) "1 ya estaba en Archivos" else "$it ya estaban en Archivos"
                },
                failed.takeIf { it.isNotEmpty() }?.let {
                    if (it.size == 1) "No se pudo subir ${it[0]}"
                    else "No se pudieron subir ${it.size} archivos: ${it.joinToString("; ")}"
                },
            ).joinToString(" · ").ifEmpty { "No se ha subido ningún archivo" }
}

/** Where synchronisation stands, as the top bar shows it. */
enum class SyncPhase { UNLINKED, IDLE, SYNCING, SYNCED, ATTENTION, OFFLINE }

object SyncEngine {
    private const val LEGACY_JOB_ID = 8606
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val tokenMigrationLock = Any()
    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    private val defaultTokenStore: SyncTokenStore by lazy {
        if (isRobolectric) InMemorySyncTokenStore() else KeystoreSyncTokenStore()
    }
    @Volatile internal var tokenStore: SyncTokenStore = defaultTokenStore

    internal fun resetTokenStore() {
        tokenStore = defaultTokenStore
    }

    @Volatile var editing = false
    @Volatile private var editingEpoch = 0L
    @Volatile private var started = 0
    val status = MutableStateFlow("Sin vincular")

    /** The same state as [status], typed for the indicator next to Settings. */
    val phase = MutableStateFlow(SyncPhase.UNLINKED)

    internal fun report(next: SyncPhase, message: String) {
        phase.value = next
        status.value = message
    }

    fun protectEditor(active: Boolean) {
        if (editing != active) {
            editingEpoch++
            editing = active
        }
    }

    private fun stateFile(context: Context) =
        AtomicFile(File(context.noBackupFilesDir, "cleanmind-sync.json"))

    private fun read(context: Context): JSONObject =
        try {
            JSONObject(
                stateFile(context).openRead().use { it.readBytes().toString(Charsets.UTF_8) }
            )
        } catch (_: java.io.FileNotFoundException) {
            JSONObject()
        }

    private fun write(context: Context, state: JSONObject) {
        // Bearer token must never be persisted in plaintext inside cleanmind-sync.json.
        state.remove("token")
        val file = stateFile(context)
        file.baseFile.parentFile?.mkdirs()
        val out = file.startWrite()
        try {
            out.write(state.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    /**
     * Reads the Bearer token from [tokenStore]. Lazily migrates a legacy plaintext `"token"` from
     * `cleanmind-sync.json` into [tokenStore], verifies read-back, and strips it from JSON.
     */
    private fun readToken(context: Context, cachedState: JSONObject? = null): String =
        synchronized(tokenMigrationLock) {
            val stored = runCatching { tokenStore.read(context) }.getOrNull()?.trim().orEmpty()
            if (stored.isNotEmpty()) {
                val state = cachedState ?: read(context)
                if (state.has("token")) {
                    state.remove("token")
                    runCatching { write(context, state) }
                }
                return stored
            }
            val state = cachedState ?: read(context)
            val legacy = state.optionalString("token") ?: return ""
            tokenStore.write(context, legacy)
            val verified = tokenStore.read(context)
            check(verified == legacy) { "No se pudo verificar el token cifrado en Keystore." }
            state.remove("token")
            write(context, state)
            legacy
        }

    private fun entry(context: Context) =
        EntryPointAccessors.fromApplication(context.applicationContext, SyncDatabaseEntry::class.java)

    /** The web's id of each note on this device, which boards use to link notes. */
    fun noteIdentities(context: Context): Map<Int, Int> =
        runCatching {
            val bindings = read(context).optJSONObject("bindings") ?: return emptyMap()
            buildMap {
                for (id in bindings.keys()) {
                    val b = bindings.getJSONObject(id)
                    if (b.optInt("serverId") > 0 && !b.optBoolean("deleted")) put(id.toInt(), b.getInt("serverId"))
                }
            }
        }.getOrDefault(emptyMap())

    private fun JSONObject.optionalString(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

    fun configured(context: Context) =
        runCatching { readToken(context).isNotEmpty() }.getOrDefault(false)

    fun configuredUrls(context: Context): String =
        runCatching { read(context).optString("urls") }.getOrDefault("")

    fun configuredDeviceId(context: Context): String? =
        runCatching { read(context).optionalString("deviceId") }.getOrNull()

    /** Returns `(urls, token)` when this device is linked, or null otherwise. */
    internal fun linkedConfig(context: Context): Pair<String, String>? =
        runCatching {
            val state = read(context)
            val urls = state.optString("urls").trim()
            val token = readToken(context, state)
            if (urls.isNotEmpty() && token.isNotEmpty()) urls to token else null
        }.getOrNull()

    @OptIn(FlowPreview::class)
    internal fun observeUnloadEdits(
        context: Context,
        store: UnloadStore,
        coroutineScope: CoroutineScope = scope,
        debounceMs: Long = 2_000L,
        trigger: suspend (Context) -> Unit = { run(it) },
    ): Job =
        coroutineScope.launch {
            store.edits.debounce(debounceMs).collect {
                if (configured(context)) {
                    runCatching { trigger(context) }
                        .onFailure { if (it is CancellationException) throw it }
                }
            }
        }

    fun install(app: Application) {
        if (configured(app)) report(SyncPhase.IDLE, "Vinculado. Pendiente de sincronizar.")
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(a: Activity) {
                    started++
                }

                override fun onActivityStopped(a: Activity) {
                    started = (started - 1).coerceAtLeast(0)
                }

                override fun onActivityCreated(a: Activity, b: Bundle?) {}

                override fun onActivityResumed(a: Activity) {}

                override fun onActivityPaused(a: Activity) {}

                override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}

                override fun onActivityDestroyed(a: Activity) {}
            }
        )
        scope.launch {
            while (isActive) {
                delay(20_000)
                if (started > 0 && !editing) run(app)
            }
        }
        // A board or a sheet reaches the web shortly after the last change.
        @OptIn(FlowPreview::class)
        scope.launch {
            entry(app).workspace().edits.debounce(2_000).collect { run(app) }
        }
        // Mind Unload thoughts reach the web shortly after the last local edit.
        observeUnloadEdits(app, entry(app).unload(), scope)
        // Cancel legacy JobScheduler periodic job from v1.11.0 to avoid duplicate background sync.
        runCatching {
            (app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler)?.cancel(LEGACY_JOB_ID)
        }
        schedulePeriodicSync(app)
    }

    internal fun schedulePeriodicSync(context: Context) {
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        val request =
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS,
                )
                .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                SyncWorker.PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }

    /** Enqueues a connected one-time sync worker when local outbox changes are pending. */
    fun enqueuePendingSync(context: Context) {
        if (!configured(context)) return
        val constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
        val request =
            OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS,
                )
                .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                SyncWorker.OUTBOX_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }

    fun request(context: Context) {
        scope.launch { run(context.applicationContext) }
    }

    internal suspend fun pairNow(
        context: Context,
        urls: String,
        code: String,
        onPaired: suspend () -> Unit = { entry(context).workspace().serverChanged() },
    ): Boolean =
        mutex.withLock {
            try {
                report(SyncPhase.SYNCING, "Vinculando…")
                val result =
                    JSONObject(
                        request(
                                urls,
                                "/api/sync/pair",
                                "POST",
                                "",
                                JSONObject()
                                    .put("code", code.trim())
                                    .put("name", android.os.Build.MODEL)
                                    .toString()
                                    .toByteArray(),
                            )
                            .toString(Charsets.UTF_8)
                    )
                val token = result.getString("token").trim()
                require(token.isNotEmpty()) { "El servidor no devolvió un token válido." }
                tokenStore.write(context, token)
                check(tokenStore.read(context) == token) {
                    "No se pudo guardar el token de forma segura."
                }
                val nextState =
                    JSONObject()
                        .put("urls", urls.trim())
                        .put("bindings", JSONObject())
                        .put("uploaded", JSONObject())
                result.optionalString("deviceId")?.let { nextState.put("deviceId", it) }
                write(context, nextState)
                onPaired()
                report(SyncPhase.SYNCING, "Vinculado. Sincronizando…")
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                report(
                    if (configured(context)) SyncPhase.OFFLINE else SyncPhase.UNLINKED,
                    explain(e) ?: "No se pudo vincular",
                )
                false
            }
        }

    fun pair(context: Context, urls: String, code: String) {
        scope.launch {
            pairNow(context, urls, code)
            run(context)
        }
    }

    internal suspend fun disconnectNow(
        context: Context,
        onDisconnected: suspend () -> Unit = { entry(context).workspace().serverChanged() },
    ) {
        mutex.withLock {
            runCatching { tokenStore.delete(context) }
            stateFile(context).delete()
            onDisconnected()
            report(SyncPhase.UNLINKED, "Sin vincular. Las notas locales se conservan.")
        }
    }

    fun disconnect(context: Context) {
        scope.launch { disconnectNow(context) }
    }

    fun hash(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    fun fingerprint(n: NoteEntity, folder: String) =
        hash(JSONArray().put(n.title).put(n.content).put(n.isReminder).put(folder).toString())

    fun privateUrl(value: String): String {
        val uri = URI(value.trim())
        require(
            (uri.scheme.equals("http", ignoreCase = true) ||
                uri.scheme.equals("https", ignoreCase = true)) &&
                uri.host != null &&
                uri.rawUserInfo == null &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                uri.rawPath in listOf("", "/") &&
                !uri.rawAuthority.endsWith(':') &&
                (uri.port == -1 || uri.port in 1..65535)
        ) {
            "Introduce la dirección del servidor, sin ruta ni credenciales."
        }
        val addresses = InetAddress.getAllByName(uri.host)
        require(
            addresses.isNotEmpty() &&
                addresses.all { address ->
                    val b = address.address
                    address.isSiteLocalAddress ||
                        address.isLoopbackAddress ||
                        (b.size == 4 &&
                            (b[0].toInt() and 255) == 100 &&
                            (b[1].toInt() and 255) in 64..127) ||
                        (b.size == 16 && (b[0].toInt() and 254) == 252)
                }
        ) {
            "Usa una dirección privada de LAN o Tailscale."
        }
        return uri.toString().removeSuffix("/")
    }

    private fun request(
        urls: String,
        route: String,
        method: String,
        token: String,
        body: ByteArray? = null,
        binary: Boolean = false,
    ): ByteArray = requestWithResponse(urls, route, method, token, body, binary) { connection ->
        connection.inputStream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val bytes = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(bytes)
                if (count < 0) break
                total += count
                require(total <= 32 * 1024 * 1024) { "Respuesta demasiado grande" }
                output.write(bytes, 0, count)
            }
            output.toByteArray()
        }
    }

    /** [reason] is the web's own explanation, when it gave one. */
    internal class SyncHttpException(val status: Int, val reason: String? = null) :
        IOException("El servidor respondió $status. Se conservan las notas locales.")

    /** What to tell about [e]; the system words its connection errors in English. */
    internal fun explain(e: Exception): String? =
        when (e) {
            is java.net.SocketException,
            is java.net.SocketTimeoutException,
            is java.net.UnknownHostException,
            is java.io.EOFException ->
                "Sin conexión con la web. Se sincronizará cuando vuelva a responder."
            else -> e.message
        }

    private fun reasonOf(connection: HttpURLConnection): String? =
        runCatching {
            connection.errorStream?.bufferedReader()?.use { JSONObject(it.readText().take(4_000)).optString("error") }
        }.getOrNull()?.takeIf { it.isNotBlank() }

    /** A request to the linked web that answers with JSON; null when there is no link. */
    internal suspend fun linkedRequest(
        context: Context,
        route: String,
        method: String = "GET",
        body: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        val state = read(context)
        val token = readToken(context, state).ifBlank { return@withContext null }
        request(state.optString("urls"), route, method, token, body?.toByteArray()).decodeToString()
    }

    /** Saves a file of the document library in [target]; false when there is no link. */
    internal suspend fun downloadDocument(context: Context, id: String, target: File): Boolean =
        withContext(Dispatchers.IO) {
            val state = read(context)
            val token = readToken(context, state).ifBlank { return@withContext false }
            val coroutine = currentCoroutineContext()
            requestWithResponse(state.optString("urls"), "/api/sync/documents/$id/file", "GET", token) { response ->
                val size = response.getHeaderField("Content-Length")?.toLongOrNull()
                response.inputStream.use { input -> target.outputStream().use { copyLimited(input, it, size, coroutine) } }
            }
            true
        }

    private fun copyLimited(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        size: Long?,
        coroutine: kotlin.coroutines.CoroutineContext,
    ) {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            coroutine.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_DOCUMENT) throw IOException("El archivo supera el límite de 64 MB")
            output.write(buffer, 0, count)
        }
        if (total == 0L || (size != null && total != size)) throw IOException("Descarga incompleta")
    }

    /** A body read from a stream, opened anew for each address that is tried. */
    private class Upload(val size: Long, val open: () -> java.io.InputStream)

    private fun <T> requestWithResponse(
        urls: String,
        route: String,
        method: String,
        token: String,
        body: ByteArray? = null,
        binary: Boolean = false,
        headers: Map<String, String> = emptyMap(),
        upload: Upload? = null,
        readResponse: (HttpURLConnection) -> T,
    ): T {
        var failure: Exception? = null
        for (url in urls.lines().map(String::trim).filter(String::isNotBlank)) {
            var connection: HttpURLConnection? = null
            try {
                connection =
                    java.net.URL(privateUrl(url) + route).openConnection() as HttpURLConnection
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 6000
                connection.readTimeout = 15000
                if (token.isNotBlank())
                    connection.setRequestProperty("Authorization", "Bearer $token")
                headers.forEach(connection::setRequestProperty)
                if (upload != null) {
                    // The server stores and checks the whole file before it answers.
                    connection.readTimeout = 60000
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/octet-stream")
                    connection.setFixedLengthStreamingMode(upload.size)
                    upload.open().use { input -> connection.outputStream.use { input.copyTo(it) } }
                }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty(
                        "Content-Type",
                        if (binary) "application/octet-stream" else "application/json",
                    )
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                if (code == 401)
                    throw IllegalArgumentException(
                        "Código inválido o dispositivo desvinculado. Vuelve a vincularlo desde Ajustes."
                    )
                if (code !in 200..299) throw SyncHttpException(code, reasonOf(connection))
                return readResponse(connection)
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
        throw failure ?: java.io.IOException("Configura la dirección de tu servidor.")
    }

    private const val MAX_DOCUMENT = 64L * 1024 * 1024

    /** Sends [files] to the document library of the linked web, one after the other. */
    suspend fun uploadDocuments(context: Context, files: List<Uri>): DocumentUpload =
        withContext(Dispatchers.IO) {
            val state = read(context)
            val token = readToken(context, state)
            val urls = state.optString("urls")
            if (token.isBlank() || urls.isBlank())
                return@withContext DocumentUpload(
                    failed = listOf("los archivos: vincula el móvil con la web en Ajustes")
                )
            var result = DocumentUpload()
            for (uri in files) {
                ensureActive()
                val (name, size) = describe(context, uri)
                val failure =
                    try {
                        val existing = sendDocument(context, urls, token, uri, name, size)
                        result =
                            if (existing) result.copy(reused = result.reused + 1)
                            else result.copy(added = result.added + 1)
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SyncHttpException) {
                        when (e.status) {
                            413 -> "supera el límite de 64 MB"
                            415 -> "formato no compatible"
                            403 -> "la web no admite subidas desde el móvil; actualízala"
                            else -> "el servidor respondió ${e.status}"
                        }
                    } catch (e: IllegalArgumentException) {
                        e.message ?: "archivo no válido"
                    } catch (_: Exception) {
                        "sin conexión con la web"
                    }
                if (failure != null) result = result.copy(failed = result.failed + "$name ($failure)")
            }
            result
        }

    private fun describe(context: Context, uri: Uri): Pair<String, Long?> {
        var name: String? = null
        var size: Long? = null
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0)
                        if (!cursor.isNull(1)) size = cursor.getLong(1)
                    }
                }
        }
        return (name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "archivo") to size
    }

    /** True when the web already had the same file. */
    private fun sendDocument(
        context: Context,
        urls: String,
        token: String,
        uri: Uri,
        name: String,
        size: Long?,
    ): Boolean {
        val resolver = context.contentResolver
        fun open() = resolver.openInputStream(uri) ?: throw IOException("No se pudo leer el archivo")
        require(size == null || size in 1..MAX_DOCUMENT) {
            if (size == 0L) "está vacío" else "supera el límite de 64 MB"
        }
        // Without a known size the file is read first, so the request can say how long it is.
        val upload =
            if (size != null) Upload(size, ::open)
            else {
                val bytes =
                    open().use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= MAX_DOCUMENT) { "supera el límite de 64 MB" }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                require(bytes.isNotEmpty()) { "está vacío" }
                Upload(bytes.size.toLong()) { bytes.inputStream() }
            }
        val encoded = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        return requestWithResponse(
            urls,
            "/api/sync/documents",
            "POST",
            token,
            headers = mapOf("X-File-Name" to encoded),
            upload = upload,
        ) { response ->
            JSONObject(response.inputStream.bufferedReader().use { it.readText() }).optBoolean("existing")
        }
    }

    internal suspend fun downloadReferencedPdf(context: Context, reference: WebPdfReference, target: File) {
        val state = read(context)
        val token = readToken(context, state)
        val urls = state.optString("urls")
        val coroutine = currentCoroutineContext()
        if (token.isBlank() || urls.isBlank())
            throw WebPdfDownloadException(WebPdfDownloadException.Reason.NOT_LINKED)
        try {
            requestWithResponse(urls, "/api/sync/documents/${reference.id}/file", "GET", token) { response ->
                val size = response.getHeaderField("Content-Length")?.toLongOrNull()
                val maxSize = 64L * 1024 * 1024
                if (response.responseCode != 200 ||
                    !response.contentType.orEmpty().substringBefore(';').trim().equals("application/pdf", true) ||
                    (size != null && size !in 1..maxSize)
                ) throw WebPdfDownloadException(WebPdfDownloadException.Reason.UNAVAILABLE)
                response.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            coroutine.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > maxSize)
                                throw WebPdfDownloadException(WebPdfDownloadException.Reason.UNAVAILABLE)
                            output.write(buffer, 0, count)
                        }
                        if (total == 0L || (size != null && total != size))
                            throw IOException("Incomplete PDF")
                    }
                }
            }
        } catch (e: WebPdfDownloadException) {
            throw e
        } catch (e: SyncHttpException) {
            throw WebPdfDownloadException(
                if (e.status == 404 || e.status == 403)
                    WebPdfDownloadException.Reason.UNAVAILABLE else WebPdfDownloadException.Reason.CONNECTION,
            )
        } catch (_: IllegalArgumentException) {
            throw WebPdfDownloadException(WebPdfDownloadException.Reason.NOT_LINKED)
        } catch (_: IOException) {
            throw WebPdfDownloadException(WebPdfDownloadException.Reason.CONNECTION)
        }
    }

    private fun safeName(name: String) =
        name.isNotEmpty() &&
            name.length < 180 &&
            name != "." &&
            name != ".." &&
            name.none { it == '/' || it == '\\' || it.code < 32 }

    private fun assets(content: String): List<Pair<String, String>> {
        val d = NoteDocument.decode(content)
        return d.imageNames.distinct().map { "images" to it } + d.files.map { "files" to it.name }
    }

    private fun localAsset(context: Context, kind: String, name: String): File {
        require(safeName(name)) { "Nombre de adjunto inválido" }
        return File(
            File(context.filesDir, if (kind == "images") "note_images" else "note_files"),
            name,
        )
    }

    private fun route(kind: String, name: String) =
        "/api/sync/assets/$kind/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    fun remap(content: String, mapping: Map<Int, Int>): String {
        val end = content.indexOf('\n')
        if (
            end < 0 ||
                !content.startsWith("\u001e") ||
                !content
                    .substring(0, end)
                    .matches(Regex("\u001e(CleanMind|CleanNotes):document:[12]"))
        )
            return content
        return runCatching {
                val d = JSONObject(content.substring(end + 1))
                var changed = false
                fun marks(items: JSONArray?) {
                    if (items != null)
                        for (i in 0 until items.length()) {
                            val m = items.getJSONObject(i)
                            if (m.optString("kind") == "ref") {
                                val old = m.optInt("value")
                                val next = mapping[old] ?: 0
                                if (next != old) {
                                    m.put("value", next)
                                    changed = true
                                }
                            }
                        }
                }
                marks(d.optJSONArray("marks"))
                val blocks = d.optJSONArray("blocks")
                if (blocks != null)
                    for (i in 0 until blocks.length()) {
                        val c = blocks.getJSONObject(i).optJSONObject("content") ?: continue
                        marks(c.optJSONArray("marks"))
                        if (c.optString("type") == "note") {
                            val old = c.optInt("noteId")
                            val next = mapping[old] ?: 0
                            if (next != old) {
                                c.put("noteId", next)
                                changed = true
                            }
                        }
                    }
                if (changed) content.substring(0, end + 1) + d.toString() else content
            }
            .getOrDefault(content)
    }

    suspend fun run(context: Context) =
        mutex.withLock {
            if (editing) return@withLock
            try {
                val state = read(context)
                val token = readToken(context, state)
                if (token.isBlank()) return@withLock
                val urls = state.getString("urls")
                val bindings = state.optJSONObject("bindings") ?: JSONObject()
                val uploaded = state.optJSONObject("uploaded") ?: JSONObject()
                val database = entry(context).database()
                val dao = database.noteDao
                val snapshot =
                    database.withTransaction {
                        dao.observeNotes().first() to dao.observeFolders().first()
                    }
                val folders = snapshot.second.associate { it.id to it.name }
                val captured =
                    snapshot.first.associate {
                        it.id!! to fingerprint(it, folders[it.folderId].orEmpty())
                    }
                val changes = JSONArray()
                val ids = snapshot.first.map { it.id.toString() }.toSet()
                for (note in snapshot.first) {
                    val id = note.id.toString()
                    var b = bindings.optJSONObject(id)
                    val createdAt = NoteDocument.decode(note.content).createdAt ?: note.timestamp
                    if (
                        b == null ||
                            b.optBoolean("deleted") ||
                            (b.has("createdAt") && b.optLong("createdAt") != createdAt)
                    ) {
                        if (b != null && !b.optBoolean("deleted") && b.optInt("serverId") > 0)
                            changes.put(
                                JSONObject()
                                    .put("key", b.getString("key"))
                                    .put("localId", note.id)
                                    .put("serverId", b.getInt("serverId"))
                                    .put("baseRevision", b.getInt("revision"))
                                    .put("deleted", true)
                                    .put(
                                        "operationId",
                                        hash(
                                            b.getString("key") +
                                                b.getInt("revision") +
                                                "reused-delete"
                                        ),
                                    )
                            )
                        b = JSONObject().put("key", UUID.randomUUID().toString()).put("revision", 0)
                        bindings.put(id, b)
                    }
                    b.put("createdAt", createdAt)
                    val fingerprint = captured[note.id]!!
                    if (b.optString("fingerprint") != fingerprint) {
                        for ((kind, name) in assets(note.content)) {
                            val file = localAsset(context, kind, name)
                            if (!file.exists()) continue
                            require(file.length() <= 25 * 1024 * 1024) {
                                "Adjunto demasiado grande"
                            }
                            val bytes = file.readBytes()
                            val stamp = hash(Base64.encodeToString(bytes, Base64.NO_WRAP))
                            val assetKey = "$kind/$name"
                            if (uploaded.optString(assetKey) != stamp) {
                                request(urls, route(kind, name), "PUT", token, bytes, true)
                                uploaded.put(assetKey, stamp)
                            }
                        }
                        val payload =
                            JSONObject()
                                .put("title", note.title)
                                .put("content", note.content)
                                .put("isReminder", note.isReminder)
                                .put("folderName", folders[note.folderId].orEmpty())
                        changes.put(
                            JSONObject()
                                .put("key", b.getString("key"))
                                .put("localId", note.id)
                                .put("serverId", b.optInt("serverId", 0))
                                .put("baseRevision", b.optInt("revision", 0))
                                .put(
                                    "operationId",
                                    hash(b.getString("key") + b.optInt("revision") + fingerprint),
                                )
                                .put("note", payload)
                        )
                    }
                }
                for (id in bindings.keys().asSequence().toList()) {
                    val b = bindings.getJSONObject(id)
                    if (id !in ids && b.optInt("serverId") > 0 && !b.optBoolean("deleted")) {
                        changes.put(
                            JSONObject()
                                .put("key", b.getString("key"))
                                .put("localId", id.toInt())
                                .put("serverId", b.getInt("serverId"))
                                .put("baseRevision", b.getInt("revision"))
                                .put("deleted", true)
                                .put(
                                    "operationId",
                                    hash(b.getString("key") + b.getInt("revision") + "deleted"),
                                )
                        )
                    }
                }
                // Persist identity and retry keys before the request. A lost response must not
                // duplicate notes.
                state.put("bindings", bindings).put("uploaded", uploaded)
                write(context, state)
                val identities = JSONArray()
                for (id in ids) {
                    val b = bindings.getJSONObject(id)
                    if (b.optInt("serverId") > 0 && !b.optBoolean("deleted")) {
                        identities.put(
                            JSONObject()
                                .put("key", b.getString("key"))
                                .put("localId", id.toInt())
                                .put("serverId", b.getInt("serverId"))
                        )
                    }
                }
                report(SyncPhase.SYNCING, "Sincronizando…")
                val result =
                    JSONObject(
                        request(
                                urls,
                                "/api/sync/exchange",
                                "POST",
                                token,
                                JSONObject()
                                    .put("protocol", 1)
                                    .put("studyProtocol", 1)
                                    .put("changes", changes)
                                    .put("identities", identities)
                                    .toString()
                                    .toByteArray(),
                            )
                            .toString(Charsets.UTF_8)
                    )
                val acks = result.getJSONArray("acknowledgements")
                var conflicts = 0
                for (i in 0 until acks.length()) {
                    val ack = acks.getJSONObject(i)
                    if (ack.optBoolean("conflict") || ack.has("conflictId")) conflicts++
                    for (id in bindings.keys()) {
                        val b = bindings.getJSONObject(id)
                        if (b.optString("key") == ack.getString("key"))
                            b.put("serverId", ack.getInt("serverId"))
                    }
                }
                val remote = result.getJSONArray("notes")
                for (i in 0 until remote.length()) {
                    val n = remote.getJSONObject(i)
                    if (n.optBoolean("deleted")) continue
                    for ((kind, name) in assets(n.getString("content"))) {
                        val file = localAsset(context, kind, name)
                        if (!file.exists()) {
                            val bytes = request(urls, route(kind, name), "GET", token)
                            file.parentFile!!.mkdirs()
                            val atomic = AtomicFile(file)
                            val out = atomic.startWrite()
                            try {
                                out.write(bytes)
                                atomic.finishWrite(out)
                            } catch (e: Exception) {
                                atomic.failWrite(out)
                                throw e
                            }
                        }
                    }
                }
                if (editing) {
                    write(context, state)
                    report(SyncPhase.SYNCED, "Cambios enviados. Cierra el editor para recibir novedades.")
                    return@withLock
                }
                val epoch = editingEpoch
                val applied = mutableListOf<NoteEntity>()
                val deleted = mutableSetOf<Int>()
                database.withTransaction {
                    check(!editing && epoch == editingEpoch) {
                        "El editor está abierto. Se reintentará después."
                    }
                    val live = dao.observeNotes().first().associateBy { it.id!! }
                    val liveFolders = dao.observeFolders().first().associate { it.id to it.name }
                    val serverToLocal = mutableMapOf<Int, Int>()
                    for (id in bindings.keys()) {
                        val b = bindings.getJSONObject(id)
                        if (b.optInt("serverId") > 0)
                            serverToLocal[b.getInt("serverId")] = id.toInt()
                    }
                    // Allocate local IDs before translating references between notes.
                    for (i in 0 until remote.length()) {
                        val n = remote.getJSONObject(i)
                        val sid = n.getInt("id")
                        if (!n.optBoolean("deleted") && sid !in serverToLocal) {
                            val local =
                                dao.insertNote(
                                        NoteEntity(
                                            title = n.getString("title"),
                                            content = n.getString("content"),
                                            timestamp = n.getLong("timestamp"),
                                            isReminder = n.getBoolean("isReminder"),
                                        )
                                    )
                                    .toInt()
                            serverToLocal[sid] = local
                            bindings.put(
                                local.toString(),
                                JSONObject()
                                    .put("key", UUID.randomUUID().toString())
                                    .put("serverId", sid)
                                    .put("revision", 0),
                            )
                        }
                    }
                    for (i in 0 until remote.length()) {
                        val n = remote.getJSONObject(i)
                        val sid = n.getInt("id")
                        val local = serverToLocal[sid] ?: continue
                        val old = live[local]
                        val b = bindings.getJSONObject(local.toString())
                        if (
                            old != null &&
                                fingerprint(old, liveFolders[old.folderId].orEmpty()) !=
                                    captured[local]
                        )
                            continue
                        if (old == null && captured.containsKey(local))
                            continue // Deleted locally during network I/O.
                        if (n.optBoolean("deleted")) {
                            if (old != null) {
                                dao.deleteNotes(listOf(local))
                                deleted += local
                            }
                            b.put("revision", n.getInt("revision")).put("deleted", true)
                            continue
                        }
                        if (old == null && b.optBoolean("deleted")) continue
                        val folder = n.optionalString("folderName").orEmpty()
                        var folderId: Int? = null
                        if (folder.isNotBlank() && !n.getBoolean("isReminder")) {
                            val match =
                                dao.observeFolders().first().find {
                                    it.nameKey == folderNameKey(folder)
                                }
                            folderId =
                                match?.id
                                    ?: dao.insertFolder(
                                            FolderEntity(
                                                name = folder,
                                                nameKey = folderNameKey(folder),
                                            )
                                        )
                                        .toInt()
                        }
                        val incoming =
                            NoteEntity(
                                local,
                                n.getString("title"),
                                remap(n.getString("content"), serverToLocal),
                                n.getLong("timestamp"),
                                n.getBoolean("isReminder"),
                                folderId,
                            )
                        if (old != incoming) {
                            dao.insertNote(incoming)
                            applied += incoming
                        }
                        b.put("revision", n.getInt("revision"))
                            .put("fingerprint", fingerprint(incoming, folder))
                            .put("deleted", false)
                            .put(
                                "createdAt",
                                NoteDocument.decode(incoming.content).createdAt
                                    ?: incoming.timestamp,
                            )
                    }
                    check(!editing && epoch == editingEpoch) {
                        "Se abrió el editor. Se reintentará después."
                    }
                }
                state.put("bindings", bindings).put("lastSync", System.currentTimeMillis())
                write(context, state)
                for (n in applied) {
                    val d = NoteDocument.decode(n.content)
                    ReminderScheduler.update(
                        context,
                        n.id!!,
                        n.title,
                        if (d.reminderCompleted) null else d.reminder,
                    )
                }
                ReminderScheduler.cancel(context, deleted)
                val studyScope = result.optString("studyScope")
                val studyConflicts = if (studyScope.isNotBlank() && !editing) {
                    StudySync(database, studyScope, bindings).exchange(
                        request = { request(urls, "/api/sync/study", "POST", token, it) },
                        canApply = { !editing && epoch == editingEpoch },
                    )
                } else 0
                // Boards, sheets and documents come after the notes they may point to.
                val workspace =
                    try {
                        entry(context).workspace().exchange {
                            request(urls, "/api/sync/workspace", "POST", token, it)
                        }
                    } catch (e: SyncHttpException) {
                        if (e.status !in listOf(403, 404, 405)) throw e
                        null
                    }
                // Best-effort Mind Unload sync: never breaks notes, workspace, or study sync.
                runCatching {
                    UnloadSync.sync(urls, token, entry(context).unload(), context)
                }.getOrNull()
                if (workspace == null)
                    report(
                        SyncPhase.ATTENTION,
                        "Notas sincronizadas. Actualiza la web para sincronizar proyectos, cuentas y archivos.",
                    )
                else if (workspace.rejected.isNotEmpty())
                    report(
                        SyncPhase.ATTENTION,
                        "Sincronizado, salvo ${workspace.rejected.size} de Espacios: ${workspace.rejected.first()}",
                    )
                else if (workspace.conflicts > 0)
                    report(
                        SyncPhase.ATTENTION,
                        "Sincronizado. Revisa las copias «(conflicto)» en Proyectos o Cuentas.",
                    )
                else if (studyConflicts > 0)
                    report(SyncPhase.ATTENTION, "Sincronizado. Revisa los conflictos de Estudio.")
                else if (conflicts > 0)
                    report(SyncPhase.ATTENTION, "Sincronizado. Se conservaron $conflicts copias de conflicto.")
                else
                    report(
                        SyncPhase.SYNCED,
                        "Sincronizado · " +
                            com.example.cleannotes.presentation.util.DateUtils.getTime(System.currentTimeMillis()),
                    )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                report(SyncPhase.OFFLINE, explain(e) ?: "Sin conexión. Las notas locales se conservan.")
            }
        }
}
