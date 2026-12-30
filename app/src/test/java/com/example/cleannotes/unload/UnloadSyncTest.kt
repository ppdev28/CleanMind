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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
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
class UnloadSyncTest {
	@get:Rule val folder = TemporaryFolder()
	private val scopes = mutableListOf<CoroutineScope>()
	private val databases = mutableListOf<NoteDatabase>()
	private val context get() = RuntimeEnvironment.getApplication()

	private fun createStore(fileName: String = "unload-sync.json"): UnloadStore {
		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
			.also(databases::add)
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
	fun syncSendsDirtyItemsMergesResponseAndReMarksConflictsDirty() = runBlocking {
		val store = createStore()
		val session = store.createSession(title = "Lunes", source = "android")
		val t1 = store.addThought(text = "Comprar billetes", inputMode = "text", sessionId = session.id).thought
		val t2 = store.addThought(text = "Llamar al médico", inputMode = "voice", sessionId = session.id).thought

		MockWebServer().use { server ->
			val serverResponse = UnloadSyncResponse(
				protocol = 1,
				revision = 5,
				pendingCount = 2,
				sessions = listOf(session.copy(revision = 2)),
				thoughts = listOf(
					t1.copy(revision = 2),
					t2.copy(text = "Llamar al médico por la tarde", revision = 3),
				),
				analyses = listOf(
					UnloadAnalysis(
						id = "an-1",
						sessionId = session.id,
						provider = "gemini",
						model = "gemini-3.5-flash-lite",
						summary = "Dos tareas rápidas",
						createdAt = "2026-12-30T18:00:00.000Z",
					)
				),
				conflicts = listOf(UnloadConflict(type = "thought", id = t2.id, serverRevision = 3)),
				ai = UnloadAiInfo(configured = true, enabled = true, model = "gemini-3.5-flash-lite", provider = "gemini"),
			)
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setHeader("Content-Type", "application/json")
					.setBody(UnloadJson.encodeToString(serverResponse))
			)

			val result = UnloadSync.sync(server.url("/").toString(), "device-tok", store)
			assertTrue(result is UnloadSyncResult.Success)
			val request = server.takeRequest()
			assertEquals("POST", request.method)
			assertEquals("/api/sync/unload", request.path)
			assertEquals("Bearer device-tok", request.getHeader("Authorization"))
			assertEquals("application/json", request.getHeader("Content-Type"))

			val reqJson = JSONObject(request.body.readUtf8())
			assertEquals(1, reqJson.getInt("protocol"))
			assertEquals(1, reqJson.getJSONArray("sessions").length())
			assertEquals(2, reqJson.getJSONArray("thoughts").length())

			val snapshot = store.ready()
			assertEquals(5, snapshot.revision)
			assertFalse(session.id in snapshot.dirtySessionIds)
			assertFalse(t1.id in snapshot.dirtyThoughtIds)
			assertTrue("Conflicted thought must remain dirty", t2.id in snapshot.dirtyThoughtIds)
			assertEquals(1, snapshot.analyses.size)
			assertTrue(snapshot.ai.configured && snapshot.ai.enabled)
			assertNotNull(snapshot.lastSyncedAt)
		}
	}

