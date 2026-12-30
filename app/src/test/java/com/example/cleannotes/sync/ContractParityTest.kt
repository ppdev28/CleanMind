package com.example.cleannotes.sync

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.WebPdfReference
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.blocks.MarkKind
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.study.StudyStatus
import com.example.cleannotes.unload.UnloadApplyProposalRequest
import com.example.cleannotes.unload.UnloadApplyProposalResponse
import com.example.cleannotes.unload.UnloadCaptureRequest
import com.example.cleannotes.unload.UnloadCaptureResponse
import com.example.cleannotes.unload.UnloadJson
import com.example.cleannotes.unload.UnloadOrganizeRequest
import com.example.cleannotes.unload.UnloadOrganizeResponse
import com.example.cleannotes.unload.UnloadStore
import com.example.cleannotes.unload.UnloadSync
import com.example.cleannotes.unload.UnloadSyncRequest
import com.example.cleannotes.unload.UnloadSyncResponse
import com.example.cleannotes.unload.UnloadSyncResult
import com.example.cleannotes.workspace.BoardColor
import com.example.cleannotes.workspace.CardPriority
import com.example.cleannotes.workspace.ColumnFormat
import com.example.cleannotes.workspace.DocumentAnnotation
import com.example.cleannotes.workspace.DocumentItem
import com.example.cleannotes.workspace.DocumentLibrary
import com.example.cleannotes.workspace.DocumentReading
import com.example.cleannotes.workspace.DocumentServer
import com.example.cleannotes.workspace.SheetEvaluator
import com.example.cleannotes.workspace.WorkspaceJson
import com.example.cleannotes.workspace.WorkspaceRequest
import com.example.cleannotes.workspace.WorkspaceResponse
import com.example.cleannotes.workspace.WorkspaceStore
import com.example.cleannotes.workspace.exchange
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class ContractParityTest {
	@get:Rule val folder = TemporaryFolder()
	private val context get() = RuntimeEnvironment.getApplication()

	private fun fixtureText(name: String): String =
		requireNotNull(javaClass.getResourceAsStream("/contracts/$name")) {
			"Missing golden contract fixture: /contracts/$name"
		}.bufferedReader(Charsets.UTF_8).use { it.readText() }

	@Test
	fun syncPairFixtureMatchesPairNowAndPersistence() = runBlocking {
		val fixture = JSONObject(fixtureText("sync-pair.json"))
		val requestJson = fixture.getJSONObject("request")
		val responseJson = fixture.getJSONObject("response")
		val stateFile = File(context.noBackupFilesDir, "cleanmind-sync.json")
		stateFile.delete()
		SyncEngine.tokenStore.delete(context)
		try {
			MockWebServer().use { server ->
				server.enqueue(
					MockResponse()
						.setResponseCode(200)
						.setHeader("Content-Type", "application/json")
						.setBody(responseJson.toString())
				)
				val paired = SyncEngine.pairNow(
					context = context,
					urls = server.url("/").toString(),
					code = requestJson.getString("code"),
					onPaired = {},
				)
				assertTrue(paired)
				assertEquals(responseJson.getString("deviceId"), SyncEngine.configuredDeviceId(context))
				assertEquals(responseJson.getString("token"), SyncEngine.linkedConfig(context)?.second)

				val recorded = server.takeRequest()
				assertEquals("/api/sync/pair", recorded.path)
				val sent = JSONObject(recorded.body.readUtf8())
				assertEquals(requestJson.getString("code"), sent.getString("code"))
				assertTrue(sent.has("name"))
			}
		} finally {
			stateFile.delete()
			SyncEngine.tokenStore.delete(context)
		}
	}

	@Test
	fun syncExchangeFixtureMatchesNotesDocumentsAcknowledgementsAndRemap() {
		val fixture = JSONObject(fixtureText("sync-exchange.json"))
		val req = fixture.getJSONObject("request")
		val res = fixture.getJSONObject("response")

		assertEquals(1, req.getInt("protocol"))
		assertEquals(1, req.getInt("studyProtocol"))
		assertEquals(1, req.getJSONArray("identities").length())
		assertEquals(4, req.getJSONArray("changes").length())

		assertEquals("3a1c5e70-9b2d-4f8a-8c6e-1d2e3f4a5b6c", res.getString("studyScope"))

		val acks = res.getJSONArray("acknowledgements")
		assertEquals(4, acks.length())
		val normalAck = acks.getJSONObject(0)
		assertEquals("note-block-1", normalAck.getString("key"))
		assertEquals(13, normalAck.getInt("serverId"))
		assertFalse(normalAck.optBoolean("conflict"))

		val conflictAck = acks.getJSONObject(3)
		assertEquals("note-conflict-1", conflictAck.getString("key"))
		assertEquals(12, conflictAck.getInt("serverId"))
		assertTrue(conflictAck.optBoolean("conflict"))
		assertTrue(conflictAck.has("conflictId"))
		assertEquals(15, conflictAck.getInt("conflictId"))

		val notes = res.getJSONArray("notes")
		assertEquals(6, notes.length())

		val tombstone = notes.getJSONObject(1)
		assertEquals(11, tombstone.getInt("id"))
		assertTrue(tombstone.optBoolean("deleted"))
		assertEquals(3, tombstone.getInt("revision"))

		val blockNote = notes.getJSONObject(3)
		val blockContent = blockNote.getString("content")
		assertFalse(NoteDocument.isUnreadable(blockContent))
		val decodedBlock = NoteDocument.decode(blockContent)
		assertEquals("Resumen técnico", decodedBlock.subtitle)
		assertTrue(decodedBlock.pinned)
		assertEquals(listOf("arquitectura", "sync"), decodedBlock.tags)
		assertEquals(3, decodedBlock.blocks?.size)
		assertEquals(setOf(10), decodedBlock.referencedNoteIds)
		val remapped = SyncEngine.remap(blockContent, mapOf(10 to 99))
		assertEquals(setOf(99), NoteDocument.decode(remapped).referencedNoteIds)

		val reminderNote = notes.getJSONObject(4)
		assertTrue(reminderNote.getBoolean("isReminder"))
		assertEquals("", reminderNote.optString("folderName"))
		val decodedReminder = NoteDocument.decode(reminderNote.getString("content"))
		assertFalse(decodedReminder.reminderCompleted)
		assertEquals(1767171600000L, decodedReminder.reminder?.at)
		assertEquals("week", decodedReminder.reminder?.repeatUnit)
		assertEquals(15, decodedReminder.reminder?.snoozeMinutes)
	}

	@Test
	fun syncStudyFixtureMatchesStudySyncDtosAndRoomExchange() = runBlocking {
		val root = Json.parseToJsonElement(fixtureText("sync-study.json")).jsonObject
		val req = StudySyncJson.decodeFromString<StudySyncRequest>(root.getValue("request").toString())
		val resJson = root.getValue("response").toString()
		val res = StudySyncJson.decodeFromString<StudySyncResponse>(resJson)

		assertEquals(1, req.protocol)
		assertEquals(1, req.changes.size)
		assertEquals("nb-systems-101", req.changes.single().id)
		assertEquals(0, res.conflicts)
		assertEquals(1, res.notebooks.size)
		val notebook = res.notebooks.single()
		assertEquals(
			listOf(StudyStatus.STUDYING, StudyStatus.PENDING, StudyStatus.REVIEWED),
			notebook.topics.map { StudyStatus.valueOf(it.status.uppercase(Locale.ROOT)) },
		)

		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()
		try {
			db.noteDao.insertNote(NoteEntity(id = 1, title = "Nota 10", content = "C10", timestamp = 100L))
			db.noteDao.insertNote(NoteEntity(id = 2, title = "Nota 13", content = "C13", timestamp = 200L))
			val bindings = JSONObject()
				.put("1", JSONObject().put("serverId", 10).put("createdAt", 100L))
				.put("2", JSONObject().put("serverId", 13).put("createdAt", 200L))
			val conflicts = StudySync(db, "scope-parity", bindings).exchange(
				request = { resJson.toByteArray(Charsets.UTF_8) },
				canApply = { true },
			)
			assertEquals(0, conflicts)
			val stored = StudyRepository(db).observeNotebooks().first().single()
			assertEquals("Sistemas Distribuidos", stored.name)
			assertEquals(listOf(StudyStatus.STUDYING, StudyStatus.PENDING, StudyStatus.REVIEWED), stored.topics.map { it.status })
			assertEquals(listOf(1), stored.topics[0].notes.map { it.noteId })
			assertEquals(listOf(2), stored.topics[2].notes.map { it.noteId })
		} finally {
			db.close()
		}
	}

	@Test
	fun syncWorkspaceFixtureMatchesWorkspaceDtosAndExchange() = runBlocking {
		val root = Json.parseToJsonElement(fixtureText("sync-workspace.json")).jsonObject
		val req = WorkspaceJson.decodeFromString<WorkspaceRequest>(root.getValue("request").toString())
		val resJson = root.getValue("response").toString()
		val res = WorkspaceJson.decodeFromString<WorkspaceResponse>(resJson)
		val unchangedReq = WorkspaceJson.decodeFromString<WorkspaceRequest>(root.getValue("unchangedRequest").toString())
		val unchangedResJson = root.getValue("unchangedResponse").toString()
		val unchangedRes = WorkspaceJson.decodeFromString<WorkspaceResponse>(unchangedResJson)

		assertNull(req.etag)
		assertEquals(1, req.protocol)
		assertEquals(2, req.changes.size)

		assertEquals(0, res.conflicts)
		assertEquals(1, res.rejected.size)
		assertEquals("sheet-invalid-99", res.rejected.single().id)
		assertFalse(res.unchanged)

		val project = res.projects.single()
		assertEquals("proj-roadmap-1", project.id)
		assertEquals(listOf(BoardColor.SLATE, BoardColor.BLUE, BoardColor.PURPLE, BoardColor.GREEN), project.columns.map { it.color })
		val card = project.cards.single()
		assertEquals(CardPriority.HIGH, card.priority)
		assertEquals("2027-01-15", card.dueDate)
		assertEquals(13, card.noteId)
		assertEquals("blk-check-1", card.noteBlockId)

		val sheet = res.sheets.single()
		assertEquals(listOf(ColumnFormat.TEXT, ColumnFormat.CURRENCY), sheet.columns.map { it.format })
		assertEquals(12.5, SheetEvaluator(sheet.tracked().value).value("B3"))

		val doc = res.documents.single()
		assertEquals("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d", doc.id)
		assertTrue(doc.favorite)
		assertEquals(listOf(10, 13), doc.relatedNoteIds)
		assertEquals(2, doc.annotationCount)
		assertEquals(3, doc.reading?.page)
		assertEquals(1.25, doc.reading?.zoom ?: 0.0, 0.0001)

		assertEquals(res.etag, unchangedReq.etag)
		assertTrue(unchangedRes.unchanged)
		assertEquals(res.scope, unchangedRes.scope)

		val storeScope = CoroutineScope(Job() + Dispatchers.IO)
		try {
			val store = WorkspaceStore(File(folder.root, "workspace-parity.json"), storeScope)
			store.ready()
			val replies = ArrayDeque(listOf(resJson, resJson, unchangedResJson))
			val firstResult = store.exchange { replies.removeFirst().toByteArray(Charsets.UTF_8) }
			assertEquals(0, firstResult.conflicts)
			assertEquals(listOf("Nombre de hoja no válido."), firstResult.rejected)
			assertEquals(1, store.ready().liveProjects.size)
			assertEquals(1, store.ready().liveSheets.size)
			assertEquals(1, store.ready().documents.size)

			val secondResult = store.exchange { replies.removeFirst().toByteArray(Charsets.UTF_8) }
			assertEquals(0, secondResult.conflicts)
			assertTrue(secondResult.rejected.isEmpty())
		} finally {
			storeScope.cancel()
		}
	}

	@Test
	fun syncDocumentsFixtureMatchesDocumentLibraryParsers() = runBlocking {
		val root = Json.parseToJsonElement(fixtureText("sync-documents.json")).jsonObject
		val docJson = root.getValue("document").toString()
		val readingJson = root.getValue("reading").toString()
		val annotationsJson = root.getValue("annotations").toString()

		val doc = WorkspaceJson.decodeFromString<DocumentItem>(docJson)
		val reading = WorkspaceJson.decodeFromString<DocumentReading>(readingJson)
		val annotations = WorkspaceJson.decodeFromString<List<DocumentAnnotation>>(annotationsJson)

		assertEquals("especificacion-arquitectura.pdf", doc.name)
		assertEquals(12, doc.pageCount)
		assertEquals(listOf("arquitectura", "referencia"), doc.tags)
		assertEquals(listOf(10, 13), doc.relatedNoteIds)
		assertEquals(reading, doc.reading)
		assertEquals(2, annotations.size)
		assertEquals("highlight", annotations[0].type)
		assertEquals(13, annotations[0].noteId)
		assertEquals(1, annotations[0].rectangles.size)
		assertEquals("bookmark", annotations[1].type)
		assertNull(annotations[1].noteId)

		val storeScope = CoroutineScope(Job() + Dispatchers.IO)
		try {
			val store = WorkspaceStore(File(folder.root, "docs-parity.json"), storeScope)
			store.ready()
			val fakeServer = object : DocumentServer {
				override suspend fun request(route: String, method: String, body: String?): String = when {
					method == "PUT" && route == doc.id -> docJson
					method == "GET" && route == "${doc.id}/annotations" -> annotationsJson
					else -> "{}"
				}

				override suspend fun download(id: String, target: File): Boolean = false
			}
			val library = DocumentLibrary(context, store, fakeServer)
			library.setFavorite(doc.id, true)
			val loadedAnnotations = library.annotations(doc.id)
			assertEquals(2, loadedAnnotations.size)
			assertEquals(listOf(3, 7), loadedAnnotations.map { it.page })
		} finally {
			storeScope.cancel()
		}
	}

	@Test
	fun syncUnloadFixtureMatchesAllUnloadDtosAndClient() = runBlocking {
		val root = Json.parseToJsonElement(fixtureText("sync-unload.json")).jsonObject

		val syncReq = UnloadJson.decodeFromString<UnloadSyncRequest>(root.getValue("syncRequest").toString())
		val syncResJson = root.getValue("syncResponse").toString()
		val syncRes = UnloadJson.decodeFromString<UnloadSyncResponse>(syncResJson)
		val capReq = UnloadJson.decodeFromString<UnloadCaptureRequest>(root.getValue("captureRequest").toString())
		val capRes = UnloadJson.decodeFromString<UnloadCaptureResponse>(root.getValue("captureResponse").toString())
		val orgReq = UnloadJson.decodeFromString<UnloadOrganizeRequest>(root.getValue("organizeRequest").toString())
		val orgRes = UnloadJson.decodeFromString<UnloadOrganizeResponse>(root.getValue("organizeResponse").toString())
		val unavailableJson = root.getValue("organizeUnavailableError").toString()
		val applyReq = UnloadJson.decodeFromString<UnloadApplyProposalRequest>(root.getValue("applyProposalRequest").toString())
		val applyResJson = root.getValue("applyProposalResponse").toString()
		val applyRes = UnloadJson.decodeFromString<UnloadApplyProposalResponse>(applyResJson)

		assertEquals(1, syncReq.protocol)
		assertEquals(1, syncReq.sessions.size)
		assertEquals(1, syncReq.thoughts.size)
		assertEquals(5, syncRes.revision)
		assertEquals(1, syncRes.conflicts.size)
		assertEquals("thought-stale-2", syncRes.conflicts.single().id)
		assertEquals(3, syncRes.conflicts.single().serverRevision)
		assertTrue(syncRes.ai.configured && syncRes.ai.enabled)

		assertEquals("2026-12-30T09:10:00.000Z", capReq.createdAt)
		assertEquals("thought-2", capRes.thought.id)
		assertEquals(2, capRes.pendingCount)

		assertEquals("Agrupa por prioridad técnica", orgReq.prompt)
		assertEquals("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d", orgRes.analysis.id)
		assertEquals(1, orgRes.analysis.clusters.size)
		assertEquals(1, orgRes.analysis.connections.size)
		assertEquals(1, orgRes.analysis.proposals.size)
		assertEquals(1, orgRes.analysis.clarifications.size)
		assertEquals("organized", orgRes.session?.status)

		assertEquals("accept", applyReq.action)
		assertEquals("Trabajo", applyReq.folderName)
		assertEquals("accepted", applyRes.proposal.status)
		assertEquals("note", applyRes.targetRef?.type)
		assertEquals("16", applyRes.targetRef?.id)
		assertEquals("16", applyRes.proposal.targetRef?.id)

		val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
		val storeScope = CoroutineScope(Job() + Dispatchers.IO)
		try {
			val store = UnloadStore(db, File(folder.root, "unload-parity.json"), storeScope)
			store.ready()
			// Seed a local thought matching the fixture's conflict ID to verify conflict persistence in Room + Outbox.
			db.unloadDao.upsertThought(
				com.example.cleannotes.unload.UnloadThoughtEntity(
					id = "thought-stale-2",
					sessionId = "unload-sess-1",
					operationId = "op-stale-2",
					text = "Stale local thought",
					originalText = "Stale local thought",
					contentHash = "stale-hash",
					dirty = true,
				)
			)
			MockWebServer().use { server ->
				server.enqueue(MockResponse().setResponseCode(200).setBody(syncResJson))
				server.enqueue(MockResponse().setResponseCode(503).setBody(unavailableJson))
				server.enqueue(MockResponse().setResponseCode(200).setBody(applyResJson))
				val url = server.url("/").toString()

				val synced = UnloadSync.sync(url, "tok-parity", store)
				assertTrue(synced is UnloadSyncResult.Success)
				assertTrue("thought-stale-2" in store.ready().dirtyThoughtIds)
				assertEquals(SyncOutboxStatus.CONFLICT, db.syncOutboxDao.getByOperationId("op-stale-2")?.status)

				val unavailable = UnloadSync.organize(url, "tok-parity", "unload-sess-1")
				assertTrue(unavailable is UnloadSyncResult.AiUnavailable)
				val unavail = unavailable as UnloadSyncResult.AiUnavailable
				assertEquals("La IA del servidor no está configurada o está desactivada.", unavail.message)
				assertNotNull(unavail.ai)
				assertFalse(unavail.ai!!.configured)
				assertEquals("gemini-3.5-flash-lite", unavail.ai.model)

				val applied = UnloadSync.applyProposal(url, "tok-parity", applyRes.proposal.id, applyReq)
				assertTrue(applied is UnloadSyncResult.Success)
				assertEquals("16", (applied as UnloadSyncResult.Success).value.targetRef?.id)
			}
		} finally {
			storeScope.cancel()
			db.close()
		}
	}

	@Test
	fun noteDocumentV2FixtureDecodesAndRoundTripsCleanly() {
		val rawJson = fixtureText("note-document-v2.json")
		val wrapped = "\u001eCleanMind:document:2\n$rawJson"

		assertFalse(NoteDocument.isUnreadable(wrapped))
		val doc = NoteDocument.decode(wrapped)

		assertEquals("Documento canónico de bloques v2", doc.subtitle)
		assertTrue(doc.pinned)
		assertFalse(doc.archived)
		assertFalse(doc.reminderCompleted)
		assertEquals(1767096000000L, doc.createdAt)
		assertEquals(listOf("arquitectura", "contratos", "v2"), doc.tags)
		assertEquals(1.4f, doc.lineSpacing, 0.0001f)
		assertEquals(0, doc.textAlignment)
		assertEquals(8, doc.paragraphSpacing)

		val reminder = requireNotNull(doc.reminder)
		assertEquals(1767171600000L, reminder.at)
		assertEquals("Repasar decisiones antes del sprint", reminder.message)
		assertEquals("week", reminder.repeatUnit)
		assertEquals(1, reminder.interval)
		assertTrue(reminder.sound)
		assertTrue(reminder.vibrate)
		assertTrue(reminder.highPriority)
		assertEquals(10, reminder.snoozeMinutes)

		val blocks = requireNotNull(doc.blocks)
		assertEquals(4, blocks.size)
		assertEquals(BlockType.HEADING1, blocks[0].type)
		assertEquals("Plan de contrato compartido", blocks[0].text)

		assertEquals(BlockType.PARAGRAPH, blocks[1].type)
		assertEquals(3, blocks[1].marks.size)
		assertEquals(MarkKind.BOLD, blocks[1].marks[0].kind)
		assertEquals("https://example.org/spec", blocks[1].marks[1].url)
		assertEquals(MarkKind.REFERENCE, blocks[1].marks[2].kind)
		assertEquals(10, blocks[1].marks[2].value)
		assertEquals(setOf(10), doc.referencedNoteIds)

		assertEquals(BlockType.CHECKLIST, blocks[2].type)
		assertTrue(blocks[2].checked)

		assertEquals(BlockType.LINK, blocks[3].type)
		val link = blocks[3].content as BlockContent.Link
		val pdfRef = WebPdfReference.parse(link.url)
		assertNotNull(pdfRef)
		assertEquals("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d", pdfRef!!.id)
		assertEquals(3, pdfRef.page)

		assertEquals(1, doc.checklist.size)
		assertEquals("chk-legacy-1", doc.checklist.single().id)
		assertEquals(1, doc.files.size)
		assertEquals("attachment-20261230-sample.pdf", doc.files.single().name)
		assertTrue(doc.files.single().isPdf)
		assertTrue(doc.images.isEmpty())

		val reencoded = doc.encode()
		assertTrue(reencoded.startsWith("\u001eCleanMind:document:2\n"))
		assertEquals(doc, NoteDocument.decode(reencoded))
	}
}
