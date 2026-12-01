package com.example.cleannotes.sync

import android.app.Application
import com.example.cleannotes.data.source.NoteEntity
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncEngineTest {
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
}
