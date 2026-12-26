package com.example.cleannotes.workspace

import android.app.Application
import com.example.cleannotes.presentation.spaces.SearchKind
import com.example.cleannotes.presentation.spaces.SpacesState
import com.example.cleannotes.presentation.spaces.search
import com.example.cleannotes.presentation.spaces.searchIndex
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class WorkspaceTest {
	@get:Rule val folder = TemporaryFolder()
	private val scopes = mutableListOf<CoroutineScope>()

	private fun store(name: String = "workspace.json") =
		WorkspaceStore(File(folder.root, name), CoroutineScope(Job() + Dispatchers.IO).also(scopes::add))

	@After fun stop() = scopes.forEach { it.cancel() }

	/** The web's side of the exchange, reduced to what the phone relies on. */
	private class Web(var scope: String = "casa") {
		val projects = linkedMapOf<String, JSONObject>()
		val requests = mutableListOf<JSONObject>()
		var reject: String? = null
		var whileAnswering: () -> Unit = {}

		fun put(id: String, name: String, revision: Int) {
			projects[id] = JSONObject(WorkspaceJson.encodeToString(Project(name))).put("id", id).put("revision", revision)
				.put("createdAt", "2026-01-01T00:00:00.000Z").put("updatedAt", "2026-01-01T00:00:00.000Z")
		}

		fun answer(bytes: ByteArray): ByteArray {
			val request = JSONObject(bytes.decodeToString()).also(requests::add)
			val changes = request.getJSONArray("changes")
			var conflicts = 0
			val rejected = JSONArray()
			for (i in 0 until changes.length()) {
				val change = changes.getJSONObject(i)
				val id = change.getString("id")
				val current = projects[id]
				val base = change.getInt("baseRevision")
				if (id == reject) {
					rejected.put(JSONObject().put("kind", "project").put("id", id).put("error", "No válido."))
					continue
				}
				if (change.optBoolean("deleted")) {
					if (current?.getInt("revision") == base) projects.remove(id) else conflicts++
					continue
				}
				val name = change.getJSONObject("value").getString("name")
				if ((current?.getInt("revision") ?: 0) == base) put(id, name, base + 1)
				else { conflicts++; put("$id-copia", "$name (conflicto)", 1) }
			}
			whileAnswering()
			whileAnswering = {}
			return JSONObject().put("scope", scope).put("etag", projects.toString().hashCode().toString())
				.put("conflicts", conflicts).put("rejected", rejected).put("projects", JSONArray(projects.values.toList()))
				.put("sheets", JSONArray()).put("documents", JSONArray()).toString().toByteArray()
		}
	}

	private fun WorkspaceStore.names() = state.value!!.liveProjects.map { it.value.name }.toSet()

	@Test
	fun keepsWorkOfflineAcrossRestartsAndSetsADamagedFileAside() = runBlocking {
		val first = store()
		first.ready()
		val id = first.addProject(Project("Casa"))
		first.updateProject(id) { it.withCard(BoardCard("c", "todo", "Pintar")) }
		first.flush()
		assertEquals("Pintar", store().ready().project(id)!!.value.cards.single().title)

		File(folder.root, "workspace.json").writeText("{no")
		assertTrue(store().ready().projects.isEmpty())
		assertEquals("{no", folder.root.listFiles()!!.single { it.name.endsWith(".damaged") }.readText())
	}

	@Test
	fun sendsNewWorkOnceAndTakesWhatChangedOnTheWeb() = runBlocking {
		val web = Web().apply { put("web", "De la web", 3) }
		val phone = store()
		phone.ready()
		val id = phone.addProject(Project("Del móvil"))
		assertEquals(WorkspaceResult(), phone.exchange(web::answer))
		assertEquals(setOf("De la web", "Del móvil"), phone.names())
		// The first request only asks which library this is.
		assertEquals(0, web.requests[0].getJSONArray("changes").length())
		assertEquals(id, web.requests[1].getJSONArray("changes").getJSONObject(0).getString("id"))
		phone.exchange(web::answer)
		assertEquals(0, web.requests.last().getJSONArray("changes").length())

		web.put("web", "Renombrado", 4)
		web.projects.remove(id)
		phone.exchange(web::answer)
		assertEquals(setOf("Renombrado"), phone.names())
	}

	@Test
	fun anEditDuringTheExchangeIsKeptAndSentAgainstTheAcceptedRevision() = runBlocking {
		val web = Web()
		val phone = store()
		phone.ready()
		val id = phone.addProject(Project("Uno"))
		phone.exchange(web::answer)
		phone.updateProject(id) { it.copy(name = "Dos") }
		web.whileAnswering = { phone.updateProject(id) { it.copy(name = "Tres") } }
		phone.exchange(web::answer)
		assertEquals(setOf("Tres"), phone.names())
		assertEquals(WorkspaceResult(), phone.exchange(web::answer))
		assertEquals("Tres", web.projects[id]!!.getString("name"))
		assertEquals(1, web.projects.size)
	}

	@Test
	fun bothSidesOfAConflictSurvive() = runBlocking {
		val web = Web()
		val phone = store()
		phone.ready()
		val id = phone.addProject(Project("Base"))
		phone.exchange(web::answer)
		web.put(id, "En la web", 2)
		phone.updateProject(id) { it.copy(name = "En el móvil") }
		assertEquals(1, phone.exchange(web::answer).conflicts)
		assertEquals(setOf("En la web", "En el móvil (conflicto)"), phone.names())
	}

	@Test
	fun rejectedWorkStaysAndDeletionsArriveEvenIfTheCreationAnswerWasLost() = runBlocking {
		val web = Web()
		val phone = store()
		phone.ready()
		val id = phone.addProject(Project("Raro"))
		web.reject = id
		assertEquals(listOf("No válido."), phone.exchange(web::answer).rejected)
		assertEquals(setOf("Raro"), phone.names())
		web.reject = null
		runCatching { phone.exchange { web.answer(it); error("sin red") } }
		assertEquals(1, web.projects.size)
		phone.deleteProject(id)
		phone.exchange(web::answer)
		phone.exchange(web::answer)
		assertTrue(web.projects.isEmpty())
		assertTrue(phone.state.value!!.projects.isEmpty())
	}

	@Test
	fun pairingWithAnotherLibraryStartsRecordsOverAndTheSameOneDoesNot() = runBlocking {
		val phone = store()
		phone.ready()
		val home = Web()
		val id = phone.addProject(Project("Viaje"))
		phone.exchange(home::answer)
		phone.serverChanged()
		phone.exchange(home::answer)
		assertEquals(0, home.requests.last().getJSONArray("changes").length())

		val work = Web("trabajo")
		phone.serverChanged()
		assertEquals(0, phone.exchange(work::answer).conflicts)
		assertEquals("Viaje", work.projects[id]!!.getString("name"))
	}

	@Test
	fun theBoardMovesCardsAsTheWebDoes() {
		val board = Project("P", cards = listOf(BoardCard("a", "todo", "A"), BoardCard("b", "todo", "B"), BoardCard("c", "done", "C")))
		assertEquals(1, board.doneCount)
		val moved = board.toggleDone("a")
		assertEquals(listOf("C", "A"), moved.cardsIn("done").map { it.title })
		assertEquals("todo", moved.toggleDone("a").cards.last().columnId)
		assertEquals(listOf("B", "A"), board.shiftCard("a", 1).cardsIn("todo").map { it.title })
		assertEquals(board, board.shiftCard("a", -1))
		assertEquals(setOf("progress"), board.withoutColumn("todo").cards.filter { it.id != "c" }.map { it.columnId }.toSet())
		assertEquals("todo", board.withCard(BoardCard("d", "gone", "D")).cards.last().columnId)
	}

	@Test
	fun aRowFormFillsTheTableAndCarriesItsFormulas() {
		val sheet = SheetTemplate.DEBTS.sheet("Deudas")
		assertEquals((0..6).toList(), sheet.formColumns)
		assertEquals(1, sheet.nextFormRow())
		var filled = sheet.withFormRow(1, mapOf(0 to "Ana", 3 to "50", 4 to "20"))
		assertEquals(2, filled.nextFormRow())
		assertEquals("30,00 €", SheetEvaluator(filled).display(5, 1).replace(' ', ' '))
		// Past the rows the template came with, the sheet grows and so do its formulas.
		filled = filled.withFormRow(40, mapOf(0 to "Ana", 3 to "10", 4 to ""))
		assertEquals(41, filled.rows)
		assertEquals("=SI(D41=\"\";\"\";D41-E41)", filled.raw(5, 40))
		assertEquals("40,00 €", SheetEvaluator(filled).display(9, 3).replace(' ', ' '))
		assertEquals(listOf("Ana"), filled.suggestions(0))
	}

	@Test
	fun sheetEditsStayWithinWhatTheWebAccepts() {
		val sheet = SheetTemplate.BLANK.sheet("H").withCell(0, 0, "x").withCell(1, 1, "=A1")
		assertEquals("=A2", sheet.insertRows(0).raw(1, 2))
		assertEquals("=#REF!", sheet.deleteRow(0).raw(1, 0))
		assertEquals(sheet.columns.size + 1, sheet.insertColumn(1).columns.size)
		assertSame(sheet, sheet.withCell(99, 0, "fuera"))
		val pasted = sheet.paste(0, 49, "a\tb\nc\td")
		assertEquals(51, pasted.rows)
		assertEquals("d", pasted.raw(1, 50))
		assertEquals("Tengo; 1,5", sheet.paste(2, 2, "Tengo; 1,5").raw(2, 2))
		assertEquals("=SUMA(A1:A3)", closeFormula("=SUMA(A1:A3"))
		assertEquals("=\"(\"", closeFormula("=\"(\""))
		assertTrue(acceptsReference("=SUMA(", 6))
		assertFalse(acceptsReference("=A1", 3))
		assertFalse(acceptsReference("hola(", 5))
		assertEquals("ab", "ab😀".clip(3))
	}

	@Test
	fun searchCoversEverySpaceIgnoringAccentsAndRanksTitlesFirst() {
		fun <T> tracked(id: String, value: T) = Tracked(id, value, createdAt = isoNow(), updatedAt = isoNow())
		val state = SpacesState(
			Workspace(
				projects = listOf(tracked("p", Project("Reforma", cards = listOf(BoardCard("c", "todo", "Elegir lámpara"))))),
				sheets = listOf(tracked("s", Sheet("Gastos", 5, true, List(2) { SheetColumn() }, mapOf("A1" to "Lámpara", "B1" to "=1")))),
				documents = listOf(DocumentItem("d", "lampara.pdf", "application/pdf", 10)),
			),
		)
		val index = searchIndex(emptyList(), emptyList(), state)
		assertEquals(listOf("document-d", "card-p/c", "sheet-s"), search(index, "LÁMPARA", null).map { it.key })
		assertEquals(listOf("sheet-s"), search(index, "lampara", SearchKind.SHEETS).map { it.key })
		assertTrue(search(index, "nada", null).isEmpty())
	}

	@Test
	fun documentsAreCachedAndServerReasonsReachTheUser() = runBlocking {
		val store = store()
		store.ready()
		val id = "3a80a8a6-6b15-44c3-9012-a94a24a974d9"
		val item = DocumentItem(id, "Informe.pdf", "application/pdf", 4)
		store.change { it.copy(documents = listOf(item)) }
		var downloads = 0
		val server = object : DocumentServer {
			override suspend fun request(route: String, method: String, body: String?): String? {
				if (route == "$id/annotations") throw com.example.cleannotes.sync.SyncEngine.SyncHttpException(409, "Motivo de la web.")
				assertEquals("""{"favorite":true}""", body)
				return WorkspaceJson.encodeToString(item.copy(favorite = true))
			}

			override suspend fun download(id: String, target: File): Boolean {
				downloads++
				target.writeText("%PDF")
				return true
			}
		}
		val library = DocumentLibrary(RuntimeEnvironment.getApplication(), store, server)
		assertEquals("%PDF", library.file(item).readText())
		library.file(item)
		assertEquals(1, downloads)
		library.setFavorite(id, true)
		assertTrue(store.state.value!!.documents.single().favorite)
		assertEquals("Motivo de la web.", runCatching { library.annotations(id) }.exceptionOrNull()?.message)
	}

	@Test
	fun thumbnailsAreMadeOnceAndSpareTheConnection() = kotlinx.coroutines.runBlocking {
		val context = RuntimeEnvironment.getApplication()
		var downloads = 0
		var online = true
		val server = object : DocumentServer {
			override suspend fun request(route: String, method: String, body: String?): String? = "{}"
			override suspend fun download(id: String, target: File): Boolean {
				downloads++
				if (!online) throw java.io.IOException("offline")
				target.writeText("%PDF")
				return true
			}
		}
		val library = DocumentLibrary(context, WorkspaceStore(context), server)
		var pages = 0
		var page: android.graphics.Bitmap? = android.graphics.Bitmap.createBitmap(1200, 1600, android.graphics.Bitmap.Config.ARGB_8888)
		fun thumbnails() = DocumentThumbnails(context, library) { pages++; page }
		fun item(end: Int, size: Long = 100, type: String = "application/pdf") =
			DocumentItem("aaaaaaaa-0000-0000-0000-%012d".format(end), "a.pdf", type, size)
		val first = thumbnails()
		assertNull(first.loaded(item(1)))
		assertEquals(480, first.load(item(1))!!.height)
		assertNotNull(first.loaded(item(1)))
		// Another start of the app finds it made.
		assertNotNull(thumbnails().load(item(1)))
		assertEquals(1 to 1, downloads to pages)
		assertNull(first.load(item(2, 9L * 1024 * 1024)))
		assertNull(first.load(item(3, type = "text/plain")))
		assertEquals(1, downloads)
		// One with nothing to show is not tried again.
		page = null
		repeat(2) { assertNull(first.load(item(4))) }
		assertEquals(2 to 2, downloads to pages)
		online = false
		assertNull(first.load(item(5)))
		assertNull(first.load(item(6)))
		assertEquals(3, downloads)
		online = true
		library.delete(item(1).id)
		assertFalse(File(context.cacheDir, "thumbnails/${item(1).id}.jpg").exists())
	}
}