	@Test
	fun captureQuickSendsExactPayloadIncludingCreatedAtAndParsesFlags() = runBlocking {
		MockWebServer().use { server ->
			val createdAt = "2026-12-30T18:10:00.000Z"
			val response = UnloadCaptureResponse(
				thought = UnloadThought(
					id = "th-1",
					sessionId = "ses-1",
					operationId = "op-1",
					text = "Revisar facturas",
					inputMode = "voice",
					sourceDevice = "Pixel 8",
					createdAt = createdAt,
					updatedAt = createdAt,
				),
				session = UnloadSession(id = "ses-1", status = "open", createdAt = createdAt, updatedAt = createdAt),
				duplicate = true,
				replayed = false,
				pendingCount = 3,
			)
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setHeader("Content-Type", "application/json")
					.setBody(UnloadJson.encodeToString(response))
			)

			val res = UnloadSync.captureQuick(
				urls = server.url("/").toString(),
				token = "tok-capture",
				request = UnloadCaptureRequest(
					operationId = "op-1",
					text = "Revisar facturas",
					inputMode = "voice",
					sourceDevice = "Pixel 8",
					sessionId = null,
					createdAt = createdAt,
				),
			)

			assertTrue(res is UnloadSyncResult.Success)
			val body = (res as UnloadSyncResult.Success).value
			assertTrue(body.duplicate)
			assertFalse(body.replayed)
			assertEquals(3, body.pendingCount)
			assertEquals("th-1", body.thought.id)

			val recorded = server.takeRequest()
			assertEquals("POST", recorded.method)
			assertEquals("/api/sync/unload/captures", recorded.path)
			assertEquals("Bearer tok-capture", recorded.getHeader("Authorization"))
			val sent = JSONObject(recorded.body.readUtf8())
			assertEquals("op-1", sent.getString("operationId"))
			assertEquals("Revisar facturas", sent.getString("text"))
			assertEquals("voice", sent.getString("inputMode"))
			assertEquals("Pixel 8", sent.getString("sourceDevice"))
			assertEquals(createdAt, sent.getString("createdAt"))
			assertFalse(sent.has("sessionId"))
		}
	}

	@Test
	fun organizeReturnsAnalysisOn200AndAiUnavailableOn503() = runBlocking {
		MockWebServer().use { server ->
			val organizeOk = UnloadOrganizeResponse(
				analysis = UnloadAnalysis(
					id = "an-9",
					sessionId = "ses-9",
					provider = "openrouter",
					model = "gpt-4o-mini",
					summary = "Resumen de sesión",
					clusters = listOf(UnloadCluster(id = "c1", label = "Casa", theme = "Recados", thoughtIds = listOf("t1"), kind = "task")),
					proposals = listOf(UnloadProposal(id = "p1", kind = "note", title = "Lista casa", body = "Contenido", thoughtIds = listOf("t1"))),
					createdAt = "2026-12-30T18:12:00.000Z",
				),
				session = UnloadSession(id = "ses-9", status = "organized"),
				pendingCount = 0,
			)
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setHeader("Content-Type", "application/json")
					.setBody(UnloadJson.encodeToString(organizeOk))
			)
			server.enqueue(
				MockResponse()
					.setResponseCode(503)
					.setHeader("Content-Type", "application/json")
					.setBody("""{"code":"ai_unavailable","error":"IA desactivada en el servidor."}""")
			)

			val ok = UnloadSync.organize(server.url("/").toString(), "tok-org", "ses-9", prompt = "Prioriza tareas")
			assertTrue(ok is UnloadSyncResult.Success)
			val value = (ok as UnloadSyncResult.Success).value
			assertEquals("an-9", value.analysis.id)
			assertEquals(1, value.analysis.proposals.size)
			val req1 = server.takeRequest()
			assertEquals("/api/sync/unload/sessions/ses-9/organize", req1.path)
			assertEquals("Bearer tok-org", req1.getHeader("Authorization"))
			assertEquals("Prioriza tareas", JSONObject(req1.body.readUtf8()).getString("prompt"))

			val unavailable = UnloadSync.organize(server.url("/").toString(), "tok-org", "ses-9")
			assertTrue(unavailable is UnloadSyncResult.AiUnavailable)
			assertEquals("IA desactivada en el servidor.", (unavailable as UnloadSyncResult.AiUnavailable).message)
		}
	}

	@Test
	fun applyProposalSupportsAcceptRejectAndModifyWithOverrides() = runBlocking {
		MockWebServer().use { server ->
			val acceptResp = UnloadApplyProposalResponse(
				proposal = UnloadProposal(
					id = "p1",
					kind = "note",
					title = "Nota creada",
					status = "applied",
					targetRef = UnloadTargetRef(type = "note", id = "42", title = "Nota creada"),
				),
				targetRef = UnloadTargetRef(type = "note", id = "42", title = "Nota creada"),
				alreadyApplied = true,
				pendingCount = 0,
			)
			val rejectResp = UnloadApplyProposalResponse(
				proposal = UnloadProposal(id = "p2", kind = "note", title = "Descartada", status = "rejected"),
				alreadyApplied = false,
			)
			val modifyResp = UnloadApplyProposalResponse(
				proposal = UnloadProposal(
					id = "p3",
					kind = "task",
					title = "Título editado",
					body = "Detalle editado",
					folderName = "Trabajo",
					due = "2026-12-31T09:00:00.000Z",
					status = "applied",
					targetRef = UnloadTargetRef(type = "project_card", id = "card-7", projectId = "proj-2", title = "Título editado"),
				),
				targetRef = UnloadTargetRef(type = "project_card", id = "card-7", projectId = "proj-2", title = "Título editado"),
				alreadyApplied = false,
			)
			listOf(acceptResp, rejectResp, modifyResp).forEach { resp ->
				server.enqueue(
					MockResponse()
						.setResponseCode(200)
						.setHeader("Content-Type", "application/json")
						.setBody(UnloadJson.encodeToString(resp))
				)
			}

			val url = server.url("/").toString()
			val r1 = UnloadSync.applyProposal(url, "tok-p", "p1", UnloadApplyProposalRequest(action = "accept"))
			assertTrue(r1 is UnloadSyncResult.Success)
			val v1 = (r1 as UnloadSyncResult.Success).value
			assertTrue(v1.alreadyApplied)
			assertEquals("42", v1.targetRef?.id)
			val req1 = server.takeRequest()
			assertEquals("/api/sync/unload/proposals/p1/apply", req1.path)
			val json1 = JSONObject(req1.body.readUtf8())
			assertEquals("accept", json1.getString("action"))
			assertFalse(json1.has("title"))

			val r2 = UnloadSync.applyProposal(url, "tok-p", "p2", UnloadApplyProposalRequest(action = "reject"))
			assertTrue(r2 is UnloadSyncResult.Success)
			assertEquals("rejected", (r2 as UnloadSyncResult.Success).value.proposal.status)
			val req2 = server.takeRequest()
			assertEquals("/api/sync/unload/proposals/p2/apply", req2.path)
			assertEquals("reject", JSONObject(req2.body.readUtf8()).getString("action"))

			val r3 = UnloadSync.applyProposal(
				url,
				"tok-p",
				"p3",
				UnloadApplyProposalRequest(
					action = "modify",
					kind = "task",
					title = "Título editado",
					body = "Detalle editado",
					folderName = "Trabajo",
					due = "2026-12-31T09:00:00.000Z",
					projectId = "proj-2",
				),
			)
			assertTrue(r3 is UnloadSyncResult.Success)
			val v3 = (r3 as UnloadSyncResult.Success).value
			assertEquals("proj-2", v3.targetRef?.projectId)
			val req3 = server.takeRequest()
			assertEquals("/api/sync/unload/proposals/p3/apply", req3.path)
			val json3 = JSONObject(req3.body.readUtf8())
			assertEquals("modify", json3.getString("action"))
			assertEquals("task", json3.getString("kind"))
			assertEquals("Título editado", json3.getString("title"))
			assertEquals("Detalle editado", json3.getString("body"))
			assertEquals("Trabajo", json3.getString("folderName"))
			assertEquals("2026-12-31T09:00:00.000Z", json3.getString("due"))
			assertEquals("proj-2", json3.getString("projectId"))
		}
	}

	@Test
	fun handlesHttp401And500ErrorsAndUnlinkedState() = runBlocking {
		val store = createStore("unload-errors.json")
		assertTrue(UnloadSync.sync("", "", store) is UnloadSyncResult.NotLinked)
		assertTrue(
			UnloadSync.captureQuick("", "tok", UnloadCaptureRequest("op", "hola")) is UnloadSyncResult.NotLinked
		)

		MockWebServer().use { server ->
			val url = server.url("/").toString()
			server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))
			val sync401 = UnloadSync.sync(url, "bad-tok", store)
			assertTrue(sync401 is UnloadSyncResult.Error)
			assertEquals(401, (sync401 as UnloadSyncResult.Error).status)

			server.enqueue(MockResponse().setResponseCode(401))
			val cap401 = UnloadSync.captureQuick(url, "bad-tok", UnloadCaptureRequest("op-2", "hola"))
			assertTrue(cap401 is UnloadSyncResult.Error)
			assertEquals(401, (cap401 as UnloadSyncResult.Error).status)

			server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"Fallo interno en el servidor"}"""))
			val org500 = UnloadSync.organize(url, "tok", "ses-1")
			assertTrue(org500 is UnloadSyncResult.Error)
			assertEquals(500, (org500 as UnloadSyncResult.Error).status)
			assertEquals("Fallo interno en el servidor", org500.message)

			server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"Error al aplicar"}"""))
			val apply500 = UnloadSync.applyProposal(url, "tok", "p1", UnloadApplyProposalRequest("accept"))
			assertTrue(apply500 is UnloadSyncResult.Error)
			assertEquals(500, (apply500 as UnloadSyncResult.Error).status)
			assertEquals("Error al aplicar", apply500.message)
		}
	}
}
