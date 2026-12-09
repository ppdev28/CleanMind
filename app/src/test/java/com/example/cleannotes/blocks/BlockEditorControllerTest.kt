package com.example.cleannotes.blocks

import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.model.blocks.BlockType.*
import com.example.cleannotes.presentation.ui.edit_note.EditorContext
import com.example.cleannotes.presentation.ui.edit_note.NoteTarget
import com.example.cleannotes.presentation.ui.edit_note.blocks.*
import org.junit.Assert.*
import org.junit.Test

/** Drives the editor as the native views do. */
internal class Editor(initial: NoteDocument = NoteDocument()) {
	var now = 0L
	private var next = 0
	val changes = mutableListOf<NoteDocument>()
	val requests = mutableListOf<BlockRequest>()
	val controller =
		BlockEditorController(initial, clock = { now }, newId = { "n${next++}" }).also {
			it.onChange = changes::add
			it.onRequest = requests::add
		}

	val blocks
		get() = controller.blocks

	val texts
		get() = blocks.map { it.text }

	val types
		get() = blocks.map { it.type }

	fun place(index: Int, start: Int, end: Int = start) {
		val id = blocks[index].id
		controller.focusChanged(id, true)
		controller.selectionChanged(id, start, end)
	}

	/** Types one character at a time at the cursor, as a keyboard does. */
	fun type(value: String, index: Int? = null) {
		if (index != null) place(index, blocks[index].text.length)
		value.forEach { char ->
			val block = controller.activeBlock!!
			val at = controller.selection.start
			val text = StringBuilder(block.text).insert(at, char).toString()
			val marks = Marks.replace(block.marks, at, at, 1)
			now += 50
			if (char == '\n' && block.type != CODE)
				controller.newlines(block.id, text, marks, at, 1) { listOf(textBlock(it)) }
			else controller.textChanged(block.id, text, marks, at + 1, at, 0, char.toString())
		}
	}
}

private fun document(vararg blocks: Block) = NoteDocument(blocks = blocks.toList())

class BlockEditorControllerTest {
	private fun block(text: String, type: BlockType = PARAGRAPH, id: String = text) =
		textBlock(text, type, id = id)

	private class Field : BlockHandle {
		var shown: Block? = null
		var cursor: Int? = null

		override fun show(block: Block) {
			shown = block
		}

		override fun focus(start: Int, end: Int): Boolean {
			cursor = start
			return true
		}
	}

	@Test
	fun theFieldBeingWrittenFollowsTheCursorToTheNewLine() {
		val editor = Editor(document(block("manana", id = "a")))
		val field = Field()
		editor.controller.attach("a", field)
		editor.place(0, 6)
		editor.controller.enter("a", 6, 6)
		// No other field has to appear before the keyboard can go on.
		val next = editor.blocks[1].id
		assertEquals(next, field.shown?.id)
		assertEquals(0, field.cursor)
		assertNull(editor.controller.focusRequest)
		assertEquals("a", editor.controller.rowKey(next))
		assertNotEquals("a", editor.controller.rowKey("a"))
		// Joining them again keeps the same field.
		assertTrue(editor.controller.backspaceAtStart(next))
		assertEquals("a", field.shown?.id)
		assertEquals(6, field.cursor)
		assertEquals("a", editor.controller.rowKey("a"))
		assertEquals(listOf("manana"), editor.texts)
	}

	@Test
	fun openingAnOlderNoteWritesNothing() {
		val stored = NoteDocument("Texto", images = listOf("a.jpg"))
		val editor = Editor(stored)
		assertEquals(listOf(PARAGRAPH, IMAGE), editor.types)
		editor.place(0, 5)
		assertTrue(editor.changes.isEmpty())
		editor.type("s")
		assertNotNull(editor.changes.last().blocks)
		editor.controller.undo()
		// Back to what was opened: nothing is left to convert.
		assertSame(stored, editor.changes.last())
	}

	@Test
	fun undoRemovesTypingByWordsAndRedoRestoresIt() {
		val editor = Editor()
		editor.type("hola mundo", 0)
		editor.controller.undo()
		assertEquals(listOf("hola "), editor.texts)
		editor.controller.undo()
		assertEquals(listOf(""), editor.texts)
		assertFalse(editor.controller.canUndo)
		editor.controller.redo()
		editor.controller.redo()
		assertEquals(listOf("hola mundo"), editor.texts)
		assertFalse(editor.controller.canRedo)
	}

	@Test
	fun aPauseStartsANewUndoStep() {
		val editor = Editor()
		editor.type("uno", 0)
		editor.now += 5_000
		editor.type("dos")
		editor.controller.undo()
		assertEquals(listOf("uno"), editor.texts)
	}

