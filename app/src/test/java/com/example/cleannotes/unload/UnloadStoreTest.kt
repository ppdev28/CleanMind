package com.example.cleannotes.unload

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UnloadStoreTest {
	@get:Rule val folder = TemporaryFolder()
	private val scopes = mutableListOf<CoroutineScope>()
	private val databases = mutableListOf<NoteDatabase>()
	private val context get() = RuntimeEnvironment.getApplication()

	private fun createInMemoryDb(): NoteDatabase =
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
			.also(databases::add)

	private fun createStore(
		db: NoteDatabase = createInMemoryDb(),
		fileName: String = "unload.json",
	): UnloadStore {
		val scope = CoroutineScope(Job() + Dispatchers.IO).also(scopes::add)
		return UnloadStore(db, File(folder.root, fileName), scope)
	}

	@After
	fun tearDown() {
		scopes.forEach { it.cancel() }
		databases.forEach { it.close() }
		databases.clear()
	}

	@Test
	fun createsSessionAndSetsActive() = runBlocking {
		val store = createStore()
		val session = store.createSession(title = "Ideas de lunes", source = "android")
		val snapshot = store.ready()

		assertEquals(session.id, snapshot.activeSessionId)
		assertEquals(1, snapshot.sessions.size)
		assertEquals("Ideas de lunes", snapshot.sessions.first().title)
		assertTrue(session.id in snapshot.dirtySessionIds)
		assertEquals(0, store.pendingCount.value)
	}

	@Test
	fun addThoughtIsIdempotentByOperationId() = runBlocking {
		val store = createStore()
		val first = store.addThought(
			text = "Revisar facturas del mes",
			inputMode = "text",
			operationId = "op-fixed-123",
		)
		val second = store.addThought(
			text = "Revisar facturas del mes",
			inputMode = "text",
			operationId = "op-fixed-123",
		)

		assertFalse(first.replayed)
		assertTrue(second.replayed)
		assertEquals(first.thought.id, second.thought.id)
		assertEquals(1, store.ready().thoughts.size)
		assertEquals(1, store.pendingCount.value)
	}

	@Test
	fun detectsNormalizedDuplicatesDeterministically() = runBlocking {
		val store = createStore()
		val first = store.addThought(text = "Comprar   café mañana", inputMode = "text")
		val second = store.addThought(text = "  comprar café   MAÑANA ", inputMode = "voice")

		assertFalse(first.duplicate)
		assertTrue(second.duplicate)
		assertEquals(contentHashOf(first.thought.text), contentHashOf(second.thought.text))
		assertEquals(1, store.ready().duplicates.size)
		assertEquals(2, store.ready().duplicates.first().thoughtIds.size)
	}

	@Test
	fun editArchiveDeletePreserveOriginalTextAndUpdatePendingCount() = runBlocking {
		val store = createStore()
		val added = store.addThought(text = "Idea original sin pulir", inputMode = "voice")
		val id = added.thought.id
		assertEquals(1, store.pendingCount.value)

		assertTrue(store.editThought(id, "Idea editada más clara"))
		val edited = store.ready().thoughts.first { it.id == id }
		assertEquals("Idea editada más clara", edited.text)
		assertEquals("Idea original sin pulir", edited.originalText)
		assertEquals(1, store.pendingCount.value)

		assertTrue(store.archiveThought(id))
		val archived = store.ready().thoughts.first { it.id == id }
		assertEquals("archived", archived.status)
		assertEquals("Idea original sin pulir", archived.originalText)
		assertEquals(0, store.pendingCount.value)

		assertTrue(store.deleteThought(id))
		val deleted = store.ready().thoughts.first { it.id == id }
		assertTrue(deleted.deleted)
		assertEquals("Idea original sin pulir", deleted.originalText)
		assertEquals(0, store.pendingCount.value)
	}

	@Test
	fun persistsAndReloadsSnapshotViaRoomAndRollbackExport() = runBlocking {
		val db = createInMemoryDb()
		val firstStore = createStore(db, "roundtrip-unload.json")
		val session = firstStore.createSession(title = "Persistida")
		val thought = firstStore.addThought(
			text = "Llevar el coche al taller",
			inputMode = "text",
			sessionId = session.id,
		)
		firstStore.editThought(thought.thought.id, "Llevar el coche al taller el jueves")
		firstStore.flush()

		val reloaded = createStore(db, "roundtrip-unload.json")
		val snapshot = reloaded.ready()

		assertNotNull(snapshot.activeSessionId)
		assertEquals(session.id, snapshot.activeSessionId)
		assertEquals(1, snapshot.thoughts.size)
		val loadedThought = snapshot.thoughts.first()
		assertEquals("Llevar el coche al taller el jueves", loadedThought.text)
		assertEquals("Llevar el coche al taller", loadedThought.originalText)
		assertEquals(1, snapshot.pendingCount)
		assertTrue(loadedThought.id in snapshot.dirtyThoughtIds)

		val exportedFile = File(folder.root, "rollback-export.json")
		val exported = reloaded.exportSnapshotForRollback(exportedFile)
		assertTrue(exportedFile.exists())
		val parsed = UnloadJson.decodeFromString<UnloadSnapshot>(exportedFile.readText())
		assertEquals(exported.sessions, parsed.sessions)
		assertEquals(exported.thoughts, parsed.thoughts)
	}
}
