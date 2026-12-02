package com.example.cleannotes.blocks

import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.model.blocks.BlockType.*
import org.junit.Assert.*
import org.junit.Test

private var counter = 0

private fun ids(): () -> String = { "new-${counter++}" }

private fun b(id: String, text: String = id, type: BlockType = PARAGRAPH, depth: Int = 0) =
	textBlock(text, type, depth = depth, id = id)

/** A compact picture of the document: indentation, type and text of every block. */
private fun List<Block>.outline() = map { ".".repeat(it.depth) + it.id }

class BlockOpsTest {
	@Test
	fun splitKeepsTheIdentityOfTheFirstPartAndDividesFormatting() {
		val bold = TextMark(0, 8, MarkKind.BOLD)
		val blocks = listOf(textBlock("Hola mundo", marks = listOf(bold), id = "a"))
		val edit = BlockOps.split(blocks, "a", 4, newId = { "n" })
		assertEquals(listOf("a", "n"), edit.blocks.map { it.id })
		assertEquals(listOf("Hola", " mundo"), edit.blocks.map { it.text })
		assertEquals(listOf(TextMark(0, 4, MarkKind.BOLD)), edit.blocks[0].marks)
		assertEquals(listOf(TextMark(0, 4, MarkKind.BOLD)), edit.blocks[1].marks)
		assertEquals(Caret("n", 0), edit.focus)
	}

	@Test
	fun enterReplacesTheSelectionBeforeSplitting() {
		val edit = BlockOps.split(listOf(b("a", "uno dos tres")), "a", 3, 8, ids())
		assertEquals(listOf("uno", "tres"), edit.blocks.map { it.text })
	}

	@Test
	fun enterContinuesListsWithUncheckedItemsAndHeadingsReturnToText() {
		val checked = textBlock("Hecha", CHECKLIST, checked = true, id = "a")
		val next = BlockOps.split(listOf(checked), "a", 5, newId = ids()).blocks[1]
		assertEquals(CHECKLIST, next.type)
		assertFalse(next.checked)
		assertEquals(
			PARAGRAPH,
			BlockOps.split(listOf(b("a", "Título", HEADING1)), "a", 6, newId = ids()).blocks[1].type,
		)
		assertEquals(
			HEADING1,
			BlockOps.split(listOf(b("a", "Título", HEADING1)), "a", 3, newId = ids()).blocks[1].type,
		)
	}

	@Test
	fun enterAtTheStartInsertsAnEmptyLineAboveWithoutMovingTheContent() {
		val edit = BlockOps.split(listOf(b("a", "Texto", BULLET)), "a", 0, newId = { "n" })
		assertEquals(listOf("n", "a"), edit.blocks.map { it.id })
		assertEquals(BULLET, edit.blocks[0].type)
		assertEquals("Texto", edit.blocks[1].text)
		assertEquals(Caret("a", 0), edit.focus)
	}

	@Test
	fun enterOnAnEmptyItemOutdentsAndThenLeavesTheList() {
		var blocks = listOf(b("a", "uno", BULLET), b("e", "", BULLET, 1))
		blocks = BlockOps.split(blocks, "e", 0).blocks
		assertEquals(0, blocks[1].depth)
		assertEquals(BULLET, blocks[1].type)
		blocks = BlockOps.split(blocks, "e", 0).blocks
		assertEquals(PARAGRAPH, blocks[1].type)
		assertEquals(2, blocks.size)
	}

	@Test
	fun enterOnAParentWritesTheFirstChildSoTheTreeStaysTogether() {
		val blocks = listOf(b("a", "padre", BULLET), b("c", "hijo", BULLET, 1))
		val edit = BlockOps.split(blocks, "a", 5, newId = { "n" })
		assertEquals(listOf("a", ".n", ".c"), edit.blocks.outline())
	}

	@Test
	fun anOpenToggleReceivesChildrenAndAClosedOneASibling() {
		val open = listOf(b("t", "Plegable", TOGGLE), b("c", "dentro", depth = 1))
		assertEquals(
			listOf("t", ".n", ".c"),
			BlockOps.split(open, "t", 8, newId = { "n" }).blocks.outline(),
		)
		val closed = BlockOps.toggleCollapsed(open, "t")
		val edit = BlockOps.split(closed, "t", 8, newId = { "n" })
		assertEquals(listOf("t", ".c", "n"), edit.blocks.outline())
		assertEquals(TOGGLE, edit.blocks[2].type)
	}

	@Test
	fun backspaceRemovesFormattingBeforeJoiningText() {
		val blocks = listOf(b("a", "uno"), b("c", "dos", HEADING2))
		val plain = BlockOps.backspace(blocks, "c")!!
		assertEquals(PARAGRAPH, plain.blocks[1].type)
		assertEquals(Caret("c", 0), plain.focus)
		val joined = BlockOps.backspace(plain.blocks, "c")!!
		assertEquals(listOf("unodos"), joined.blocks.map { it.text })
		assertEquals(Caret("a", 3), joined.focus)
	}