	@Test
	fun enterAndBackspaceMoveTheCursorBetweenBlocks() {
		val editor = Editor()
		editor.type("uno\ndos", 0)
		assertEquals(listOf("uno", "dos"), editor.texts)
		editor.place(1, 0)
		assertTrue(editor.controller.backspaceAtStart(editor.blocks[1].id))
		assertEquals(listOf("unodos"), editor.texts)
		assertEquals(TextSelection(3, 3), editor.controller.selection)
		assertEquals(editor.blocks[0].id, editor.controller.activeId)
		assertFalse(editor.controller.backspaceAtStart(editor.blocks[0].id))
	}

	@Test
	fun lineBreaksFromTheKeyboardClipboardBecomeBlocks() {
		val editor = Editor(document(block("ab", id = "a")))
		editor.controller.focusChanged("a", true)
		editor.controller.newlines("a", "a1\n2b", emptyList(), 1, 3) { value ->
			value.split('\n').map { textBlock(it) }
		}
		assertEquals(listOf("a1", "2b"), editor.texts)
		editor.controller.undo()
		assertEquals(listOf("ab"), editor.texts)
	}

	@Test
	fun markdownShortcutsTransformAndBackspaceBringsTheCharactersBack() {
		mapOf(
				"# " to HEADING1,
				"## " to HEADING2,
				"### " to HEADING3,
				"- " to BULLET,
				"1. " to NUMBERED,
				"[] " to CHECKLIST,
				"> " to QUOTE,
				"```" to CODE,
			)
			.forEach { (typed, type) ->
				val editor = Editor()
				editor.type(typed, 0)
				assertEquals(typed, type, editor.blocks.single().type)
				assertEquals(typed, "", editor.blocks.single().text)
				assertTrue(editor.controller.backspaceAtStart(editor.blocks.single().id))
				assertEquals(typed, PARAGRAPH, editor.blocks.single().type)
				assertEquals(typed, typed, editor.blocks.single().text)
			}
	}

	@Test
	fun threeDashesBecomeASeparatorFollowedByALine() {
		val editor = Editor()
		editor.type("---", 0)
		assertEquals(listOf(DIVIDER, PARAGRAPH), editor.types)
		assertEquals(editor.blocks[1].id, editor.controller.activeId)
		editor.controller.undo()
		assertEquals("---", editor.blocks.single().text)
	}

	@Test
	fun shortcutsApplyOnlyToWhatIsBeingTypedInAParagraph() {
		val editor = Editor(document(block("#", CODE, "c")))
		editor.type(" ", 0)
		assertEquals("# ", editor.blocks.single().text)
		val heading = Editor(document(block("-", HEADING1, "h")))
		heading.type(" ", 0)
		assertEquals(HEADING1, heading.blocks.single().type)
		val middle = Editor(document(block("a #", id = "m")))
		middle.type(" ", 0)
		assertEquals("a # ", middle.blocks.single().text)
		val pasted = Editor()
		pasted.place(0, 0)
		pasted.controller.paste(pasted.blocks[0].id, 0, 0, listOf(textBlock("# literal")))
		assertEquals("# literal", pasted.blocks.single().text)
	}

	@Test
	fun theSlashMenuFiltersAndTurnsAnEmptyLineIntoTheChosenBlock() {
		val editor = Editor()
		editor.type("/", 0)
		assertEquals(SlashCommands.all.size, editor.controller.suggestions().size)
		editor.type("tod")
		val matches = editor.controller.suggestions() as List<*>
		assertEquals(CHECKLIST, (matches.first() as Suggestion.Command).command.type)
		assertTrue(editor.controller.enter(editor.blocks[0].id, 4, 4))
		assertEquals(CHECKLIST, editor.blocks.single().type)
		assertEquals("", editor.blocks.single().text)
		assertNull(editor.controller.trigger)
	}

	@Test
	fun everyDocumentedCommandIsFound() {
		mapOf(
				"text" to PARAGRAPH,
				"heading" to HEADING1,
				"todo" to CHECKLIST,
				"bullet" to BULLET,
				"numbered" to NUMBERED,
				"toggle" to TOGGLE,
				"quote" to QUOTE,
				"callout" to CALLOUT,
				"divider" to DIVIDER,
				"code" to CODE,
				"image" to IMAGE,
				"link" to LINK,
				"título" to HEADING1,
				"CÓDIGO" to CODE,
			)
			.forEach { (query, type) ->
				assertEquals(query, type, SlashCommands.search(query).first().type)
			}
		assertTrue(SlashCommands.search("inexistente").isEmpty())
	}

