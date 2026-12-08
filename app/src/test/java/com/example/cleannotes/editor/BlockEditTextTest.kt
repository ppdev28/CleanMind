package com.example.cleannotes.editor

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.EditorMedia
import com.example.cleannotes.presentation.ui.edit_note.blocks.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val style =
	BlockTextStyle(
		sizeSp = 16f,
		typeface = Typeface.DEFAULT,
		color = Color.BLACK,
		hintColor = Color.GRAY,
		spans = SpanColors(1, 2, 3, 4, 5),
	)

/** The native field driven as a keyboard and the system menu drive it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BlockEditTextTest {
	private class Screen(vararg blocks: Block) {
		val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
		var saved = NoteDocument(blocks = blocks.toList())
		val controller =
			BlockEditorController(saved).also { it.onChange = { document -> saved = document } }
		val opened = mutableListOf<Int>()
		val images = mutableListOf<android.net.Uri>()
		private val media = EditorMedia().apply { importImage = images::add }
		private val listener =
			EditorViewListener(controller, media, activity, {}, { id, _ -> opened += id }, link = {})
		private val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
		val fields = mutableMapOf<String, BlockEditText>()

		init {
			activity.setContentView(root)
			sync()
		}

		/** Creates and removes fields as the list of blocks does: one for each row. */
		fun sync() {
			val rows = controller.blocks.map { controller.rowKey(it.id) }.toSet()
			fields.keys.filterNot { it in rows }.forEach { row ->
				val gone = fields.remove(row)!!
				controller.detach(gone.blockId, gone)
				root.removeView(gone)
			}
			controller.blocks
				.filter { it.type.textual }
				.forEach { block ->
					val field =
						fields.getOrPut(controller.rowKey(block.id)) {
							BlockEditText(activity).also {
								it.listener = listener
								root.addView(it, LinearLayout.LayoutParams(600, -2))
							}
						}
					field.show(block, style)
					controller.attach(block.id, field)
				}
			controller.focusRequest?.let(controller::deliver)
		}

		fun field(index: Int) = fields.getValue(controller.rowKey(controller.blocks[index].id))

		fun cursor(index: Int, start: Int, end: Int = start) =
			field(index).apply {
				requestFocus()
				setSelection(start, end)
			}

		val texts
			get() = controller.blocks.map { it.text }

		fun key(field: BlockEditText, code: Int, meta: Int = 0): Boolean =
			field.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)).also {
				sync()
			}
	}

	private fun screen(vararg text: String) =
		Screen(*text.mapIndexed { index, value -> textBlock(value, id = "b$index") }.toTypedArray())

	@Test
	fun typingIsReportedWithoutReplacingTheEditable() {
		val screen = screen("Hola")
		val field = screen.cursor(0, 4)
		val editable = field.text
		field.text.insert(4, " mundo")
		screen.sync()
		assertSame(editable, field.text)
		assertEquals(listOf("Hola mundo"), screen.texts)
		assertEquals(10, field.selectionEnd)
	}

	@Test
	fun metadataChangesKeepSelectionAndImeComposition() {
		val screen = screen("Composición")
		val field = screen.cursor(0, 3, 7)
		val editable = field.text
		val composition = Any()
		editable.setSpan(composition, 2, 8, Spanned.SPAN_COMPOSING)
		screen.controller.update { it.copy(subtitle = "Nuevo", pinned = true) }
		screen.sync()
		assertSame(editable, field.text)
		assertEquals(3, field.selectionStart)
		assertEquals(7, field.selectionEnd)
		assertEquals(2, field.text.getSpanStart(composition))
	}

	@Test
	fun theUnderlineOfAComposingWordIsNotFormatting() {
		val screen = screen("")
		val field = screen.cursor(0, 0)
		val connection = field.onCreateInputConnection(EditorInfo())!!
		val composing = android.text.SpannableString("canció")
		composing.setSpan(UnderlineSpan(), 0, composing.length, Spanned.SPAN_COMPOSING)
		connection.setComposingText(composing, 1)
		connection.commitText("canción ñandú 日本", 1)
		screen.sync()
		assertEquals(listOf("canción ñandú 日本"), screen.texts)
		assertTrue(screen.controller.blocks[0].marks.isEmpty())
	}

	@Test
	fun theSoftKeyboardEnterSplitsTheBlockAndMovesTheCursor() {
		val screen = screen("unodos")
		val field = screen.cursor(0, 3)
		val connection = field.onCreateInputConnection(EditorInfo())!!
		connection.commitText("\n", 1)
		screen.sync()
		assertEquals(listOf("uno", "dos"), screen.texts)
		// The field in use moves on with the cursor; the first half gets another one.
		assertSame(field, screen.field(1))
		assertEquals("dos", field.text.toString())
		assertEquals("uno", screen.field(0).text.toString())
		assertTrue(field.isFocused)
		assertEquals(0, field.selectionStart)
	}

	@Test
	fun theHardwareEnterSplitsAndShiftEnterBreaksTheLine() {
		val screen = screen("unodos")
		assertTrue(screen.key(screen.cursor(0, 3), KeyEvent.KEYCODE_ENTER, KeyEvent.META_SHIFT_ON))
		assertEquals(listOf("uno\ndos"), screen.texts)
		assertTrue(screen.key(screen.cursor(0, 7), KeyEvent.KEYCODE_ENTER))
		assertEquals(listOf("uno\ndos", ""), screen.texts)
	}

	@Test
	fun theSoftKeyboardBackspaceAtTheStartJoinsBlocks() {
		val screen = screen("uno", "dos")
		val field = screen.cursor(1, 0)
		val connection = field.onCreateInputConnection(EditorInfo())!!
		assertTrue(connection.deleteSurroundingText(1, 0))
		screen.sync()
		assertEquals(listOf("unodos"), screen.texts)
		assertSame(field, screen.field(0))
		assertTrue(field.isFocused)
		assertEquals(3, screen.field(0).selectionStart)
		assertEquals("unodos", screen.field(0).text.toString())
	}

	@Test
	fun theHardwareBackspaceAndDeleteJoinOnlyAtTheEdges() {
		val screen = screen("uno", "dos")
		screen.key(screen.cursor(1, 1), KeyEvent.KEYCODE_DEL)
		assertEquals(2, screen.texts.size)
		screen.key(screen.cursor(0, 3), KeyEvent.KEYCODE_FORWARD_DEL)
		assertEquals(1, screen.texts.size)
	}

	@Test
	fun keyboardShortcutsFormatAndUndo() {
		val screen = screen("Hola mundo")
		val ctrl = KeyEvent.META_CTRL_ON
		val field = screen.cursor(0, 0, 4)
		screen.key(field, KeyEvent.KEYCODE_B, ctrl)
		assertEquals(listOf(TextMark(0, 4, MarkKind.BOLD)), screen.controller.blocks[0].marks)
		assertEquals(Typeface.BOLD, field.text.getSpans(0, 4, StyleSpan::class.java).single().style)
		screen.key(field, KeyEvent.KEYCODE_Z, ctrl)
		assertTrue(screen.controller.blocks[0].marks.isEmpty())
		assertTrue(field.text.getSpans(0, 4, StyleSpan::class.java).isEmpty())
		screen.key(field, KeyEvent.KEYCODE_Y, ctrl)
		assertEquals(1, screen.controller.blocks[0].marks.size)
		assertTrue(field.onTextContextMenuItem(android.R.id.undo))
		screen.sync()
		assertTrue(screen.controller.blocks[0].marks.isEmpty())
	}

	@Test
	fun tabIndentsAndAltShiftArrowsMoveTheBlock() {
		val screen = screen("uno", "dos")
		screen.key(screen.cursor(1, 1), KeyEvent.KEYCODE_TAB)
		assertEquals(1, screen.controller.blocks[1].depth)
		screen.key(screen.cursor(1, 1), KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON)
		assertEquals(0, screen.controller.blocks[1].depth)
		screen.key(
			screen.cursor(1, 1),
			KeyEvent.KEYCODE_DPAD_UP,
			KeyEvent.META_ALT_ON or KeyEvent.META_SHIFT_ON,
		)
		assertEquals(listOf("dos", "uno"), screen.texts)
	}

	@Test
	fun typingContinuesAStyleAndFormattingSurvivesReopening() {
		val screen =
			Screen(
				textBlock("Hola mundo", marks = listOf(TextMark(0, 4, MarkKind.BOLD)), id = "a")
			)
		screen.cursor(0, 4).text.insert(4, "!!")
		screen.sync()
		assertEquals(6, screen.controller.blocks[0].marks.single().end)
		val stored = NoteDocument.decode(screen.saved.encode())
		val reopened = Screen(*stored.blocks!!.toTypedArray())
		assertEquals(
			Typeface.BOLD,
			reopened.field(0).text.getSpans(0, 6, StyleSpan::class.java).single().style,
		)
	}

	@Test
	fun writingInsideAReferenceTurnsItIntoText() {
		val reference = TextMark(4, 9, MarkKind.REFERENCE, 7, target = 8)
		val screen = Screen(textBlock("Ver @Nota", marks = listOf(reference), id = "a"))
		screen.cursor(0, 9).text.insert(9, " ya")
		screen.sync()
		assertEquals(listOf(reference), screen.controller.blocks[0].marks)
		screen.cursor(0, 6).text.insert(6, "x")
		screen.sync()
		assertTrue(screen.controller.blocks[0].marks.isEmpty())
		assertEquals("Ver @Nxota ya", screen.texts[0])
	}

	@Test
	fun referencesCanBeActivatedByAccessibilityServices() {
		val screen =
			Screen(
				textBlock(
					"@Nota",
					marks = listOf(TextMark(0, 5, MarkKind.REFERENCE, 7, target = 8)),
					id = "a",
				)
			)
		val field = screen.field(0)
		field.text
			.getSpans(0, 5, android.text.style.ClickableSpan::class.java)
			.single()
			.onClick(field)
		assertEquals(listOf(7), screen.opened)
		assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_YES, field.importantForAccessibility)
	}

	private fun Screen.copy(clip: ClipData) =
		activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

	@Test
	fun pastingRichTextCreatesBlocks() {
		val screen = screen("")
		screen.copy(
			ClipData.newHtmlText(
				"x",
				"Título\nuno",
				"<h1>Título</h1><ul><li><b>uno</b></li></ul>",
			)
		)
		assertTrue(screen.cursor(0, 0).onTextContextMenuItem(android.R.id.paste))
		screen.sync()
		assertEquals(listOf(BlockType.HEADING1, BlockType.BULLET), screen.controller.blocks.map { it.type })
		assertEquals(listOf("Título", "uno"), screen.texts)
		assertEquals(MarkKind.BOLD, screen.controller.blocks[1].marks.single().kind)
		screen.controller.undo()
		assertEquals(listOf(""), screen.texts)
	}

	@Test
	fun pastingMarkdownConvertsItAndPlainPasteKeepsTheCharacters() {
		val screen = screen("")
		screen.copy(ClipData.newPlainText("x", "# Plan\n- [x] hecho\n- otro"))
		screen.cursor(0, 0).onTextContextMenuItem(android.R.id.paste)
		screen.sync()
		assertEquals(
			listOf(BlockType.HEADING1, BlockType.CHECKLIST, BlockType.BULLET),
			screen.controller.blocks.map { it.type },
		)
		val plain = screen("")
		plain.copy(ClipData.newPlainText("x", "# Plan\n- uno"))
		plain.cursor(0, 0).onTextContextMenuItem(android.R.id.pasteAsPlainText)
		plain.sync()
		assertEquals(listOf("# Plan", "- uno"), plain.texts)
		assertTrue(plain.controller.blocks.all { it.type == BlockType.PARAGRAPH })
	}

	@Test
	fun pastingFormattedAndroidTextKeepsItsStyle() {
		val screen = screen("a b")
		val styled = android.text.SpannableString("fuerte")
		styled.setSpan(StyleSpan(Typeface.BOLD), 0, 6, 0)
		screen.copy(ClipData.newPlainText("x", styled))
		screen.cursor(0, 2).onTextContextMenuItem(android.R.id.paste)
		screen.sync()
		assertEquals(listOf("a fuerteb"), screen.texts)
		assertEquals(listOf(TextMark(2, 8, MarkKind.BOLD)), screen.controller.blocks[0].marks)
	}

	@Test
	fun codeKeepsLineBreaksAndDoesNotAutocorrect() {
		val screen = Screen(textBlock("a", BlockType.CODE, id = "c"))
		val code = style.copy(code = true)
		val field = screen.cursor(0, 1)
		field.show(screen.controller.blocks[0], code)
		field.text.insert(1, "\nb")
		assertEquals(listOf("a\nb"), screen.texts)
		assertTrue(field.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
	}

	@Test
	fun anEmptyFieldWithoutPlaceholderStillSaysWhatItIs() {
		val screen = screen("")
		val field = screen.field(0)
		field.show(screen.controller.blocks[0], style.copy(name = "Cita"))
		val info = android.view.accessibility.AccessibilityNodeInfo.obtain()
		field.onInitializeAccessibilityNodeInfo(info)
		assertEquals("Cita", info.hintText.toString())
	}

	@Test
	fun theFieldNeverTakesOverTheWholeScreen() {
		val info = EditorInfo()
		screen("").field(0).onCreateInputConnection(info)
		assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI != 0)
	}
}