	@Test
	fun joiningKeepsBothFormatsAndTheNestedBlocks() {
		val blocks =
			listOf(
				textBlock("uno", marks = listOf(TextMark(0, 3, MarkKind.ITALIC)), id = "a"),
				textBlock("dos", marks = listOf(TextMark(0, 3, MarkKind.BOLD)), id = "c"),
				b("d", depth = 1),
			)
		val edit = BlockOps.backspace(blocks, "c")!!
		assertEquals("unodos", edit.blocks[0].text)
		assertEquals(
			listOf(TextMark(0, 3, MarkKind.ITALIC), TextMark(3, 6, MarkKind.BOLD)),
			edit.blocks[0].marks,
		)
		assertEquals(listOf("a", ".d"), edit.blocks.outline())
	}

	@Test
	fun backspaceNeverDeletesTextNextToCodeImagesOrTheFirstBlock() {
		assertNull(BlockOps.backspace(listOf(b("a")), "a"))
		val code = listOf(b("k", "val x", CODE), b("a"))
		assertEquals(code, BlockOps.backspace(code, "a")!!.blocks)
		val image = listOf(imageBlock("foto.jpg", "i"), b("a"))
		val edit = BlockOps.backspace(image, "a")!!
		assertEquals(image, edit.blocks)
		assertEquals("i", edit.selected)
		val divider = BlockOps.backspace(listOf(b("a"), dividerBlock(id = "d"), b("c")), "c")!!
		assertEquals(listOf("a", "c"), divider.blocks.map { it.id })
		val empty = BlockOps.backspace(listOf(b("a"), b("e", "")), "e")!!
		assertEquals(listOf("a"), empty.blocks.map { it.id })
		assertEquals(Caret("a", 1), empty.focus)
	}

	@Test
	fun backspaceSkipsTheHiddenContentOfAClosedToggle() {
		val blocks =
			BlockOps.toggleCollapsed(
				listOf(b("t", "ver", TOGGLE), b("h", "oculto", depth = 1), b("a", "x")),
				"t",
			)
		val edit = BlockOps.backspace(blocks, "a")!!
		assertEquals("verx", edit.blocks[0].text)
		assertEquals("oculto", edit.blocks[1].text)
	}

	@Test
	fun deleteForwardBringsTheNextBlockUp() {
		val edit = BlockOps.deleteForward(listOf(b("a", "uno"), b("c", "dos")), "a")!!
		assertEquals(listOf("unodos"), edit.blocks.map { it.text })
		assertNull(BlockOps.deleteForward(listOf(b("a")), "a"))
	}

	@Test
	fun deletingRemovesTheSubtreeAndAlwaysLeavesSomewhereToWrite() {
		val blocks = listOf(b("a"), b("p"), b("c", depth = 1), b("z"))
		val edit = BlockOps.delete(blocks, setOf("p"))
		assertEquals(listOf("a", "z"), edit.blocks.map { it.id })
		assertEquals(Caret("a", 1), edit.focus)
		val empty = BlockOps.delete(blocks, blocks.map { it.id }.toSet())
		assertEquals(1, empty.blocks.size)
		assertEquals("", empty.blocks.single().text)
	}

	@Test
	fun duplicatingCopiesContentWithNewIdentifiers() {
		val blocks = listOf(b("p", "padre", BULLET), b("c", "hijo", BULLET, 1))
		var next = 0
		val edit = BlockOps.duplicate(blocks, setOf("p", "c")) { "copy-${next++}" }
		assertEquals(listOf("p", ".c", "copy-0", ".copy-1"), edit.blocks.outline())
		assertEquals(blocks.map { it.text }, edit.blocks.drop(2).map { it.text })
	}

	@Test
	fun movingUpAndDownCarriesChildren() {
		val blocks = listOf(b("a"), b("p"), b("c", depth = 1), b("z"))
		assertEquals(
			listOf("p", ".c", "a", "z"),
			BlockOps.moveUp(blocks, setOf("p")).blocks.outline(),
		)
		assertEquals(
			listOf("a", "z", "p", ".c"),
			BlockOps.moveDown(blocks, setOf("p")).blocks.outline(),
		)
		assertEquals(blocks, BlockOps.moveUp(blocks, setOf("a")).blocks)
		assertEquals(blocks, BlockOps.moveDown(blocks, setOf("z")).blocks)
	}

