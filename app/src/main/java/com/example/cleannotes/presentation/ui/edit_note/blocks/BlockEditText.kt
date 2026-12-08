package com.example.cleannotes.presentation.ui.edit_note.blocks

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.TextWatcher
import android.text.style.ClickableSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.MarkKind

/** How a block's text looks. */
data class BlockTextStyle(
	val sizeSp: Float,
	val typeface: Typeface?,
	val color: Int,
	val hintColor: Int,
	val spans: SpanColors,
	val hint: String = "",
	/** The kind of block, announced for an empty field that shows no hint. */
	val name: String = "",
	/** 0 start, 1 end, 2 center. */
	val align: Int = 0,
	val struck: Boolean = false,
	val code: Boolean = false,
	val lineExtra: Float = 0f,
	val lineMultiplier: Float = 1.3f,
	/** References to notes that no longer exist, as pairs of id and creation time. */
	val missing: Set<Pair<Int, Long>> = emptySet(),
)

/**
 * The native text field of one block. Android's own editor keeps selection, input method composition,
 * spell checking, accessibility and the system text menu; this class only turns the structural keys
 * into editor actions and reports the text back.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class BlockEditText(context: Context) : EditText(context), BlockHandle {
	interface Listener {
		fun textChanged(
			id: String,
			text: String,
			marks: List<TextMark>,
			cursor: Int,
			at: Int,
			removed: Int,
			typed: String,
		)

		fun newlines(id: String, text: String, marks: List<TextMark>, at: Int, count: Int)

		/** False lets the field write a line break. */
		fun enter(id: String, start: Int, end: Int): Boolean

		fun backspaceAtStart(id: String): Boolean

		fun deleteAtEnd(id: String): Boolean

		fun key(id: String, key: EditorKey, edges: CursorEdges): Boolean

		fun selectionChanged(id: String, start: Int, end: Int)

		fun focusChanged(id: String, focused: Boolean)

		/** True when the clipboard was handled. */
		fun paste(id: String, start: Int, end: Int, clip: ClipData, plain: Boolean): Boolean

		fun openReference(noteId: Int, createdAt: Long)

		fun openLink(url: String)
	}

	var listener: Listener? = null
	var blockId = ""
		private set

	private var style: BlockTextStyle? = null
	private var changing = false
	/** Shift+Enter writes a line break inside the block. */
	private var softBreak = false
	private var removedText = ""
	private var changeAt = 0
	private var changeCount = 0
	private var broken = emptyList<Any>()

	private val taps =
		GestureDetector(
			context,
			object : GestureDetector.SimpleOnGestureListener() {
				override fun onSingleTapUp(event: MotionEvent): Boolean {
					clickableSpanAt(event.x, event.y)?.let {
						it.onClick(this@BlockEditText)
						return true
					}
					return false
				}
			},
		)

	init {
		background = null
		setPadding(0, 0, 0, 0)
		includeFontPadding = false
		minHeight = 0
		minimumHeight = 0
		gravity = Gravity.TOP or Gravity.START
		isSaveEnabled = false
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
		inputType = TEXT_INPUT
		// A full screen keyboard would hide the rest of the note in landscape.
		imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
		setOnFocusChangeListener { _, focused ->
			listener?.focusChanged(blockId, focused)
			// Gaining focus does not always move the cursor, which still has to be reported.
			if (focused) listener?.selectionChanged(blockId, selectionStart, selectionEnd)
		}
		addTextChangedListener(
			object : TextWatcher {
				override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
					if (changing) return
					removedText = s.substring(start, start + count)
					// Writing inside a reference turns it into ordinary text.
					broken =
						editableText
							?.getSpans(start, start + count, Reference::class.java)
							?.filter {
								val from = editableText.getSpanStart(it)
								val to = editableText.getSpanEnd(it)
								if (count == 0) start > from && start < to
								else start < to && start + count > from
							}
							.orEmpty()
				}

				override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
					if (changing) return
					changeAt = start
					changeCount = count
				}

				override fun afterTextChanged(s: Editable) {
					if (changing) return
					val typed = s.substring(changeAt, changeAt + changeCount)
					if (typed != removedText) broken.forEach(s::removeSpan)
					broken = emptyList()
					val added = typed.count { it == '\n' } > removedText.count { it == '\n' }
					if (added && !softBreak && style?.code != true)
						listener?.newlines(
							blockId,
							s.toString(),
							MarkSpans.read(s),
							changeAt,
							changeCount,
						)
					else
						listener?.textChanged(
							blockId,
							s.toString(),
							MarkSpans.read(s),
							selectionEnd.coerceAtLeast(0),
							changeAt,
							removedText.length,
							if (typed == removedText) "" else typed,
						)
				}
			}
		)
	}

	override fun show(block: Block) {
		style?.let { show(block, it) }
	}

	/** Shows [block] without disturbing the cursor or the composing text when nothing differs. */
	fun show(block: Block, look: BlockTextStyle) {
		val previous = style
		val rebound = block.id != blockId
		if (look != previous) applyStyle(look)
		val respan =
			rebound ||
				previous == null ||
				previous.spans != look.spans ||
				previous.missing != look.missing
		style = look
		blockId = block.id
		val value = text ?: return
		val differs = value.toString() != block.text
		if (!differs && !respan && MarkSpans.read(value) == block.marks) return
		changing = true
		val start = selectionStart
		val end = selectionEnd
		MarkSpans.clear(value)
		if (differs) value.replace(0, value.length, SpannableString(block.text))
		MarkSpans.apply(
			value,
			block.marks,
			look.spans,
			missing = { it.value to it.target in look.missing },
			open = { mark ->
				when (mark.kind) {
					MarkKind.LINK -> listener?.openLink(mark.url)
					MarkKind.REFERENCE -> listener?.openReference(mark.value, mark.target)
					else -> Unit
				}
			},
		)
		if (rebound) setSelection(value.length)
		else if (differs)
			setSelection(
				start.coerceIn(0, value.length),
				end.coerceIn(0, value.length),
			)
		changing = false
	}

	private fun applyStyle(next: BlockTextStyle) {
		val previous = style
		val type =
			if (next.code) TEXT_INPUT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS and
				InputType.TYPE_TEXT_FLAG_CAP_SENTENCES.inv()
			else TEXT_INPUT
		// Changing the input type restarts the keyboard.
		if (inputType != type) inputType = type
		if (previous?.sizeSp != next.sizeSp) textSize = next.sizeSp
		typeface = next.typeface
		setTextColor(next.color)
		setHintTextColor(next.hintColor)
		hint = next.hint
		textAlignment =
			when (next.align) {
				2 -> TEXT_ALIGNMENT_CENTER
				1 -> TEXT_ALIGNMENT_VIEW_END
				else -> TEXT_ALIGNMENT_VIEW_START
			}
		paintFlags =
			if (next.struck) paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
			else paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
		setLineSpacing(next.lineExtra, next.lineMultiplier)
	}

	/** Moves the cursor here and shows the keyboard. */
	override fun focus(start: Int, end: Int): Boolean {
		if (!isAttachedToWindow || !isEnabled) return false
		val length = text?.length ?: 0
		if (!isFocused && !requestFocus()) return false
		setSelection(start.coerceIn(0, length), end.coerceIn(0, length))
		listener?.selectionChanged(blockId, selectionStart, selectionEnd)
		post {
			if (isFocused)
				context
					.getSystemService(InputMethodManager::class.java)
					?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
		}
		return true
	}

	/** The cursor line, in this view's coordinates. */
	fun cursorRect(): Rect? {
		val layout = layout ?: return null
		val offset = selectionEnd.coerceIn(0, text?.length ?: 0)
		val line = layout.getLineForOffset(offset)
		val x = layout.getPrimaryHorizontal(offset).toInt() + totalPaddingLeft
		return Rect(
			x,
			layout.getLineTop(line) + totalPaddingTop,
			x + 1,
			layout.getLineBottom(line) + totalPaddingTop,
		)
	}

	private fun edges(): CursorEdges {
		val length = text?.length ?: 0
		val start = minOf(selectionStart, selectionEnd)
		val end = maxOf(selectionStart, selectionEnd)
		val layout = layout
		return CursorEdges(
			firstLine = start == end && (layout == null || layout.getLineForOffset(start) == 0),
			lastLine =
				start == end &&
					(layout == null || layout.getLineForOffset(end) == layout.lineCount - 1),
			atStart = start == 0 && end == 0,
			atEnd = start == length && end == length,
		)
	}

	private fun clickableSpanAt(x: Float, y: Float): ClickableSpan? {
		val value = text ?: return null
		val layout = layout ?: return null
		val line = layout.getLineForVertical((y - totalPaddingTop + scrollY).toInt())
		val horizontal = x - totalPaddingLeft + scrollX
		if (horizontal < layout.getLineLeft(line) || horizontal > layout.getLineRight(line))
			return null
		val offset = getOffsetForPosition(x, y)
		return value.getSpans(offset, offset, ClickableSpan::class.java).firstOrNull {
			offset >= value.getSpanStart(it) && offset < value.getSpanEnd(it)
		}
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean {
		if (isEnabled && taps.onTouchEvent(event)) {
			// Opening a link should leave the cursor and keyboard where they were.
			val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
			super.onTouchEvent(cancel)
			cancel.recycle()
			return true
		}
		return super.onTouchEvent(event)
	}

	override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
		super.onInitializeAccessibilityNodeInfo(info)
		if (Build.VERSION.SDK_INT >= 26 && hint.isNullOrEmpty()) info.hintText = style?.name
	}

	override fun onSelectionChanged(selStart: Int, selEnd: Int) {
		super.onSelectionChanged(selStart, selEnd)
		// Called while the superclass is still being constructed.
		@Suppress("SENSELESS_COMPARISON")
		if (blockId != null && !changing && isFocused)
			listener?.selectionChanged(blockId, selStart, selEnd)
	}

	override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
		val connection = super.onCreateInputConnection(outAttrs) ?: return null
		return object : InputConnectionWrapper(connection, true) {
			/** On-screen keyboards delete through here, which does nothing at the first character. */
			private fun joins(before: Int, after: Int) =
				before > 0 &&
					after == 0 &&
					selectionStart == 0 &&
					selectionEnd == 0 &&
					listener?.backspaceAtStart(blockId) == true

			override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) =
				joins(beforeLength, afterLength) ||
					super.deleteSurroundingText(beforeLength, afterLength)

			override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
				joins(beforeLength, afterLength) ||
					super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
		}
	}

	override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
		val editor = listener ?: return super.onKeyDown(keyCode, event)
		if ((event.isCtrlPressed || event.isAltPressed) && shortcut(keyCode, event)) return true
		val plain = !event.isShiftPressed && !event.isCtrlPressed && !event.isAltPressed
		val handled =
			when (keyCode) {
				KeyEvent.KEYCODE_ENTER,
				KeyEvent.KEYCODE_NUMPAD_ENTER ->
					if (event.isShiftPressed) {
						lineBreak()
						true
					} else editor.enter(blockId, selectionStart, selectionEnd)
				KeyEvent.KEYCODE_DEL ->
					selectionStart == 0 && selectionEnd == 0 && editor.backspaceAtStart(blockId)
				KeyEvent.KEYCODE_FORWARD_DEL -> edges().atEnd && editor.deleteAtEnd(blockId)
				KeyEvent.KEYCODE_TAB ->
					editor.key(
						blockId,
						if (event.isShiftPressed) EditorKey.OUTDENT else EditorKey.INDENT,
						edges(),
					)
				KeyEvent.KEYCODE_ESCAPE -> editor.key(blockId, EditorKey.ESCAPE, edges())
				KeyEvent.KEYCODE_DPAD_UP -> plain && editor.key(blockId, EditorKey.UP, edges())
				KeyEvent.KEYCODE_DPAD_DOWN -> plain && editor.key(blockId, EditorKey.DOWN, edges())
				KeyEvent.KEYCODE_DPAD_LEFT -> plain && editor.key(blockId, EditorKey.LEFT, edges())
				KeyEvent.KEYCODE_DPAD_RIGHT ->
					plain && editor.key(blockId, EditorKey.RIGHT, edges())
				else -> false
			}
		return handled || super.onKeyDown(keyCode, event)
	}

	private fun lineBreak() {
		val value = text ?: return
		val start = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
		val end = maxOf(selectionStart, selectionEnd).coerceAtLeast(start)
		softBreak = true
		value.replace(start, end, "\n")
		softBreak = false
	}

	override fun onKeyShortcut(keyCode: Int, event: KeyEvent) =
		shortcut(keyCode, event) || super.onKeyShortcut(keyCode, event)

	private fun shortcut(keyCode: Int, event: KeyEvent): Boolean {
		val key =
			if (event.isAltPressed && event.isShiftPressed)
				when (keyCode) {
					KeyEvent.KEYCODE_DPAD_UP -> EditorKey.MOVE_UP
					KeyEvent.KEYCODE_DPAD_DOWN -> EditorKey.MOVE_DOWN
					else -> null
				}
			else if (event.isCtrlPressed && !event.isAltPressed)
				when (keyCode) {
					KeyEvent.KEYCODE_Z ->
						if (event.isShiftPressed) EditorKey.REDO else EditorKey.UNDO
					KeyEvent.KEYCODE_Y -> EditorKey.REDO
					KeyEvent.KEYCODE_B -> EditorKey.BOLD
					KeyEvent.KEYCODE_I -> EditorKey.ITALIC
					KeyEvent.KEYCODE_U -> EditorKey.UNDERLINE
					KeyEvent.KEYCODE_E -> EditorKey.CODE
					KeyEvent.KEYCODE_K -> EditorKey.LINK
					KeyEvent.KEYCODE_D -> EditorKey.DUPLICATE
					KeyEvent.KEYCODE_X -> if (event.isShiftPressed) EditorKey.STRIKE else null
					KeyEvent.KEYCODE_H -> if (event.isShiftPressed) EditorKey.HIGHLIGHT else null
					KeyEvent.KEYCODE_ENTER -> EditorKey.TOGGLE
					// A second "select all" selects every block.
					KeyEvent.KEYCODE_A ->
						if (selectionStart == 0 && selectionEnd == text?.length)
							EditorKey.SELECT_BLOCKS
						else null
					else -> null
				}
			else null
		return key != null && listener?.key(blockId, key, edges()) == true
	}

	override fun onTextContextMenuItem(id: Int): Boolean {
		when (id) {
			android.R.id.undo -> return listener?.key(blockId, EditorKey.UNDO, edges()) == true
			android.R.id.redo -> return listener?.key(blockId, EditorKey.REDO, edges()) == true
			android.R.id.paste,
			android.R.id.pasteAsPlainText -> {
				val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
				val start = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
				val end = maxOf(selectionStart, selectionEnd).coerceAtLeast(start)
				if (
					clip != null &&
						listener?.paste(
							blockId,
							start,
							end,
							clip,
							id == android.R.id.pasteAsPlainText,
						) == true
				)
					return true
			}
		}
		return super.onTextContextMenuItem(id)
	}

	private companion object {
		const val TEXT_INPUT =
			InputType.TYPE_CLASS_TEXT or
				InputType.TYPE_TEXT_FLAG_MULTI_LINE or
				InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
	}
}