	@Test
	fun aCommandAfterTextKeepsItAndAddsTheBlockBelow() {
		val editor = Editor()
		editor.type("Plan /quote", 0)
		editor.controller.choose()
		assertEquals(listOf("Plan ", ""), editor.texts)
		assertEquals(listOf(PARAGRAPH, QUOTE), editor.types)
		editor.controller.undo()
		assertEquals(listOf("Plan /quote"), editor.texts)
	}

	@Test
	fun addressesAndPathsOpenNoMenu() {
		listOf("http://", "https://a.es/b", "a/b", "10/2", "ruta ./").forEach { value ->
			val editor = Editor()
			editor.type(value, 0)
			assertNull(value, editor.controller.trigger)
		}
		val divided = Editor()
		divided.type("10 / ", 0)
		assertNull(divided.controller.trigger)
		val path = Editor()
		path.type("en /home/", 0)
		assertNull(path.controller.trigger)
		val code = Editor(document(block("", CODE, "c")))
		code.type("/", 0)
		assertNull(code.controller.trigger)
	}

	@Test
	fun theMenuIsControlledFromTheKeyboard() {
		val editor = Editor()
		editor.type("/", 0)
		val id = editor.blocks[0].id
		editor.controller.key(id, EditorKey.DOWN)
		editor.controller.key(id, EditorKey.DOWN)
		editor.controller.key(id, EditorKey.UP)
		assertEquals(1, editor.controller.menuIndex)
		editor.controller.key(id, EditorKey.ESCAPE)
		assertNull(editor.controller.trigger)
		assertEquals("/", editor.blocks[0].text)
		editor.type("a")
		assertNull(editor.controller.trigger)
	}

	@Test
	fun theMenuClosesWhenTheCursorLeavesItsText() {
		val editor = Editor(document(block("hola ", id = "a")))
		editor.type("/he", 0)
		assertNotNull(editor.controller.trigger)
		editor.controller.selectionChanged("a", 1, 1)
		assertNull(editor.controller.trigger)
	}

	@Test
	fun mediaCommandsAskForWhatTheyNeedAfterRemovingTheQuery() {
		listOf(
				"/image" to BlockRequest.IMAGE,
				"/link" to BlockRequest.LINK,
				"/note" to BlockRequest.NOTE,
			)
			.forEach { (typed, request) ->
				val editor = Editor()
				editor.type(typed, 0)
				editor.controller.choose()
				assertEquals(listOf(request), editor.requests)
				assertEquals("", editor.blocks.single().text)
			}
	}

	private val targets =
		EditorContext(
			loaded = true,
			notes =
				listOf(
					NoteTarget(4, "CoreOps", 40),
					NoteTarget(5, "Compras", 50),
					NoteTarget(6, "Aviso", 60, isReminder = true),
				),
		)

	@Test
	fun mentionsSearchNotesAndStoreTheirIdentity() {
		val editor = Editor()
		editor.controller.updateContext(targets)
		editor.type("Investigar @co", 0)
		val found = editor.controller.suggestions().map { (it as Suggestion.Note).target.title }
		assertEquals(listOf("CoreOps", "Compras"), found)
		editor.controller.choose()
		val block = editor.blocks.single()
		assertEquals("Investigar @CoreOps ", block.text)
		val mark = block.marks.single()
		assertEquals(MarkKind.REFERENCE, mark.kind)
		assertEquals(4, mark.value)
		assertEquals(40L, mark.target)
		assertEquals("@CoreOps", block.text.substring(mark.start, mark.end))
		editor.type(".")
		assertEquals("Investigar @CoreOps .", editor.blocks.single().text)
	}

	@Test
	fun studyNotesAreHiddenFromGeneralPickersButExistingReferencesStillResolve() {
		val editor = Editor()
		val study = NoteTarget(7, "Curso", 70, isStudyNote = true)
		val context = targets.copy(notes = targets.notes + study)

		editor.controller.updateContext(context)
		assertTrue(editor.controller.notes("Curso").isEmpty())
		assertEquals(study, context.target(7, 70))

		editor.controller.updateContext(context.copy(inStudy = true))
		assertEquals(listOf(study), editor.controller.notes("Curso"))
	}

	@Test
	fun mailAddressesAndUnknownNamesAreJustText() {
		val editor = Editor()
		editor.controller.updateContext(targets)
		editor.type("persona@co", 0)
		assertNull(editor.controller.trigger)
		editor.type(" @zzz ")
		assertNull(editor.controller.trigger)
		assertEquals("persona@co @zzz ", editor.texts.single())
	}