	@Test
	fun aSelectionMovesTogether() {
		val blocks = listOf(b("a"), b("c"), b("d"), b("e"))
		assertEquals(
			listOf("c", "d", "a", "e"),
			BlockOps.moveUp(blocks, setOf("c", "d")).blocks.outline(),
		)
		assertEquals(
			listOf("a", "e", "c", "d"),
			BlockOps.moveDown(blocks, setOf("c", "d")).blocks.outline(),
		)
		assertEquals(
			listOf("a", "c", "d", "e"),
			BlockOps.moveUp(blocks, setOf("a", "c")).blocks.outline(),
		)
	}

	@Test
	fun aChildMovedAboveItsParentLosesTheNesting() {
		val blocks = listOf(b("p"), b("c", depth = 1))
		assertEquals(listOf("c", "p"), BlockOps.moveUp(blocks, setOf("c")).blocks.outline())
	}

	@Test
	fun droppingMovesToTheRequestedPositionWithoutAdoptingOtherBlocks() {
		val blocks = listOf(b("a"), b("p"), b("c", depth = 1), b("z"))
		assertEquals(
			listOf("z", "a", "p", ".c"),
			BlockOps.moveBefore(blocks, setOf("z"), "a").blocks.outline(),
		)
		assertEquals(
			listOf("p", ".c", "z", "a"),
			BlockOps.moveBefore(blocks, setOf("a"), null).blocks.outline(),
		)
		// Dropped among children it joins them.
		assertEquals(
			listOf("a", "p", ".z", ".c"),
			BlockOps.moveBefore(blocks, setOf("z"), "c").blocks.outline(),
		)
		// A block cannot be dropped inside itself.
		assertEquals(blocks, BlockOps.moveBefore(blocks, setOf("p"), "c").blocks)
	}

	@Test
	fun droppingIntoAClosedToggleOpensIt() {
		val blocks =
			BlockOps.toggleCollapsed(
				listOf(b("t", "t", TOGGLE), b("h", depth = 1), b("a"), b("z")),
				"t",
			)
		val moved = BlockOps.moveBefore(blocks, setOf("z"), "a").blocks
		assertTrue(BlockOps.visible(moved).any { it.id == "z" })
	}

	@Test
	fun indentationNeedsAParentAndMovesTheSubtree() {
		val blocks = listOf(b("a"), b("p"), b("c", depth = 1))
		assertEquals(blocks, BlockOps.indent(blocks, setOf("a")).blocks)
		val indented = BlockOps.indent(blocks, setOf("p")).blocks
		assertEquals(listOf("a", ".p", "..c"), indented.outline())
		assertEquals(indented, BlockOps.indent(indented, setOf("p")).blocks)
		assertEquals(blocks, BlockOps.outdent(indented, setOf("p")).blocks)
	}

	@Test
	fun conversionNeverDropsWrittenText() {
		val marks = listOf(TextMark(0, 4, MarkKind.BOLD))
		var blocks = listOf(textBlock("Idea", marks = marks, id = "a"))
		listOf(HEADING1, BULLET, NUMBERED, CHECKLIST, TOGGLE, QUOTE, CALLOUT, CODE, PARAGRAPH)
			.forEach { type ->
				blocks = BlockOps.convert(blocks, "a", type).blocks
				assertEquals(type, blocks.single().type)
				assertEquals("Idea", blocks.single().text)
				assertEquals(marks, blocks.single().marks)
			}
		val divided = BlockOps.convert(blocks, "a", DIVIDER, ids()).blocks
		assertEquals(listOf(PARAGRAPH, DIVIDER), divided.map { it.type })
		assertEquals("Idea", divided.first().text)
		val image = listOf(imageBlock("foto.jpg", "i"))
		assertEquals(image, BlockOps.convert(image, "i", PARAGRAPH).blocks)
	}

	@Test
	fun linksAndReferencesBecomeFormattedText() {
		val link =
			BlockOps.convert(
					listOf(linkBlock("https://example.com", "Ejemplo", "l")),
					"l",
					PARAGRAPH,
				)
				.blocks
				.single()
		assertEquals("Ejemplo", link.text)
		assertEquals("https://example.com", link.marks.single().url)
		val reference =
			BlockOps.convert(listOf(referenceBlock(7, 99, "CoreOps", "r")), "r", BULLET)
				.blocks
				.single()
		assertEquals("@CoreOps", reference.text)
		assertEquals(7, reference.marks.single().value)
		assertEquals(99, reference.marks.single().target)
	}

	@Test
	fun togglesHideTheirContentWithoutRemovingIt() {
		val blocks = listOf(b("t", "t", TOGGLE), b("h", depth = 1), b("z"))
		val closed = BlockOps.toggleCollapsed(blocks, "t")
		assertEquals(listOf("t", "z"), BlockOps.visible(closed).map { it.id })
		assertEquals(3, closed.size)
		assertEquals(blocks, BlockOps.toggleCollapsed(closed, "t"))
	}

