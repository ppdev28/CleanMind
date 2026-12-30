package com.example.cleannotes.sync

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.unload.UnloadCaptureRequest
import com.example.cleannotes.unload.UnloadCaptureResponse
import com.example.cleannotes.unload.UnloadConflict
import com.example.cleannotes.unload.UnloadJson
import com.example.cleannotes.unload.UnloadStore
import com.example.cleannotes.unload.UnloadSync
import com.example.cleannotes.unload.UnloadSyncResponse
import com.example.cleannotes.unload.UnloadSyncResult
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
class SyncOutboxTest {
	@get:Rule val folder = TemporaryFolder()
	private val databases = mutableListOf<NoteDatabase>()
	private val scopes = mutableListOf<CoroutineScope>()
	private val context get() = RuntimeEnvironment.getApplication()

	private fun createDb(): NoteDatabase =
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
			.also(databases::add)

	private fun createStore(db: NoteDatabase): UnloadStore {
		val scope = CoroutineScope(Job() + Dispatchers.IO).also(scopes::add)
		return UnloadStore(db, File(folder.root, "no-legacy.json"), scope)
	}

	@After
	fun tearDown() {
		scopes.forEach { it.cancel() }
		databases.forEach { it.close() }
		databases.clear()
	}

	@Test
	fun outboxTransitionsPendingToInFlightToAcknowledged() = runBlocking {
		val db = createDb()
		val store = createStore(db)
		val session = store.createSession("Outbox OK")
		val thought = store.addThought("Idea para sincronizar", operationId = "op-ack-1", sessionId = session.id).thought

		val pending = db.syncOutboxDao.getByOperationId("op-ack-1")
		assertNotNull(pending)
		assertEquals(SyncOutboxStatus.PENDING, pending!!.status)

		val prepared = store.prepareOutboxSync(nowMs = 10_000L)
		assertEquals(SyncOutboxStatus.IN_FLIGHT, db.syncOutboxDao.getByOperationId("op-ack-1")?.status)
		assertEquals(1, prepared.request.thoughts.size)

		store.applyRemoteSync(
			response = UnloadSyncResponse(
				sessions = listOf(session.copy(revision = 2)),
				thoughts = listOf(thought.copy(revision = 2)),
			),
			sentSessionIds = prepared.sentSessionIds,
			sentThoughtIds = prepared.sentThoughtIds,
			nowMs = 12_000L,
		)

		assertEquals(SyncOutboxStatus.ACKNOWLEDGED, db.syncOutboxDao.getByOperationId("op-ack-1")?.status)
		assertFalse(thought.id in store.ready().dirtyThoughtIds)
		assertEquals(0, db.syncOutboxDao.countPendingOrRetryable())
	}

	@Test
	fun retryableErrorAppliesExponentialBackoffAndRespectsNextRetryAt() = runBlocking {
		val db = createDb()
		val store = createStore(db)
		val session = store.createSession("Retry")
		store.addThought("Reintentar luego", operationId = "op-retry-1", sessionId = session.id)

		MockWebServer().use { server ->
			server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"Temporal"}"""))
			server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"Temporal 2"}"""))
			val url = server.url("/").toString()

			val t0 = 1_000_000L
			val first = UnloadSync.sync(url, "tok", store, nowMs = t0)
			assertTrue(first is UnloadSyncResult.Error)

			val after1 = db.syncOutboxDao.getByOperationId("op-retry-1")!!
			assertEquals(SyncOutboxStatus.RETRYABLE_ERROR, after1.status)
			assertEquals(1, after1.attempts)
			assertEquals(t0 + SyncOutboxStatus.backoffDelayMs(1), after1.nextRetryAt)
			assertEquals(60_000L, SyncOutboxStatus.backoffDelayMs(1))

			// Before nextRetryAt: operation is skipped by prepareOutboxSync (backoff respected).
			val beforeDue = store.prepareOutboxSync(nowMs = t0 + 10_000L)
			assertTrue(beforeDue.request.thoughts.isEmpty())

			// At/after nextRetryAt: eligible again; second 500 doubles backoff.
			val t1 = after1.nextRetryAt
			val second = UnloadSync.sync(url, "tok", store, nowMs = t1)
			assertTrue(second is UnloadSyncResult.Error)
			val after2 = db.syncOutboxDao.getByOperationId("op-retry-1")!!
			assertEquals(2, after2.attempts)
			assertEquals(120_000L, SyncOutboxStatus.backoffDelayMs(2))
			assertEquals(t1 + 120_000L, after2.nextRetryAt)
			assertEquals(15 * 60_000L, SyncOutboxStatus.backoffDelayMs(6))
		}
	}

	@Test
	fun serverConflictsMarkOutboxConflictAndKeepThoughtDirty() = runBlocking {
		val db = createDb()
		val store = createStore(db)
		val session = store.createSession("Conflict")
		val thought = store.addThought("Versión local", operationId = "op-conf-1", sessionId = session.id).thought

		MockWebServer().use { server ->
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setBody(
						UnloadJson.encodeToString(
							UnloadSyncResponse(
								sessions = listOf(session),
								thoughts = listOf(thought.copy(text = "Versión servidor", revision = 3)),
								conflicts = listOf(UnloadConflict("thought", thought.id, serverRevision = 3)),
							)
						)
					)
			)

			val res = UnloadSync.sync(server.url("/").toString(), "tok", store, nowMs = 50_000L)
			assertTrue(res is UnloadSyncResult.Success)

			val outbox = db.syncOutboxDao.getByOperationId("op-conf-1")!!
			assertEquals(SyncOutboxStatus.CONFLICT, outbox.status)
			assertTrue(thought.id in store.ready().dirtyThoughtIds)
		}
	}

	@Test
	fun captureQuickTracksOutboxAndReplacesLocalIdCleanly() = runBlocking {
		val db = createDb()
		val store = createStore(db)
		val added = store.addThought("Captura rápida", operationId = "op-cap-99")

		MockWebServer().use { server ->
			val remoteSession = added.session.copy(id = "remote-sess-99", revision = 2)
			val remoteThought = added.thought.copy(id = "remote-th-99", sessionId = "remote-sess-99", revision = 2)
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setBody(UnloadJson.encodeToString(UnloadCaptureResponse(remoteThought, remoteSession, pendingCount = 1)))
			)

			val res = UnloadSync.captureQuick(
				urls = server.url("/").toString(),
				token = "tok",
				request = UnloadCaptureRequest("op-cap-99", "Captura rápida"),
				store = store,
				nowMs = 80_000L,
			)
			assertTrue(res is UnloadSyncResult.Success)
			store.applyRemoteCapture((res as UnloadSyncResult.Success).value, nowMs = 80_500L)

			val snapshot = store.ready()
			assertEquals(1, snapshot.thoughts.size)
			assertEquals("remote-th-99", snapshot.thoughts.single().id)
			assertFalse("remote-th-99" in snapshot.dirtyThoughtIds)
			assertEquals(SyncOutboxStatus.ACKNOWLEDGED, db.syncOutboxDao.getByOperationId("op-cap-99")?.status)
		}
	}
}
