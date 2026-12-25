package com.example.cleannotes.share

import android.app.Application
import android.content.Intent
import android.net.Uri
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.testing.FakeNoteRepository
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShareTest {
	private val context = RuntimeEnvironment.getApplication()
	private val repository = FakeNoteRepository()
	private val a = Uri.parse("content://other.app/a.pdf")
	private val b = Uri.parse("content://other.app/b.txt")

	@Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

	@After fun reset() = Dispatchers.resetMain()

	private fun model(content: SharedContent) = ShareViewModel(context, repository).apply { receive(content) }

	private fun until(what: String, condition: () -> Boolean) {
		val end = System.currentTimeMillis() + 5_000
		while (!condition()) {
			assertTrue("Timed out: $what", System.currentTimeMillis() < end)
			Thread.sleep(10)
		}
	}

	private fun saved(action: ShareViewModel.((Int) -> Unit) -> Unit, model: ShareViewModel): Note {
		var id: Int? = null
		model.action { id = it }
		until("saving, ${model.state.value}") { id != null }
		assertNull(model.state.value)
		return repository.notes.getValue(id!!)
	}

	private fun attachments() = File(context.filesDir, "note_files").listFiles().orEmpty().size

	@Test
	fun readsWhatOtherAppsSend() {
		val page = SharedContent.received(
			Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Una\n página").putExtra(Intent.EXTRA_TEXT, "https://example.com/a")
		)!!
		assertEquals("Una página", page.subject)
		assertEquals("https://example.com/a", page.text.toString())
		assertEquals("Hola", SharedContent.received(Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Hola"))!!.text.toString())
		val several = SharedContent.received(
			Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(
				Intent.EXTRA_STREAM, arrayListOf(a, Uri.parse("file:///data/data/com.example.cleannotes/databases/notes"), b),
			)
		)!!
		assertEquals(listOf(a, b), several.files)
		assertNull(SharedContent.received(Intent(Intent.ACTION_SEND)))
		assertNull(SharedContent.received(Intent(Intent.ACTION_MAIN)))
	}

	@Test
	fun handsTheContentToTheWindowOfTheApp() {
		val sent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, a).putExtra(Intent.EXTRA_TEXT, "Factura")
		val activity = Robolectric.buildActivity(ShareActivity::class.java, sent).create().get()
		assertTrue(activity.isFinishing)
		val intent = shadowOf(activity).nextStartedActivity
		assertEquals(com.example.cleannotes.MainActivity::class.java.name, intent.component!!.className)
		assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
		assertEquals(a, intent.clipData!!.getItemAt(0).uri)
		assertEquals(SharedContent("", "Factura", listOf(a)), SharedContent.forwarded(intent))
		assertNull(SharedContent.forwarded(Intent(Intent.ACTION_MAIN)))
	}

	@Test
	fun aPageBecomesANoteWithItsLink() {
		val note = saved({ createNote(it) }, model(SharedContent("Receta de pan", "https://example.com/pan")))
		assertEquals("Receta de pan", note.title)
		val block = note.document.blocks!!.single()
		assertEquals(BlockContent.Link("https://example.com/pan", "Receta de pan"), block.content)
	}

	@Test
	fun textKeepsItsLines() {
		val note = saved({ createNote(it) }, model(SharedContent(text = "Primera\nSegunda")))
		assertEquals("Primera", note.title)
		assertEquals("Primera\nSegunda", note.document.bodyText)
	}

	@Test
	fun addsToTheEndOfAnExistingNoteWithoutLosingAnything() {
		repository.notes[4] = Note(4, "Compra", NoteDocument(text = "• Pan\n☐ Leche", tags = listOf("casa")).encode(), 1, folderId = 2)
		repository.publish()
		shadowOf(context.contentResolver).registerInputStream(b, ByteArrayInputStream("hola".toByteArray()))
		val model = model(SharedContent("Ideas", "Huevos", listOf(b)))
		until("notes") { model.state.value!!.notes.size == 1 }
		val note = saved({ addTo(4, it) }, model)
		assertEquals("Compra", note.title)
		assertEquals(2, note.folderId)
		assertEquals(listOf("casa"), note.document.tags)
		assertEquals(listOf("Pan", "Leche", "Ideas", "Huevos"), note.document.blocks!!.map { it.text })
		assertEquals(BlockType.CHECKLIST, note.document.blocks!![1].type)
		assertEquals(4L, note.document.files.single().size)
	}

	@Test
	fun aFailureKeepsTheChoiceOpenAndLeavesNoFiles() {
		val before = attachments()
		shadowOf(context.contentResolver).registerInputStream(a, ByteArrayInputStream(ByteArray(10)))
		shadowOf(context.contentResolver).registerInputStreamSupplier(b) { throw SecurityException("gone") }
		val model = model(SharedContent(files = listOf(a, b)))
		model.createNote { fail() }
		until("error") { model.state.value?.error != null }
		assertNull(model.state.value!!.busy)
		assertTrue(repository.notes.isEmpty())
		assertEquals(before, attachments())
	}

	@Test
	fun dismissingForgetsTheContent() {
		val model = model(SharedContent(text = "Secreto"))
		model.dismiss()
		model.createNote { fail() }
		assertNull(model.state.value)
		assertTrue(repository.notes.isEmpty())
	}
}
