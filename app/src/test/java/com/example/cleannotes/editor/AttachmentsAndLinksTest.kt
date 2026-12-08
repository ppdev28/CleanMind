package com.example.cleannotes.editor

import android.app.Application
import androidx.core.content.FileProvider
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.data.links.LinkPreviews
import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.noteLinkPreviewUrls
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditorController
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AttachmentsAndLinksTest {
	@Test
	fun attachedFilesRoundTripAndTextUndoKeepsThem() {
		val file = NoteFile("test.bin", "Informe.pdf", "application/pdf", 100)
		var saved = NoteDocument(text = "Ciencia", files = listOf(file))
		assertEquals(saved, NoteDocument.decode(saved.encode()))
		assertTrue(NoteDocument.plainText(saved.encode()).contains("Informe.pdf"))
		val editor = BlockEditorController(saved)
		editor.onChange = { saved = it }
		val id = editor.blocks.single().id
		editor.focusChanged(id, true)
		editor.selectionChanged(id, 0, 7)
		editor.format(MarkKind.BOLD)
		editor.undo()
		assertEquals(listOf(file), saved.files)
	}

	@Test
	fun importsAnIndependentPrivateCopyAndRejectsPathTraversal() = runBlocking {
		val context = RuntimeEnvironment.getApplication()
		val source = File(
			context.cacheDir,
			"exports/sample.txt"
		).apply { parentFile!!.mkdirs(); writeText("Ciencia") }
		val uri = FileProvider.getUriForFile(context, "${context.packageName}.images", source)
		val saved = NoteFiles.import(context, uri)
		source.delete(); assertEquals("Ciencia", NoteFiles.file(context, saved.name).readText())
		assertEquals("sample.txt", saved.displayName)
		assertThrows(IllegalArgumentException::class.java) { NoteFiles.file(context, "../private.bin") }
		Unit
	}

	@Test
	fun onlyAddressesWithoutAnInlineLinkOrLinkBlockGetPreviews() {
		val inlineUrl = "https://example.com/product"
		val cardUrl = "https://example.com/card"
		val label = "www.example.org"
		val bare = "https://example.com/plain"
		val blocks = listOf(
			textBlock(
				"$label y $bare",
				marks = listOf(TextMark(0, label.length, MarkKind.LINK, url = inlineUrl)),
			),
			linkBlock(cardUrl),
			textBlock("https://example.com/code", BlockType.CODE),
		)
		assertEquals(listOf(bare), noteLinkPreviewUrls(inlineUrl, cardUrl, blocks))
	}

	@Test
	fun linksAreDeduplicatedAndMetadataIsParsedWithoutExecutingHtml() {
		val urls =
			LinkPreviews.urls("Mira https://example.com/a. y www.example.org y https://example.com/a. javascript:bad")
		assertEquals(listOf("https://example.com/a", "https://www.example.org"), urls)
		val preview = LinkPreviews.parse(
			urls.first(),
			"<title>Base</title><meta property='og:title' content='Ciencia &amp; luz'><meta name='description' content='Una idea breve'><script>bad()</script>"
		)
		assertEquals("Ciencia & luz", preview.title); assertEquals(
			"Una idea breve",
			preview.description
		)
	}
}
