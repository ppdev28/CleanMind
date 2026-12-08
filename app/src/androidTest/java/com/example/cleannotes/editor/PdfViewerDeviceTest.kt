package com.example.cleannotes.editor

import android.graphics.Color
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cleannotes.R
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.model.NoteFile
import com.example.cleannotes.presentation.ui.edit_note.NoteFileList
import com.example.cleannotes.presentation.ui.edit_note.PdfAttachmentViewer
import java.util.UUID
import org.junit.Rule
import org.junit.Test

class PdfViewerDeviceTest {
	@get:Rule
	val compose = createComposeRule()

	private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

	@Test
	fun attachmentOpensInAppAndRendersPagesWithZoomAndPageJump() = withAttachment(valid = true) { file ->
		compose.onNodeWithText(file.displayName).performClick()
		waitForPage(1)
		compose.onNodeWithContentDescription(context.getString(R.string.pdf_page_count, 1, 4))
			.performTouchInput {
				val distance = width / 10f
				val inner = Offset(distance, 0f)
				val outer = Offset(distance * 2.5f, 0f)
				pinch(
					start0 = center - inner, end0 = center - outer,
					start1 = center + inner, end1 = center + outer,
				)
			}
		compose.onNodeWithContentDescription(context.getString(R.string.pdf_zoom_out)).assertIsEnabled()
		compose.onNodeWithContentDescription("Restablecer zoom", substring = true).performClick()
		compose.onNodeWithContentDescription(context.getString(R.string.pdf_zoom_in)).performClick()
		compose.onNodeWithText(context.getString(R.string.pdf_zoom_level, 125)).assertIsDisplayed()
		compose.onNodeWithText(context.getString(R.string.pdf_page_count, 1, 4)).performClick()
		compose.onNodeWithText(context.getString(R.string.pdf_go_to_page_hint, 4)).performTextReplacement("4")
		compose.onNodeWithText(context.getString(R.string.pdf_go)).performClick()
		waitForPage(4)
		compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
		compose.onNodeWithText(file.displayName).assertIsDisplayed()
	}

	@Test
	fun invalidPdfShowsTheErrorAndKeepsTheExternalOpenOption() = withAttachment(valid = false) { file ->
		compose.onNodeWithText(file.displayName).performClick()
		val error = context.getString(R.string.pdf_open_error)
		compose.waitUntil(10_000) { compose.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty() }
		compose.onNodeWithText(error).assertIsDisplayed()
		compose.onNodeWithContentDescription(context.getString(R.string.pdf_open_externally)).assertIsDisplayed()
	}

	private fun waitForPage(page: Int) {
		val label = context.getString(R.string.pdf_page_count, page, 4)
		compose.waitUntil(10_000) {
			compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
		}
		compose.onNodeWithContentDescription(label).assertIsDisplayed()
	}

	private fun withAttachment(valid: Boolean, run: (NoteFile) -> Unit) {
		val file = NoteFiles.file(context, "${UUID.randomUUID()}.bin")
		try {
			if (valid) {
				val document = PdfDocument()
				try {
					for (number in 1..4) {
						val page = document.startPage(PdfDocument.PageInfo.Builder(360, 640, number).create())
						page.canvas.drawColor(if (number % 2 == 0) Color.LTGRAY else Color.WHITE)
						document.finishPage(page)
					}
					file.outputStream().use(document::writeTo)
				} finally {
					document.close()
				}
			} else {
				file.writeText("Not a PDF")
			}
			val attachment = NoteFile(file.name, "Documento de prueba.PDF", "application/octet-stream", file.length())
			compose.setContent {
				MaterialTheme {
					var opened by remember { mutableStateOf<NoteFile?>(null) }
					Column {
						NoteFileList(
							listOf(attachment),
							enabled = true,
							onError = { error(it) },
							onOpenPdf = { opened = it },
							onRemove = {},
						)
					}
					opened?.let { PdfAttachmentViewer(it) { opened = null } }
				}
			}
			run(attachment)
		} finally {
			file.delete()
		}
	}
}