	@Test
	fun numberingFollowsLevelsAndCustomStarts() {
		val blocks =
			listOf(
				b("1", type = NUMBERED),
				b("1a", type = NUMBERED, depth = 1),
				b("1b", type = NUMBERED, depth = 1),
				b("2", type = NUMBERED),
				b("p"),
				b("r", type = NUMBERED),
				textBlock("n", NUMBERED, id = "s").let {
					it.copy(properties = it.properties.copy(start = 9))
				},
				b("t", type = NUMBERED),
			)
		assertEquals(
			listOf(1, 1, 2, 2, 1, 9, 10),
			BlockOps.numbers(blocks).let { numbers -> blocks.mapNotNull { numbers[it.id] } },
		)
	}

	@Test
	fun menusReuseAnEmptyBlockAndOtherwiseAddBelow() {
		val empty = BlockOps.place(listOf(b("a", "")), "a", textBlock(type = HEADING1, id = "n"))
		assertEquals(listOf("a"), empty.blocks.map { it.id })
		assertEquals(HEADING1, empty.blocks.single().type)
		val written = BlockOps.place(listOf(b("a")), "a", textBlock(type = QUOTE, id = "n"))
		assertEquals(listOf("a", "n"), written.blocks.map { it.id })
		assertEquals("a", written.blocks[0].text)
		val divider = BlockOps.place(listOf(b("a", "")), "a", dividerBlock(id = "d"), ids())
		assertEquals(listOf(DIVIDER, PARAGRAPH), divider.blocks.map { it.type })
		assertEquals(divider.blocks[1].id, divider.focus!!.blockId)
	}

	@Test
	fun pastingOneLineStaysInsideTheBlock() {
		val fragment = listOf(textBlock("gran ", marks = listOf(TextMark(0, 4, MarkKind.BOLD))))
		val edit = BlockOps.paste(listOf(b("a", "un día")), "a", 3, 3, fragment)
		assertEquals("un gran día", edit.blocks.single().text)
		assertEquals(listOf(TextMark(3, 7, MarkKind.BOLD)), edit.blocks.single().marks)
		assertEquals(Caret("a", 8), edit.focus)
	}

	@Test
	fun pastingSeveralBlocksKeepsEverythingOnBothSides() {
		val fragment =
			listOf(textBlock("uno"), textBlock("dos", BULLET), textBlock("tres", CHECKLIST))
		val edit = BlockOps.paste(listOf(b("a", "antes|después")), "a", 5, 6, fragment, ids())
		assertEquals(listOf("antesuno", "dos", "tresdespués"), edit.blocks.map { it.text })
		assertEquals("a", edit.blocks.first().id)
		assertEquals(Caret(edit.blocks.last().id, 4), edit.focus)
		val dividerLast =
			BlockOps.paste(
				listOf(b("a", "xy")),
				"a",
				1,
				1,
				listOf(textBlock("uno", BULLET), dividerBlock()),
				ids(),
			)
		assertEquals(listOf("x", "uno", "", "y"), dividerLast.blocks.map { it.text })
	}

	@Test
	fun pastingIntoCodeKeepsPlainText() {
		val edit =
			BlockOps.paste(
				listOf(b("k", "", CODE)),
				"k",
				0,
				0,
				listOf(textBlock("# no", HEADING1), textBlock("- tampoco", BULLET)),
			)
		assertEquals("# no\n- tampoco", edit.blocks.single().text)
		assertEquals(CODE, edit.blocks.single().type)
	}

	@Test
	fun markRangesFollowReplacementsAndReferencesStayWhole() {
		val bold = TextMark(2, 8, MarkKind.BOLD)
		val reference = TextMark(10, 15, MarkKind.REFERENCE, 3)
		val marks = listOf(bold, reference)
		assertEquals(
			listOf(TextMark(2, 11, MarkKind.BOLD), TextMark(13, 18, MarkKind.REFERENCE, 3)),
			Marks.replace(marks, 4, 4, 3),
		)
		assertEquals(listOf(TextMark(2, 8, MarkKind.BOLD)), Marks.replace(marks, 12, 13, 0))
		assertEquals(
			listOf(TextMark(2, 4, MarkKind.BOLD), TextMark(6, 11, MarkKind.REFERENCE, 3)),
			Marks.replace(marks, 4, 8, 0),
		)
		assertEquals(
			listOf(TextMark(0, 2, MarkKind.BOLD), TextMark(4, 6, MarkKind.BOLD)),
			Marks.toggle(
				listOf(TextMark(0, 6, MarkKind.BOLD)),
				TextMark(2, 4, MarkKind.BOLD),
				6,
			),
		)
	}
}
