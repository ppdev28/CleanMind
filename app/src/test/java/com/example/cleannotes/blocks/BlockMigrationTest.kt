package com.example.cleannotes.blocks

import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.model.blocks.BlockType.*
import org.junit.Assert.*
import org.junit.Test

/** Representative notes written by every earlier version of the app. All content is fictitious. */
class BlockMigrationTest {
	private val complete =
		NoteDocument(
			text =
				"Salir sin prisa\nPasear por el parque 🌳 y café.\n\n• Libro\n• Agua\n  • Fría\n" +
					"1. Primero\n2. Segundo\n☐ Pendiente\n☑ Hecha",
			marks =
				listOf(
					TextMark(0, 15, "size", 180),
					TextMark(16, 22, "bold"),
					// Spans a line break: each line keeps its part.
					TextMark(40, 54, "italic"),
				),
			images = listOf("foto.jpg", "otra.jpg"),
			subtitle = "Cámara y río",
			pinned = true,
			archived = true,
			checklist = listOf(CheckItem("check-a", "Casilla", true), CheckItem("check-b", "Otra")),
			createdAt = 123L,
			reminder = ReminderConfig(456L, "Aviso"),
			files = listOf(NoteFile("a.bin", "Informe.pdf", "application/pdf", 12)),
			lineSpacing = 1.5f,
			paragraphSpacing = 8,
		)

	@Test
	fun everyLineChecklistAndImageBecomesABlockInTheSameOrder() {
		val blocks = complete.toBlockDocument().blocks!!
		assertEquals(
			listOf(
				HEADING1 to "Salir sin prisa",
				PARAGRAPH to "Pasear por el parque 🌳 y café.",
				PARAGRAPH to "",
				BULLET to "Libro",
				BULLET to "Agua",
				BULLET to "Fría",
				NUMBERED to "Primero",
				NUMBERED to "Segundo",
				CHECKLIST to "Pendiente",
				CHECKLIST to "Hecha",
				CHECKLIST to "Casilla",
				CHECKLIST to "Otra",
				IMAGE to "",
				IMAGE to "",
			),
			blocks.map { it.type to it.text },
		)
		assertEquals(listOf(false, true, true, false), blocks.drop(8).take(4).map { it.checked })
		assertEquals(1, blocks[5].depth)
		assertEquals(listOf("check-a", "check-b"), blocks.drop(10).take(2).map { it.id })
		assertEquals(
			listOf("foto.jpg", "otra.jpg"),
			blocks.takeLast(2).map { (it.content as BlockContent.Image).file },
		)
		assertEquals(listOf(1, 2), blocks.mapNotNull { BlockOps.numbers(blocks)[it.id] })
		assertEquals(blocks.size, blocks.map { it.id }.toSet().size)
	}

	@Test
	fun formattingFollowsItsCharacters() {
		val blocks = complete.toBlockDocument().blocks!!
		// The size of a whole line is expressed by the heading itself.
		assertTrue(blocks[0].marks.isEmpty())
		val paragraph = blocks[1]
		val bold = paragraph.marks.first { it.kind == MarkKind.BOLD }
		assertEquals("Pasear", paragraph.text.substring(bold.start, bold.end))
		val italics =
			blocks.flatMap { block ->
				block.marks
					.filter { it.kind == MarkKind.ITALIC }
					.map { block.text.substring(it.start, it.end) }
			}
		// Blank lines carry no style, and list markers are no longer characters.
		assertEquals(
			complete.text
				.substring(40, 54)
				.split('\n')
				.map { it.removePrefix("• ") }
				.filter { it.isNotEmpty() },
			italics,
		)
	}

	@Test
	fun metadataIsUntouchedAndTheBodyHasASingleSource() {
		val migrated = complete.toBlockDocument()
		assertEquals(
			complete.copy(
				text = "",
				marks = emptyList(),
				images = emptyList(),
				checklist = emptyList(),
				blocks = migrated.blocks,
			),
			migrated,
		)
		assertEquals(complete.imageNames, migrated.imageNames)
	}

	@Test
	fun noReadableContentIsLost() {
		val before = complete.plainText()
		val after = complete.toBlockDocument().plainText()
		val words = { text: String ->
			text.split(Regex("[^\\p{L}\\p{N}🌳]+")).filter { it.isNotEmpty() }.sorted()
		}
		assertEquals(words(before), words(after))
	}

	@Test
	fun conversionIsDeterministicAndIdempotent() {
		val first = complete.toBlockDocument()
		assertEquals(first, complete.toBlockDocument())
		assertSame(first, first.toBlockDocument())
		assertEquals(first, NoteDocument.decode(first.encode()).toBlockDocument())
	}

	@Test
	fun listNumbersThatDidNotStartAtOneAreKept() {
		val blocks =
			NoteDocument("9. Nueve\n10. Diez\nTexto\n4. Cuatro").toBlockDocument().blocks!!
		val numbers = BlockOps.numbers(blocks)
		assertEquals(listOf(9, 10, null, 4), blocks.map { numbers[it.id] })
		assertEquals(listOf(9, null, null, 4), blocks.map { it.properties.start })
	}

	@Test
	fun plainTextFromTheFirstVersionsIsNeverReadAsMarkup() {
		val document = NoteDocument.decode("<b>hola</b>\n# no es título").toBlockDocument()
		assertEquals(listOf("<b>hola</b>", "# no es título"), document.blocks!!.map { it.text })
		assertTrue(document.blocks!!.all { it.type == PARAGRAPH })
	}

