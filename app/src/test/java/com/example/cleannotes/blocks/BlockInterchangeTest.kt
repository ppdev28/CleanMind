package com.example.cleannotes.blocks

import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.model.blocks.BlockType.*
import org.junit.Assert.*
import org.junit.Test

/** Pasting and copying: Markdown, HTML and plain text. */
class BlockInterchangeTest {
	private val sample =
		listOf(
			textBlock("Plan", HEADING1),
			textBlock(
				"Texto con negrita y enlace",
				marks =
					listOf(
						TextMark(10, 17, MarkKind.BOLD),
						TextMark(20, 26, MarkKind.LINK, url = "https://example.com"),
					),
			),
			textBlock("Uno", BULLET),
			textBlock("Dentro", BULLET, depth = 1),
			textBlock("Hecho", CHECKLIST, checked = true),
			textBlock("Cita", QUOTE),
			textBlock("val a = \"<x>\"", CODE),
			dividerBlock(),
		)

	private fun shape(blocks: List<Block>) =
		blocks.map { listOf(it.type, it.text, it.depth, it.checked, it.marks) }

	@Test
	fun markdownCopiedFromTheEditorPastesBackWithTheSameStructure() {
		val markdown = BlockText.markdown(sample)
		assertTrue(markdown.contains("**negrita**"))
		assertEquals(shape(sample), shape(MarkdownBlocks.parse(markdown)))
	}

	@Test
	fun htmlCopiedFromTheEditorPastesBackWithTheSameStructure() {
		val html = BlockText.html(sample)
		assertTrue(html.contains("&lt;x&gt;"))
		assertEquals(shape(sample), shape(HtmlBlocks.parse(html)))
	}

	@Test
	fun htmlFromOtherAppsKeepsFormattingAndIgnoresActiveContent() {
		val blocks =
			HtmlBlocks.parse(
				"<html><head><style>p{}</style></head><body><h2>Título</h2>" +
					"<p dir=\"ltr\">Hola <span style=\"font-weight: 700\">mundo</span><br>\n" +
					"segunda <em>línea</em></p><script>alert(1)</script>" +
					"<ol><li><p>uno</p><ul><li>dos</li></ul></li></ol>" +
					"<a href=\"javascript:bad()\">peligro</a> <img src=\"https://x.test/a.png\" alt=\"foto\">" +
					"</body></html>"
			)
		assertEquals(
			listOf("Título", "Hola mundo", "segunda línea", "uno", "dos", "peligro foto"),
			blocks.map { it.text },
		)
		assertEquals(
			listOf(HEADING2, PARAGRAPH, PARAGRAPH, NUMBERED, BULLET, PARAGRAPH),
			blocks.map { it.type },
		)
		assertEquals(1, blocks[4].depth)
		assertEquals("mundo", blocks[1].marks.single().let { blocks[1].text.substring(it.start, it.end) })
		assertTrue(blocks.last().marks.isEmpty())
	}

	@Test
	fun ordinaryTextIsNotMistakenForMarkdown() {
		listOf(
				"Una línea\nOtra línea",
				"2 * 3 * 4 = 24",
				"ruta/del/archivo y snake_case_name",
				"precio #1 del mes - rebajado",
			)
			.forEach { assertFalse(it, MarkdownBlocks.looksLikeMarkdown(it)) }
		listOf("# Título", "- uno\n- dos", "1. uno", "> cita", "texto **fuerte**", "[a](https://a.es)")
			.forEach { assertTrue(it, MarkdownBlocks.looksLikeMarkdown(it)) }
	}

	@Test
	fun plainProjectionIsReadable() {
		assertEquals(
			"Plan\nTexto con negrita y enlace\n• Uno\n  • Dentro\n☑ Hecho\nCita\nval a = \"<x>\"\n———",
			BlockText.plain(sample),
		)
	}

	@Test
	fun overlappingStylesAlwaysProduceNestedTags() {
		val block =
			textBlock(
				"abcdef",
				marks = listOf(TextMark(0, 4, MarkKind.BOLD), TextMark(2, 6, MarkKind.ITALIC)),
			)
		assertEquals("<p><b>ab<i>cd</i></b><i>ef</i></p>", BlockText.html(listOf(block)))
	}

	@Test
	fun addressesAreCompletedOnlyWhenTheyCanBeOpened() {
		assertEquals("https://example.com", normalizedUrl(" example.com "))
		assertEquals("mailto:a@example.com", normalizedUrl("a@example.com"))
		assertEquals("http://example.com/a", normalizedUrl("http://example.com/a"))
		listOf("", "hola", "javascript:alert(1)", "file:///etc/passwd", "dos palabras.com")
			.forEach { assertNull(it, normalizedUrl(it)) }
	}
}
