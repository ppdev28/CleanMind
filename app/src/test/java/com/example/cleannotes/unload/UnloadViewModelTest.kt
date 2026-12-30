package com.example.cleannotes.unload

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.sync.SyncEngine
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UnloadViewModelTest {
	@get:Rule val folder = TemporaryFolder()
	private val scopes = mutableListOf<CoroutineScope>()
	private val databases = mutableListOf<NoteDatabase>()
	private val context get() = RuntimeEnvironment.getApplication()
	private val syncStateFile get() = File(context.noBackupFilesDir, "cleanmind-sync.json")

	@Before
	fun setUp() {
		Dispatchers.setMain(UnconfinedTestDispatcher())
		SyncEngine.resetTokenStore()
		SyncEngine.tokenStore.delete(context)
		syncStateFile.delete()
	}

	@After
	fun tearDown() {
		scopes.forEach { it.cancel() }
		databases.forEach { it.close() }
		databases.clear()
		SyncEngine.tokenStore.delete(context)
		SyncEngine.resetTokenStore()
		syncStateFile.delete()
		Dispatchers.resetMain()
	}

	private fun createStore(fileName: String): UnloadStore {
		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
			.also(databases::add)
		val scope = CoroutineScope(Job() + Dispatchers.IO).also(scopes::add)
		return UnloadStore(db, File(folder.root, fileName), scope)
	}

	private fun linkTo(server: MockWebServer, token: String = "test-tok") {
		SyncEngine.tokenStore.write(context, token)
		syncStateFile.parentFile?.mkdirs()
		syncStateFile.writeText(
			JSONObject()
				.put("urls", server.url("/").toString())
				.put("deviceId", "dev-vm-1")
				.toString()
		)
	}

	@Test
	fun captureOfflinePersistsLocallyWithoutConnection() = runBlocking {
		val store = createStore("vm-offline.json")
		store.ready()
		val vm = UnloadViewModel(context, store)

		vm.updateDraft("Apuntar idea sin internet")
		vm.captureThought()

		val state = withTimeout(5_000) {
			vm.uiState.first { it.thoughts.size == 1 && it.draftText.isEmpty() }
		}
		assertFalse(state.isLinked)
		assertEquals("Apuntar idea sin internet", state.thoughts.first().text)
		assertEquals(1, state.pendingCount)
		assertTrue(state.thoughts.first().id in state.snapshot.dirtyThoughtIds)
		assertNull(state.errorMessage)
	}

	@Test
	fun captureWhenLinkedPushesCaptureWithCreatedAtAndClearsDirty() = runBlocking {
		val store = createStore("vm-capture-remote.json")
		store.ready()

		MockWebServer().use { server ->
			linkTo(server)
			val remoteSession = UnloadSession(id = "ses-remote", status = "open", createdAt = "2026-12-30T18:20:00.000Z", updatedAt = "2026-12-30T18:20:00.000Z")
			val remoteThought = UnloadThought(
				id = "th-remote",
				sessionId = "ses-remote",
				operationId = "op-remote",
				text = "Nota dictada",
				inputMode = "voice",
				createdAt = "2026-12-30T18:20:00.000Z",
				updatedAt = "2026-12-30T18:20:00.000Z",
			)
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setHeader("Content-Type", "application/json")
					.setBody(UnloadJson.encodeToString(UnloadCaptureResponse(remoteThought, remoteSession, pendingCount = 1)))
			)

			val vm = UnloadViewModel(context, store)
			vm.captureThought(text = "Nota dictada", inputMode = "voice")

			val req = server.takeRequest(5, TimeUnit.SECONDS)
			assertNotNull(req)
			assertEquals("/api/sync/unload/captures", req!!.path)
			assertEquals("Bearer test-tok", req.getHeader("Authorization"))
			val payload = JSONObject(req.body.readUtf8())
			assertEquals("Nota dictada", payload.getString("text"))
			assertEquals("voice", payload.getString("inputMode"))
			assertTrue("createdAt must be forwarded", payload.optString("createdAt").isNotBlank())

			val settled = withTimeout(5_000) {
				vm.uiState.first { state -> state.snapshot.thoughts.any { it.id == "th-remote" } }
			}
			assertFalse("th-remote" in settled.snapshot.dirtyThoughtIds)
			assertEquals("ses-remote", settled.snapshot.activeSessionId)
		}
	}

	@Test
	fun editArchiveAndDeletePreserveOriginalTextAndMarkDirty() = runBlocking {
		val store = createStore("vm-mutations.json")
		store.ready()
		val vm = UnloadViewModel(context, store)

		vm.captureThought("Texto original en bruto")
		val captured = withTimeout(5_000) {
			vm.uiState.first { it.thoughts.size == 1 }
		}.thoughts.first()

		vm.editThought(captured.id, "Texto refinado")
		val afterEdit = withTimeout(5_000) {
			vm.uiState.first { state -> state.thoughts.any { it.id == captured.id && it.text == "Texto refinado" } }
		}
		val edited = afterEdit.thoughts.first { it.id == captured.id }
		assertEquals("Texto original en bruto", edited.originalText)
		assertTrue(captured.id in afterEdit.snapshot.dirtyThoughtIds)

		vm.archiveThought(captured.id)
		val afterArchive = withTimeout(5_000) {
			vm.uiState.first { state -> state.thoughts.any { it.id == captured.id && it.status == "archived" } }
		}
		assertEquals("Texto original en bruto", afterArchive.thoughts.first { it.id == captured.id }.originalText)
		assertEquals(0, afterArchive.pendingCount)
		assertTrue(captured.id in afterArchive.snapshot.dirtyThoughtIds)

		vm.deleteThought(captured.id)
		val afterDelete = withTimeout(5_000) {
			vm.uiState.first { state -> state.thoughts.none { it.id == captured.id } }
		}
		val deleted = afterDelete.snapshot.thoughts.first { it.id == captured.id }
		assertTrue(deleted.deleted)
		assertEquals("Texto original en bruto", deleted.originalText)
		assertTrue(captured.id in afterDelete.snapshot.dirtyThoughtIds)
	}

	@Test
	fun organizeWithAiHandlesSuccessAndAiUnavailable() = runBlocking {
		val store = createStore("vm-organize.json")
		val session = store.createSession(title = "Organizar")
		val thought = store.addThought("Preparar presentación", sessionId = session.id).thought

		MockWebServer().use { server ->
			linkTo(server)
			val syncResp = UnloadSyncResponse(
				sessions = listOf(session),
				thoughts = listOf(thought),
				ai = UnloadAiInfo(configured = true, enabled = true, model = "gemini-3.5-flash-lite", provider = "gemini"),
			)
			val organizeResp = UnloadOrganizeResponse(
				analysis = UnloadAnalysis(
					id = "an-ok",
					sessionId = session.id,
					summary = "1 propuesta lista",
					proposals = listOf(
						UnloadProposal(id = "prop-1", kind = "task", title = "Preparar presentación", thoughtIds = listOf(thought.id))
					),
					createdAt = "2026-12-30T18:25:00.000Z",
				),
				session = session.copy(status = "organized"),
			)
			// First organize: sync (200) -> organize (200)
			server.enqueue(MockResponse().setResponseCode(200).setBody(UnloadJson.encodeToString(syncResp)))
			server.enqueue(MockResponse().setResponseCode(200).setBody(UnloadJson.encodeToString(organizeResp)))
			// Second organize: sync (200) -> organize (503 ai_unavailable)
			server.enqueue(MockResponse().setResponseCode(200).setBody(UnloadJson.encodeToString(syncResp)))
			server.enqueue(
				MockResponse()
					.setResponseCode(503)
					.setBody("""{"code":"ai_unavailable","error":"IA no configurada en el servidor."}""")
			)

			val vm = UnloadViewModel(context, store)
			withTimeout(5_000) { vm.uiState.first { it.activeSession?.id == session.id } }

			vm.organizeWithAI()
			val afterSuccess = withTimeout(5_000) {
				vm.uiState.first { !it.isOrganizing && it.latestAnalysis?.id == "an-ok" }
			}
			assertFalse(afterSuccess.aiUnavailable)
			assertNull(afterSuccess.errorMessage)
			assertEquals("grouped", afterSuccess.thoughts.first { it.id == thought.id }.status)

			vm.organizeWithAI()
			val afterUnavailable = withTimeout(5_000) {
				vm.uiState.first { !it.isOrganizing && it.aiUnavailable }
			}
			assertEquals("IA no configurada en el servidor.", afterUnavailable.errorMessage)
			assertNotNull(afterUnavailable.localFallbackHint)
			assertEquals(1, afterUnavailable.thoughts.size)
		}
	}

	@Test
	fun applyProposalAcceptRejectAndModifyUpdateStoreState() = runBlocking {
		val store = createStore("vm-proposals.json")
		val session = store.createSession(title = "Propuestas")
		val t1 = store.addThought("Idea 1", sessionId = session.id).thought
		val pAccept = UnloadProposal(id = "p-accept", kind = "note", title = "Nota 1", thoughtIds = listOf(t1.id))
		val pReject = UnloadProposal(id = "p-reject", kind = "note", title = "Nota 2")
		val pModify = UnloadProposal(id = "p-modify", kind = "note", title = "Original")
		store.applyRemoteAnalysis(
			UnloadAnalysis(
				id = "an-p",
				sessionId = session.id,
				proposals = listOf(pAccept, pReject, pModify),
				createdAt = "2026-12-30T18:30:00.000Z",
			),
			session,
		)

		MockWebServer().use { server ->
			linkTo(server)
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					UnloadJson.encodeToString(
						UnloadApplyProposalResponse(
							proposal = pAccept.copy(
								status = "applied",
								targetRef = UnloadTargetRef(type = "note", id = "10", title = "Nota 1"),
							),
							targetRef = UnloadTargetRef(type = "note", id = "10", title = "Nota 1"),
						)
					)
				)
			)
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					UnloadJson.encodeToString(
						UnloadApplyProposalResponse(proposal = pReject.copy(status = "rejected"))
					)
				)
			)
			server.enqueue(
				MockResponse().setResponseCode(200).setBody(
					UnloadJson.encodeToString(
						UnloadApplyProposalResponse(
							proposal = pModify.copy(kind = "task", title = "Modificada", status = "applied"),
						)
					)
				)
			)

			val vm = UnloadViewModel(context, store)
			withTimeout(5_000) { vm.uiState.first { it.latestAnalysis?.id == "an-p" } }

			vm.applyProposal(pAccept, "accept")
			val afterAccept = withTimeout(5_000) {
				vm.uiState.first { state ->
					state.applyingProposalId == null &&
						state.latestAnalysis?.proposals?.first { it.id == "p-accept" }?.status == "applied"
				}
			}
			assertEquals("10", afterAccept.latestAnalysis?.proposals?.first { it.id == "p-accept" }?.targetRef?.id)
			assertEquals("developed", afterAccept.thoughts.first { it.id == t1.id }.status)
			val req1 = server.takeRequest(5, TimeUnit.SECONDS)!!
			assertEquals("/api/sync/unload/proposals/p-accept/apply", req1.path)
			assertEquals("accept", JSONObject(req1.body.readUtf8()).getString("action"))

			vm.applyProposal(pReject, "reject")
			val afterReject = withTimeout(5_000) {
				vm.uiState.first { state ->
					state.applyingProposalId == null &&
						state.latestAnalysis?.proposals?.first { it.id == "p-reject" }?.status == "rejected"
				}
			}
			assertEquals("Propuesta descartada.", afterReject.statusMessage)
			val req2 = server.takeRequest(5, TimeUnit.SECONDS)!!
			assertEquals("/api/sync/unload/proposals/p-reject/apply", req2.path)
			assertEquals("reject", JSONObject(req2.body.readUtf8()).getString("action"))

			vm.applyProposal(
				pModify,
				UnloadApplyProposalRequest(action = "modify", kind = "task", title = "Modificada"),
			)
			val afterModify = withTimeout(5_000) {
				vm.uiState.first { state ->
					state.applyingProposalId == null &&
						state.latestAnalysis?.proposals?.first { it.id == "p-modify" }?.status == "applied"
				}
			}
			assertEquals("Propuesta modificada y aplicada.", afterModify.statusMessage)
			assertEquals("Modificada", afterModify.latestAnalysis?.proposals?.first { it.id == "p-modify" }?.title)
			val req3 = server.takeRequest(5, TimeUnit.SECONDS)!!
			assertEquals("/api/sync/unload/proposals/p-modify/apply", req3.path)
			val modJson = JSONObject(req3.body.readUtf8())
			assertEquals("modify", modJson.getString("action"))
			assertEquals("task", modJson.getString("kind"))
			assertEquals("Modificada", modJson.getString("title"))
		}
	}
}