	@Test
	fun referencesFollowRenamesWithoutMarkingTheNoteAsChanged() {
		val stored =
			document(
				textBlock(
					"Ver @CoreOps hoy",
					marks = listOf(TextMark(4, 12, MarkKind.REFERENCE, 4, target = 40)),
					id = "a",
				),
				referenceBlock(5, 50, "Compras", "b"),
			)
		val editor = Editor(stored)
		editor.controller.updateContext(
			targets.copy(
				notes =
					listOf(NoteTarget(4, "Plataforma de datos", 40), NoteTarget(5, "Lista", 50))
			)
		)
		assertEquals("Ver @Plataforma de datos hoy", editor.blocks[0].text)
		assertEquals(TextMark(4, 24, MarkKind.REFERENCE, 4, target = 40), editor.blocks[0].marks.single())
		assertEquals("Lista", (editor.blocks[1].content as BlockContent.NoteReference).title)
		assertTrue(editor.changes.isEmpty())
	}

	@Test
	fun aReusedIdentifierIsNotTheDeletedNote() {
		val stored =
			document(
				textBlock(
					"@Antigua",
					marks = listOf(TextMark(0, 8, MarkKind.REFERENCE, 4, target = 1)),
					id = "a",
				)
			)
		val editor = Editor(stored)
		editor.controller.updateContext(targets)
		assertEquals("@Antigua", editor.texts.single())
		assertNull(targets.target(4, 1))
		assertNotNull(targets.target(4, 40))
	}

	@Test
	fun thePickerWritesInlineOrAsABlock() {
		val editor = Editor()
		editor.controller.updateContext(targets)
		editor.place(0, 0)
		editor.controller.reference(targets.notes[0])
		assertEquals(listOf(NOTE_REFERENCE, PARAGRAPH), editor.types)
		editor.type("Ver")
		editor.controller.reference(targets.notes[1])
		assertEquals("Ver @Compras ", editor.texts[1])
		assertEquals(setOf(4, 5), editor.controller.document.referencedNoteIds)
	}

	@Test
	fun formattingAppliesToTheSelectionOrTheWholeBlock() {
		val editor = Editor(document(block("Hola mundo", id = "a")))
		editor.place(0, 0, 4)
		editor.controller.format(MarkKind.BOLD)
		assertEquals(listOf(TextMark(0, 4, MarkKind.BOLD)), editor.blocks[0].marks)
		assertTrue(MarkKind.BOLD in editor.controller.activeKinds)
		editor.place(0, 5, 10)
		assertTrue(editor.controller.activeKinds.isEmpty())
		editor.place(0, 3)
		editor.controller.format(MarkKind.ITALIC)
		assertEquals(10, editor.blocks[0].marks.first { it.kind == MarkKind.ITALIC }.end)
		editor.place(0, 1, 3)
		editor.controller.clearFormat()
		assertEquals(
			listOf(0 to 1, 3 to 4),
			editor.blocks[0].marks.filter { it.kind == MarkKind.BOLD }.map { it.start to it.end },
		)
		editor.controller.undo()
		editor.controller.undo()
		editor.controller.undo()
		assertTrue(editor.blocks[0].marks.isEmpty())
	}

	@Test
	fun linksAreAddedEditedAndRemoved() {
		val editor = Editor(document(block("Ver web", id = "a")))
		editor.place(0, 4, 7)
		editor.controller.link("https://example.com", "web")
		val link = editor.blocks[0].marks.single()
		assertEquals(TextMark(4, 7, MarkKind.LINK, url = "https://example.com"), link)
		editor.place(0, 5)
		assertEquals(link, editor.controller.activeLink)
		editor.controller.link("https://example.org", "sitio")
		assertEquals("Ver sitio", editor.texts[0])
		assertEquals("https://example.org", editor.blocks[0].marks.single().url)
		editor.controller.removeLink()
		assertTrue(editor.blocks[0].marks.isEmpty())
		assertEquals("Ver sitio", editor.texts[0])
		val empty = Editor()
		empty.place(0, 0)
		empty.controller.link("https://example.com")
		assertEquals(listOf(LINK, PARAGRAPH), empty.types)
	}

	@Test
	fun codeIsLeftByEnteringAnEmptyLastLine() {
		val editor = Editor(document(block("val x = 1", CODE, "c")))
		editor.place(0, 9)
		assertFalse(editor.controller.enter("c", 9, 9))
		editor.type("\n")
		assertTrue(editor.controller.enter("c", 10, 10))
		assertEquals(listOf("val x = 1", ""), editor.texts)
		assertEquals(listOf(CODE, PARAGRAPH), editor.types)
		editor.place(0, 9)
		editor.type("\n\n")
		assertEquals("val x = 1", editor.texts[0])
	}

