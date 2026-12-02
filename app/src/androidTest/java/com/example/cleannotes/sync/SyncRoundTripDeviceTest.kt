package com.example.cleannotes.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncRoundTripDeviceTest {
    @Test
    fun realLanRoundTripOnlyTouchesDedicatedFixture() = runBlocking {
        withContext(Dispatchers.IO) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val fixtureFile = File(context.noBackupFilesDir, "sync-test.json")
            assumeTrue("Requiere el servidor temporal de la prueba de red", fixtureFile.isFile)
            val fixture = JSONObject(fixtureFile.readText())
            val fixture = JSONObject(File(context.noBackupFilesDir, "sync-test.json").readText())
            val title = fixture.getString("title")
            require(title.startsWith("CleanMind sync verification "))
            val db =
                EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        SyncDatabaseEntry::class.java,
                    )
                    .database()
            SyncEngine.protectEditor(false)
            SyncEngine.run(context)
            val initial = db.noteDao.observeNotes().first()
            val note = initial.singleOrNull { it.title == title }
            assertNotNull(
                "La nota creada en la web debe llegar a Android por LAN. Estado: " +
                    SyncEngine.status.value,
                note,
            )
            assertEquals("web-to-phone", note!!.content)
            db.noteDao.insertNote(
                note.copy(
                    content =
                        com.example.cleannotes.model
                            .NoteDocument(text = "phone-to-web", createdAt = note.timestamp)
                            .encode(),
                    timestamp = System.currentTimeMillis(),
                )
            )
            SyncEngine.run(context)
            assertTrue(SyncEngine.status.value, SyncEngine.status.value.startsWith("Sincronizado"))
            // Parent verifies the server copy before cleanup in a separate test invocation.
        }
    }

    @Test
    fun cleanupDedicatedFixture() = runBlocking {
        withContext(Dispatchers.IO) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val fixtureFile = File(context.noBackupFilesDir, "sync-test.json")
            val title = JSONObject(fixtureFile.readText()).getString("title")
            require(title.startsWith("CleanMind sync verification "))
            val db =
                EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        SyncDatabaseEntry::class.java,
                    )
                    .database()
            val ids =
                db.noteDao.observeNotes().first().filter { it.title == title }.mapNotNull { it.id }
            db.noteDao.deleteNotes(ids)
            SyncEngine.protectEditor(false)
            SyncEngine.run(context)
            assertTrue(SyncEngine.status.value, SyncEngine.status.value.startsWith("Sincronizado"))
            fixtureFile.delete()
            Unit
        }
    }
}
