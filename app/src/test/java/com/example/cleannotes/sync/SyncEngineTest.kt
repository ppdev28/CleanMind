package com.example.cleannotes.sync

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.model.WebPdfReference
import com.example.cleannotes.unload.UnloadStore
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncEngineTest {
    @Test
    fun webDocumentLinksKeepThePageAndRejectInvalidIds() {
        val id = "3a80a8a6-6b15-44c3-9012-a94a24a974d9"
        val embedded = WebPdfReference.parse("cleanmind:document/$id?page=2&mode=page")!!
        assertEquals(id, embedded.id)
        assertEquals(2, embedded.page)
        assertEquals(3, WebPdfReference.parse("#document-$id/page/3")?.page)
        assertNull(WebPdfReference.parse("cleanmind:document/$id?page=-1")?.page)
        assertNull(WebPdfReference.parse("cleanmind:document/../$id"))
        assertNull(WebPdfReference.parse("cleanmind:document/$id/extra"))
    }

    @Test
    fun downloadsLinkedPdfWithTheExistingDeviceTokenAndRejectsOtherContent() = runBlocking {
        val id = "3a80a8a6-6b15-44c3-9012-a94a24a974d9"
        val reference = WebPdfReference.parse("cleanmind:document/$id")!!
        val context = RuntimeEnvironment.getApplication()
        val state = File(context.noBackupFilesDir, "cleanmind-sync.json")
        val file = File.createTempFile("test-pdf-", ".pdf", context.cacheDir)
        try {
            MockWebServer().use { server ->
                state.writeText(JSONObject().put("token", "test-token")
                    .put("urls", server.url("/").toString()).toString())
                server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody("%PDF-1.7"))
                SyncEngine.downloadReferencedPdf(context, reference, file)
                assertEquals("%PDF-1.7", file.readText())
                val request = server.takeRequest()
                assertEquals("/api/sync/documents/$id/file", request.path)
                assertEquals("Bearer test-token", request.getHeader("Authorization"))

                server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("No PDF"))
                val error = runCatching { SyncEngine.downloadReferencedPdf(context, reference, file) }.exceptionOrNull()
                assertEquals(WebPdfDownloadException.Reason.UNAVAILABLE, (error as WebPdfDownloadException).reason)
            }
        } finally {
            file.delete()
            state.delete()
            SyncEngine.tokenStore.delete(context)
        }
    }

    @Test
    fun privateNetworksOnly() {
        assertEquals(
            "http://192.168.1.128:8086",
            SyncEngine.privateUrl("http://192.168.1.128:8086/"),
        )
        assertEquals(
            "http://100.84.193.37:8086",
            SyncEngine.privateUrl("http://100.84.193.37:8086"),
        )
        for (url in
            listOf(
                "http://8.8.8.8",
                "http://100.128.0.1",
                "ftp://192.168.1.1",
                "http://user:pass@192.168.1.1",
                "http://192.168.1.1/api",
            )) assertTrue(runCatching { SyncEngine.privateUrl(url) }.isFailure)
    }

    @Test
    fun referenceIdsAreTranslatedWithoutLosingMetadata() {
        val raw =
            "\u001eCleanMind:document:2\n" +
                """{"tags":["test"],"blocks":[{"id":"1","type":"NOTE_REFERENCE","content":{"type":"note","noteId":42,"noteCreatedAt":123,"title":"Other"}},{"id":"2","content":{"type":"text","text":"link","marks":[{"start":0,"end":4,"kind":"ref","value":42,"target":123}]}}]}"""
        val decoded = JSONObject(SyncEngine.remap(raw, mapOf(42 to 9)).substringAfter('\n'))
        assertEquals(
            9,
            decoded
                .getJSONArray("blocks")
                .getJSONObject(0)
                .getJSONObject("content")
                .getInt("noteId"),
        )
        assertEquals(
            123,
            decoded
                .getJSONArray("blocks")
                .getJSONObject(0)
                .getJSONObject("content")
                .getInt("noteCreatedAt"),
        )
        assertEquals(
            9,
            decoded
                .getJSONArray("blocks")
                .getJSONObject(1)
                .getJSONObject("content")
                .getJSONArray("marks")
                .getJSONObject(0)
                .getInt("value"),
        )
        assertEquals("test", decoded.getJSONArray("tags").getString(0))
    }

    @Test
    fun unchangedAndUnknownDocumentsAreNotReencoded() {
        for (raw in
            listOf(
                "Plain note",
                "\u001eCleanMind:document:9\n{}",
                "\u001eCleanMind:document:1\n{\"text\":\"Note\"}",
            )) assertEquals(raw, SyncEngine.remap(raw, emptyMap()))
    }

    @Test
    fun fingerprintTracksDataAndFolderButNotLocalIdsOrTimestamps() {
        val n = NoteEntity(1, "Title", "Body", 100, false, 2)
        assertEquals(
            SyncEngine.fingerprint(n, "Ideas"),
            SyncEngine.fingerprint(n.copy(id = 2, timestamp = 200, folderId = 3), "Ideas"),
        )
        assertNotEquals(
            SyncEngine.fingerprint(n, "Ideas"),
            SyncEngine.fingerprint(n.copy(content = "Changed"), "Ideas"),
        )
        assertNotEquals(SyncEngine.fingerprint(n, "Ideas"), SyncEngine.fingerprint(n, "Other"))
    }

    @Test
    fun pairPersistsDeviceIdWhenPresentAndClearsOnDisconnect() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val stateFile = File(context.noBackupFilesDir, "cleanmind-sync.json")
        stateFile.delete()
        try {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"token":"pair-tok-1","deviceId":"dev-android-42"}""")
                )
                val paired = SyncEngine.pairNow(
                    context = context,
                    urls = server.url("/").toString(),
                    code = "12345678",
                    onPaired = {},
                )
                assertTrue(paired)
                assertTrue(SyncEngine.configured(context))
                assertEquals("dev-android-42", SyncEngine.configuredDeviceId(context))
                assertEquals("pair-tok-1", SyncEngine.linkedConfig(context)?.second)
                assertEquals("pair-tok-1", SyncEngine.tokenStore.read(context))
                val saved = JSONObject(stateFile.readText())
                assertEquals("dev-android-42", saved.getString("deviceId"))
                assertFalse("Bearer token must not be written in plaintext JSON", saved.has("token"))

                val req = server.takeRequest()
                assertEquals("/api/sync/pair", req.path)
                assertEquals("12345678", JSONObject(req.body.readUtf8()).getString("code"))

                SyncEngine.disconnectNow(context, onDisconnected = {})
                assertFalse(SyncEngine.configured(context))
                assertNull(SyncEngine.configuredDeviceId(context))
                assertNull(SyncEngine.tokenStore.read(context))
            }
        } finally {
            stateFile.delete()
            SyncEngine.tokenStore.delete(context)
        }
    }

    @Test
    fun pairAndLegacySyncFileWorkWithoutDeviceId() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val stateFile = File(context.noBackupFilesDir, "cleanmind-sync.json")
        stateFile.delete()
        try {
            MockWebServer().use { server ->
                // Server response without deviceId
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"token":"tok-no-id"}""")
                )
                assertTrue(SyncEngine.pairNow(context, server.url("/").toString(), "87654321", onPaired = {}))
                assertTrue(SyncEngine.configured(context))
                assertNull(SyncEngine.configuredDeviceId(context))

                // Server response with explicit JSON null deviceId
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"token":"tok-null-id","deviceId":null}""")
                )
                assertTrue(SyncEngine.pairNow(context, server.url("/").toString(), "11223344", onPaired = {}))
                assertTrue(SyncEngine.configured(context))
                assertNull(SyncEngine.configuredDeviceId(context))
            }

            // Legacy cleanmind-sync.json without deviceId key (also triggers lazy token migration)
            SyncEngine.tokenStore.delete(context)
            stateFile.writeText(
                JSONObject()
                    .put("token", "legacy-token")
                    .put("urls", "http://127.0.0.1:8086")
                    .put("bindings", JSONObject())
                    .toString()
            )
            assertTrue(SyncEngine.configured(context))
            assertNull(SyncEngine.configuredDeviceId(context))
            assertEquals("http://127.0.0.1:8086" to "legacy-token", SyncEngine.linkedConfig(context))
            assertFalse(JSONObject(stateFile.readText()).has("token"))
        } finally {
            stateFile.delete()
            SyncEngine.tokenStore.delete(context)
        }
    }

    @Test
    fun unloadEditsTriggersSyncWhenLinkedAndIsSafeWhenUnlinked() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val stateFile = File(context.noBackupFilesDir, "cleanmind-sync.json")
        val unloadFile = File.createTempFile("unload-edits-", ".json", context.cacheDir)
        unloadFile.delete()
        stateFile.delete()
        SyncEngine.tokenStore.delete(context)
        val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val storeScope = CoroutineScope(Job() + Dispatchers.IO)
        val observerScope = CoroutineScope(Job() + Dispatchers.IO)
        try {
            val store = UnloadStore(db, unloadFile, storeScope)
            store.ready()
            val calls = AtomicInteger(0)
            val triggered = CompletableDeferred<Unit>()
            SyncEngine.observeUnloadEdits(
                context = context,
                store = store,
                coroutineScope = observerScope,
                debounceMs = 40L,
                trigger = {
                    calls.incrementAndGet()
                    triggered.complete(Unit)
                },
            )

            // Unlinked: local edit must succeed without triggering remote sync or failing.
            store.addThought("Idea offline sin vincular")
            delay(120)
            assertEquals(0, calls.get())

            // Linked: local edit must trigger sync after debounce.
            SyncEngine.tokenStore.write(context, "linked-token")
            stateFile.writeText(
                JSONObject()
                    .put("urls", "http://127.0.0.1:8086")
                    .toString()
            )
            store.addThought("Idea vinculada")
            withTimeout(2_000) { triggered.await() }
            assertEquals(1, calls.get())
        } finally {
            observerScope.cancel()
            storeScope.cancel()
            db.close()
            stateFile.delete()
            SyncEngine.tokenStore.delete(context)
            unloadFile.delete()
        }
    }
}