	@Test
	fun tasksTogglesAndSelectionOperationsCanBeUndone() {
		val editor =
			Editor(
				document(
					block("t", TOGGLE),
					textBlock("hijo", CHECKLIST, depth = 1, id = "h"),
					block("a"),
					block("b"),
				)
			)
		editor.controller.toggleChecked("h")
		assertTrue(editor.blocks[1].checked)
		editor.controller.toggleCollapsed("t")
		assertEquals(listOf("t", "a", "b"), BlockOps.visible(editor.blocks).map { it.id })
		editor.controller.startSelection("a")
		editor.controller.toggleSelected("b")
		editor.controller.move(up = true)
		assertEquals(listOf("a", "b", "t", "h"), editor.blocks.map { it.id })
		editor.controller.duplicate()
		assertEquals(6, editor.blocks.size)
		editor.controller.delete()
		assertEquals(4, editor.blocks.size)
		editor.controller.undo()
		editor.controller.undo()
		editor.controller.undo()
		editor.controller.undo()
		assertEquals(listOf("t", "h", "a", "b"), editor.blocks.map { it.id })
		assertFalse(editor.blocks[1].checked)
	}

	@Test
	fun dragAndDropReordersAndPersists() {
		val editor = Editor(document(block("a"), block("b"), block("c")))
		editor.controller.drop("c", "a")
		assertEquals(listOf("c", "a", "b"), editor.changes.last().blocks!!.map { it.id })
		editor.controller.startSelection("c")
		editor.controller.toggleSelected("a")
		editor.controller.drop("a", null)
		assertEquals(listOf("b", "c", "a"), editor.blocks.map { it.id })
	}

	@Test
	fun cursorKeysCrossBlocksAndSkipHiddenOnes() {
		val editor =
			Editor(
				document(block("uno", id = "a"), dividerBlock(id = "d"), block("dos", id = "b"))
			)
		editor.place(0, 3)
		assertTrue(editor.controller.key("a", EditorKey.RIGHT, CursorEdges(atEnd = true)))
		assertEquals("b", editor.controller.activeId)
		assertEquals(0, editor.controller.selection.start)
		assertTrue(editor.controller.key("b", EditorKey.UP, CursorEdges(firstLine = true)))
		assertEquals(3, editor.controller.selection.start)
		assertFalse(editor.controller.key("a", EditorKey.UP, CursorEdges(firstLine = true)))
	}

	@Test
	fun dictationAndImagesAreOrdinaryEdits() {
		val editor = Editor(document(block("Hola mundo", id = "a"), imageBlock("a.jpg", "i")))
		editor.place(0, 5, 10)
		editor.controller.insertText("ciencia")
		assertEquals("Hola ciencia", editor.texts[0])
		editor.controller.insert(imageBlock("b.jpg", "j"), after = "a")
		assertEquals(listOf(PARAGRAPH, IMAGE, PARAGRAPH, IMAGE).size, editor.blocks.size)
		editor.controller.undo()
		editor.controller.undo()
		assertEquals(listOf("Hola mundo", ""), editor.texts)
		assertEquals("a.jpg", (editor.blocks[1].content as BlockContent.Image).file)
	}

	@Test
	fun detailsOutsideTheBodySurviveUndo() {
		val editor = Editor(document(block("Texto", id = "a")))
		editor.type("!", 0)
		editor.controller.update { it.copy(subtitle = "Resumen", pinned = true, tags = listOf("x")) }
		editor.controller.undo()
		assertEquals("Texto", editor.texts.single())
		assertEquals("Resumen", editor.controller.document.subtitle)
		assertTrue(editor.controller.document.pinned)
		assertEquals(listOf("x"), editor.controller.document.tags)
	}

	@Test
	fun theCursorWaitsUntilTheViewExists() {
		val editor = Editor()
		editor.type("a\n", 0)
		val request = editor.controller.focusRequest!!
		assertEquals(editor.blocks[1].id, request.caret.blockId)
		val shown = mutableListOf<String>()
		var ready = false
		editor.controller.attach(
			request.caret.blockId,
			object : BlockHandle {
				override fun show(block: Block) {
					shown += block.id
				}

				override fun focus(start: Int, end: Int) = ready
			},
		)
		editor.controller.deliver(request)
		assertEquals(request, editor.controller.focusRequest)
		ready = true
		editor.controller.deliver(request)
		assertNull(editor.controller.focusRequest)
		assertEquals(request.caret.blockId, shown.last())
	}
}