	@Test
	fun theHistoricPrefixIsStillRead() {
		val old =
			NoteDocument.decode("\u001eCleanNotes:document:1\n{\"text\":\"Cuerpo antiguo\"}")
		assertEquals("Cuerpo antiguo", old.toBlockDocument().blocks!!.single().text)
	}

	@Test
	fun markdownNotesKeepHeadingsListsTasksQuotesCodeTablesAndLinks() {
		val source =
			"# Ciencia\n\n**Masa** y [energía](https://example.com)\n\n- [x] Medir\n- [ ] Repetir\n" +
				"  - Dentro\n\n> Una cita\n\n```kotlin\nval x = 1\n```\n\n---\n\n" +
				"| Magnitud | Unidad |\n| --- | --- |\n| Masa | kg |\n\n#### Detalle\n\n" +
				"[bad](javascript:alert) <script>alert(1)</script>"
		val document = NoteDocument(text = source, markdown = true, textAlignment = 2)
		val blocks = document.toBlockDocument().blocks!!
		assertEquals(
			listOf(
				HEADING1,
				PARAGRAPH,
				CHECKLIST,
				CHECKLIST,
				BULLET,
				QUOTE,
				CODE,
				DIVIDER,
				CODE,
				PARAGRAPH,
				PARAGRAPH,
			),
			blocks.map { it.type },
		)
		assertEquals("Masa y energía", blocks[1].text)
		assertEquals(
			"https://example.com",
			blocks[1].marks.single { it.kind == MarkKind.LINK }.url,
		)
		assertTrue(blocks[2].checked)
		assertEquals(1, blocks[4].depth)
		assertEquals("val x = 1", blocks[6].text)
		assertTrue(blocks[8].text.contains("kg"))
		assertTrue(blocks[10].text.contains("javascript:alert"))
		assertTrue(blocks[10].text.contains("<script>"))
		assertTrue(blocks[10].marks.none { it.kind == MarkKind.LINK })
	}

	@Test
	fun emptyAndAttachmentOnlyNotesRemainUsable() {
		val empty = NoteDocument().toBlockDocument()
		assertEquals(1, empty.blocks!!.size)
		assertTrue(empty.isEmpty)
		val files =
			NoteDocument(files = listOf(NoteFile("a.bin", "A.txt", "text/plain", 1)))
				.toBlockDocument()
		assertFalse(files.isEmpty)
		assertEquals("A.txt", files.files.single().displayName)
	}

	@Test
	fun duplicatedLegacyIdentifiersAreMadeUnique() {
		val document =
			NoteDocument(checklist = listOf(CheckItem("a", "uno"), CheckItem("a", "dos")))
				.toBlockDocument()
		assertEquals(2, document.blocks!!.map { it.id }.toSet().size)
		assertEquals(listOf("uno", "dos"), document.blocks!!.map { it.text })
	}

	@Test
	fun blockDocumentsRoundTripWithEveryTypeAndUseTheirOwnVersion() {
		val blocks =
			BlockType.entries.mapIndexed { index, type ->
				when (type) {
					DIVIDER -> dividerBlock(id = "$index")
					IMAGE -> imageBlock("foto.jpg", "$index")
					LINK -> linkBlock("https://example.com", "Ejemplo", "$index")
					NOTE_REFERENCE -> referenceBlock(3, 4, "Otra", "$index")
					else ->
						textBlock(
							"Texto $type",
							type,
							listOf(TextMark(0, 5, MarkKind.HIGHLIGHT)),
							id = "$index",
						)
				}
			}
		val document =
			NoteDocument(blocks = blocks, tags = listOf("idea"), createdAt = 1)
		val stored = document.encode()
		assertTrue(stored.startsWith("\u001eCleanMind:document:2\n"))
		assertEquals(document, NoteDocument.decode(stored))
		assertTrue(document.plainText().contains("#idea"))
		assertTrue(NoteDocument().encode().startsWith("\u001eCleanMind:document:1\n"))
	}

	@Test
	fun legacyIconsDoNotPreventReadingOrSavingTheRestOfTheNote() {
		val note = NoteDocument(
			subtitle = "Resumen",
			tags = listOf("idea"),
			blocks = listOf(textBlock("Texto", id = "a")),
		)
		val oldBlocks = note.encode().replaceFirst("{", """{"icon":"🌱",""")
		val oldPlain = "\u001eCleanMind:document:1\n" + """{"icon":"🌱","text":"Texto"}"""

		assertFalse(NoteDocument.isUnreadable(oldBlocks))
		assertEquals(note, NoteDocument.decode(oldBlocks))
		assertEquals(note.encode(), NoteDocument.decode(oldBlocks).encode())
		assertEquals("Texto", NoteDocument.decode(oldPlain).bodyText)
		assertTrue(NoteDocument.isUnreadable(oldBlocks.replaceFirst("{", """{"futureField":1,""")))
	}

	@Test
	fun damagedOrNewerDocumentsAreRecognisedAsUnreadable() {
		assertTrue(NoteDocument.isUnreadable("\u001eCleanMind:document:2\n{\"blocks\":[{"))
		assertTrue(NoteDocument.isUnreadable("\u001eCleanMind:document:9\n{}"))
		assertTrue(
			NoteDocument.isUnreadable("\u001eCleanMind:document:2\n{\"blocks\":[],\"new\":1}")
		)
		assertTrue(NoteDocument.isUnreadable("\u001eCleanMind:document:2\n{}"))
		assertFalse(NoteDocument.isUnreadable("Texto normal"))
		assertFalse(NoteDocument.isUnreadable(complete.encode()))
		assertFalse(NoteDocument.isUnreadable(complete.toBlockDocument().encode()))
	}
}
