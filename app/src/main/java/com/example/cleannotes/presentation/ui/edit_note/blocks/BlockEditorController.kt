package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.EditorContext
import com.example.cleannotes.presentation.ui.edit_note.NoteTarget

/** The native view of one visible text block. */
interface BlockHandle {
	/** Brings the view up to date, keeping its cursor. Does nothing when it already matches. */
	fun show(block: Block)

	/** False while the view cannot take the cursor yet. */
	fun focus(start: Int, end: Int): Boolean
}

data class EditorSnapshot(val blocks: List<Block>, val caret: Caret?)

/** [serial] distinguishes two requests for the same position. */
data class FocusRequest(val caret: Caret, val serial: Int)

data class TextSelection(val start: Int = 0, val end: Int = 0) {
	val collapsed
		get() = start == end
}

sealed interface Suggestion {
	data class Command(val command: SlashCommand) : Suggestion

	data class Note(val target: NoteTarget) : Suggestion
}

/** Menu choices that need something from the user before a block can exist. */
enum class BlockRequest {
	IMAGE,
	LINK,
	NOTE,
}

enum class EditorKey {
	UNDO,
	REDO,
	BOLD,
	ITALIC,
	UNDERLINE,
	STRIKE,
	CODE,
	HIGHLIGHT,
	LINK,
	DUPLICATE,
	MOVE_UP,
	MOVE_DOWN,
	INDENT,
	OUTDENT,
	TOGGLE,
	SELECT_BLOCKS,
	ESCAPE,
	UP,
	DOWN,
	LEFT,
	RIGHT,
}

/** Where the cursor is inside a view, needed to decide whether an arrow leaves the block. */
data class CursorEdges(
	val firstLine: Boolean = false,
	val lastLine: Boolean = false,
	val atStart: Boolean = false,
	val atEnd: Boolean = false,
)

/**
 * Applies edits to the document of one editing session and owns its transient state: cursor, menus,
 * block selection and undo history. Native views report what the user does and are told what to show;
 * the document held here is what gets saved.
 */
@Stable
class BlockEditorController(
	initial: NoteDocument,
	private val history: EditHistory<EditorSnapshot> = EditHistory(),
	private val clock: () -> Long = System::currentTimeMillis,
	private val newId: () -> String = ::newBlockId,
) {
	private val source = initial
	private val baseline = initial.toBlockDocument()

	var document by mutableStateOf(baseline)
		private set

	val blocks
		get() = document.blocks.orEmpty()

	var onChange: (NoteDocument) -> Unit = {}
	var onRequest: (BlockRequest) -> Unit = {}
	var onBlur: () -> Unit = {}

	/** The block that has, or last had, the cursor. */
	var activeId by mutableStateOf<String?>(null)
		private set

	var focused by mutableStateOf(false)
		private set

	var selection by mutableStateOf(TextSelection())
		private set

	var focusRequest by mutableStateOf<FocusRequest?>(null)
		private set

	/** A block without text, such as an image, chosen with the keyboard. */
	var highlighted by mutableStateOf<String?>(null)
		private set

	var selecting by mutableStateOf(false)
		private set

	var selected by mutableStateOf(emptySet<String>())
		private set

	var trigger by mutableStateOf<Trigger?>(null)
		private set

	var menuIndex by mutableIntStateOf(0)
		private set

	var canUndo by mutableStateOf(history.canUndo)
		private set

	var canRedo by mutableStateOf(history.canRedo)
		private set

	private var context by mutableStateOf(EditorContext())
	private val handles = mutableMapOf<String, BlockHandle>()
	private var serial = 0
	/** The row on screen of each block whose row is not named after it. */
	private val rows = mutableMapOf<String, String>()
	private var rowSerial = 0
	/** The block created by the last typed shortcut: Backspace there restores the characters. */
	private var shortcutBlock: String? = null

	val activeBlock
		get() = blocks.firstOrNull { it.id == activeId }

	private fun block(id: String) = blocks.firstOrNull { it.id == id }

	/** Chooses a block that has no text for the block menu to act on. */
	fun highlight(id: String) {
		if (selecting) return
		onBlur()
		focused = false
		highlighted = id
	}

	// Views

	fun attach(id: String, handle: BlockHandle) {
		handles[id] = handle
	}

	fun detach(id: String, handle: BlockHandle) {
		if (handles[id] === handle) handles.remove(id)
	}

	/** What identifies a block's row on screen: normally the block itself. */
	fun rowKey(id: String) = rows[id] ?: id

	/**
	 * Takes the field being written along with the cursor, from one block to another. Moving the
	 * focus to a different field would reconnect the keyboard, and whatever is typed meanwhile
	 * would be lost.
	 */
	private fun carryField(from: String, to: String) {
		if (from == to || !focused || activeId != from) return
		val field = handles.remove(from) ?: return
		val row = rowKey(from)
		rows[from] = "row-${rowSerial++}"
		rows[to] = row
		handles[to] = field
		activeId = to
	}

	fun focus(caret: Caret) {
		if (block(caret.blockId)?.type?.textual != true) return
		activeId = caret.blockId
		selection = TextSelection(caret.start, caret.end)
		highlighted = null
		val request = FocusRequest(caret, ++serial)
		focusRequest = request
		deliver(request)
	}

	/** Gives a pending request to the view of its block as soon as there is one. */
	fun deliver(request: FocusRequest) {
		if (request != focusRequest) return
		val handle = handles[request.caret.blockId] ?: return
		val target = block(request.caret.blockId) ?: return
		handle.show(target)
		if (handle.focus(request.caret.start, request.caret.end) && focusRequest == request)
			focusRequest = null
	}

	fun focusChanged(id: String, hasFocus: Boolean) {
		if (hasFocus) {
			if (activeId != id) selection = TextSelection()
			activeId = id
			focused = true
			highlighted = null
			if (trigger?.blockId != id) trigger = null
		} else if (activeId == id) {
			focused = false
			trigger = null
		}
	}

	fun selectionChanged(id: String, start: Int, end: Int) {
		if (id != activeId) return
		selection = TextSelection(minOf(start, end), maxOf(start, end))
		trigger?.let { open ->
			val text = block(id)?.text.orEmpty()
			// The text may not have been reported yet: textChanged settles that case.
			if (start != end || start <= open.start && text.length > open.start) trigger = null
		}
	}

	// Changes

	private fun snapshot(caret: Caret? = null) =
		EditorSnapshot(
			blocks,
			caret ?: activeId?.let { Caret(it, selection.start, selection.end) },
		)

	private fun publish(next: NoteDocument) {
		if (next == document) return
		document = next
		canUndo = history.canUndo
		canRedo = history.canRedo
		// Returning to what was opened must not leave an older note marked as changed.
		onChange(if (next == baseline) source else next)
	}

	private fun show(next: List<Block>) {
		publish(document.copy(blocks = next))
		handles.forEach { (id, handle) ->
			next.firstOrNull { it.id == id }?.let(handle::show)
		}
	}

	private fun apply(edit: Edit, moveCursor: Boolean = true) {
		shortcutBlock = null
		if (edit.blocks != blocks) {
			history.record(snapshot())
			show(edit.blocks)
		}
		highlighted = edit.selected
		selected = selected.filterTo(mutableSetOf()) { id -> blocks.any { it.id == id } }
		if (moveCursor && !selecting) edit.focus?.let(::focus)
	}

	fun undo() {
		history.undo(snapshot())?.let(::restore)
	}

	fun redo() {
		history.redo(snapshot())?.let(::restore)
	}

	private fun restore(snapshot: EditorSnapshot) {
		shortcutBlock = null
		trigger = null
		highlighted = null
		show(retitled(snapshot.blocks))
		canUndo = history.canUndo
		canRedo = history.canRedo
		selected = selected.filterTo(mutableSetOf()) { id -> blocks.any { it.id == id } }
		val caret = snapshot.caret?.takeIf { BlockOps.visible(blocks).any { b -> b.id == it.blockId } }
		if (caret != null && !selecting) focus(caret)
	}

	/**
	 * A native view reports its new content. [typed] is what was inserted at [at] in place of
	 * [removed] characters.
	 */
	fun textChanged(
		id: String,
		text: String,
		marks: List<TextMark>,
		cursor: Int,
		at: Int,
		removed: Int,
		typed: String,
	) {
		val current = block(id) ?: return
		val updated = current.withText(text, marks)
		activeId = id
		selection = TextSelection(cursor, cursor)
		if (updated == current) return
		shortcutBlock = null
		history.record(snapshot(Caret(id, at + removed)), "type:$id", clock())
		publish(document.copy(blocks = BlockOps.replace(blocks, updated)))
		if (typed.isNotEmpty() && typed.last().isWhitespace()) history.seal()
		if (current.type == BlockType.CODE) {
			// Entering an empty last line leaves the code block.
			if (typed == "\n" && cursor == text.length && text.endsWith("\n\n")) leaveCode(id)
			return
		}
		if (current.type == BlockType.PARAGRAPH && typed.isNotEmpty() && applyShortcut(id, cursor))
			return
		updateTrigger(id, text, cursor, at, typed)
	}

	private fun applyShortcut(id: String, cursor: Int): Boolean {
		val current = block(id) ?: return false
		val spaced = Triggers.shortcut(current.text, cursor)
		val instant = Triggers.instantShortcut(current.text, cursor)
		if (spaced == null && instant == null) return false
		history.seal()
		history.record(snapshot(Caret(id, cursor)))
		val length = spaced?.remove ?: current.text.length
		val stripped =
			current.withText(
				current.text.substring(length),
				Marks.replace(current.marks, 0, length, 0),
			)
		val prepared = BlockOps.replace(blocks, stripped)
		val edit =
			if (instant == BlockType.DIVIDER)
				BlockOps.place(prepared, id, dividerBlock(id = newId()), newId)
			else {
				val converted = BlockOps.convert(prepared, id, spaced?.type ?: instant!!)
				val target = converted.blocks.first { it.id == id }
				converted.copy(
					blocks =
						BlockOps.replace(
							converted.blocks,
							target.copy(
								properties =
									target.properties.copy(
										checked = spaced?.checked == true,
										start = spaced?.start,
									)
							),
						),
					focus = Caret(id, 0),
				)
			}
		trigger = null
		show(edit.blocks)
		edit.focus?.let(::focus)
		shortcutBlock = edit.focus?.blockId
		return true
	}

	private fun leaveCode(id: String) {
		val current = block(id) ?: return
		val code = current.withText(current.text.trimEnd('\n'))
		val added = textBlock(id = newId())
		apply(BlockOps.insertAfter(BlockOps.replace(blocks, code), id, listOf(added)))
	}

	/** Line breaks that arrived with the text, from the keyboard or from its clipboard. */
	fun newlines(
		id: String,
		text: String,
		marks: List<TextMark>,
		at: Int,
		count: Int,
		fragment: (String) -> List<Block>,
	) {
		val current = block(id) ?: return
		val inserted = text.substring(at, at + count)
		val written =
			current.withText(
				text.removeRange(at, at + count),
				Marks.replace(marks, at, at + count, 0),
			)
		val before = snapshot(Caret(id, at))
		val prepared = BlockOps.replace(blocks, written)
		if (inserted == "\n" && trigger?.blockId == id && suggestions().isNotEmpty()) {
			show(prepared)
			choose()
			return
		}
		trigger = null
		shortcutBlock = null
		val edit =
			if (inserted == "\n") BlockOps.split(prepared, id, at, newId = newId)
			else BlockOps.paste(prepared, id, at, at, fragment(inserted), newId)
		history.record(before)
		if (inserted == "\n") edit.focus?.let { carryField(id, it.blockId) }
		show(edit.blocks)
		edit.focus?.let(::focus)
	}

	/** The Enter key. False lets the view write a line break, as code needs. */
	fun enter(id: String, start: Int, end: Int): Boolean {
		if (trigger?.blockId == id && suggestions().isNotEmpty()) {
			choose()
			return true
		}
		val current = block(id) ?: return false
		if (current.type == BlockType.CODE) {
			if (start == current.text.length && current.text.endsWith("\n")) {
				leaveCode(id)
				return true
			}
			return false
		}
		val edit = BlockOps.split(blocks, id, start, end, newId)
		edit.focus?.let { carryField(id, it.blockId) }
		apply(edit)
		return true
	}

	fun backspaceAtStart(id: String): Boolean {
		if (shortcutBlock == id && history.canUndo) {
			undo()
			return true
		}
		val edit = BlockOps.backspace(blocks, id) ?: return false
		trigger = null
		// Joining two blocks keeps the field in use, for the same reason as splitting one.
		if (edit.blocks.none { it.id == id }) edit.focus?.let { carryField(id, it.blockId) }
		apply(edit)
		return true
	}

	fun deleteAtEnd(id: String): Boolean {
		val edit = BlockOps.deleteForward(blocks, id) ?: return false
		apply(edit)
		return true
	}

	fun key(id: String, key: EditorKey, edges: CursorEdges = CursorEdges()): Boolean {
		val menu = if (trigger != null) suggestions() else emptyList()
		when (key) {
			EditorKey.UNDO -> undo()
			EditorKey.REDO -> redo()
			EditorKey.BOLD -> format(MarkKind.BOLD)
			EditorKey.ITALIC -> format(MarkKind.ITALIC)
			EditorKey.UNDERLINE -> format(MarkKind.UNDERLINE)
			EditorKey.STRIKE -> format(MarkKind.STRIKE)
			EditorKey.CODE -> format(MarkKind.CODE)
			EditorKey.HIGHLIGHT -> format(MarkKind.HIGHLIGHT)
			EditorKey.LINK -> onRequest(BlockRequest.LINK)
			EditorKey.DUPLICATE -> duplicate()
			EditorKey.MOVE_UP -> move(up = true)
			EditorKey.MOVE_DOWN -> move(up = false)
			EditorKey.INDENT -> indent()
			EditorKey.OUTDENT -> outdent()
			EditorKey.TOGGLE -> {
				val current = block(id) ?: return false
				when (current.type) {
					BlockType.CHECKLIST -> toggleChecked(id)
					BlockType.TOGGLE -> toggleCollapsed(id)
					else -> return false
				}
			}
			EditorKey.SELECT_BLOCKS -> {
				startSelection(id)
				selectAll()
			}
			EditorKey.ESCAPE ->
				when {
					trigger != null -> closeMenu()
					selecting -> endSelection()
					else -> onBlur()
				}
			EditorKey.UP ->
				return when {
					menu.isNotEmpty() -> moveHighlight(-1, menu.size)
					edges.firstLine -> neighbor(id, -1)
					else -> false
				}
			EditorKey.DOWN ->
				return when {
					menu.isNotEmpty() -> moveHighlight(1, menu.size)
					edges.lastLine -> neighbor(id, 1)
					else -> false
				}
			EditorKey.LEFT -> return edges.atStart && neighbor(id, -1)
			EditorKey.RIGHT -> return edges.atEnd && neighbor(id, 1)
		}
		return true
	}

	/** Moves the cursor to the previous or next block that holds text. */
	private fun neighbor(id: String, direction: Int): Boolean {
		val shown = BlockOps.visible(blocks).filter { it.type.textual }
		val index = shown.indexOfFirst { it.id == id }
		val target = shown.getOrNull(index + direction) ?: return false
		focus(Caret(target.id, if (direction < 0) target.text.length else 0))
		return true
	}

	// Menus

	fun updateContext(next: EditorContext) {
		if (next == context) return
		context = next
		val titled = retitled(blocks)
		if (titled != blocks) {
			// A renamed target is shown at once and stored with the next real change.
			document = document.copy(blocks = titled)
			handles.forEach { (id, handle) ->
				titled.firstOrNull { it.id == id }?.let(handle::show)
			}
		}
	}

	/** References follow their target when it is renamed. Missing targets keep the last name. */
	private fun retitled(source: List<Block>): List<Block> {
		if (!context.loaded) return source
		var changed = false
		val result = source.map { block ->
			val content = block.content
			if (content is BlockContent.NoteReference) {
				val title = context.target(content.noteId, content.noteCreatedAt)?.title
				if (title != null && title != content.title) {
					changed = true
					block.copy(content = content.copy(title = title))
				} else block
			} else {
				var text = block.text
				var marks = block.marks
				// From the end, so that earlier ranges stay where they are.
				marks
					.filter { it.kind == MarkKind.REFERENCE }
					.sortedByDescending { it.start }
					.forEach { mark ->
						val title = context.target(mark.value, mark.target)?.title
						if (title == null || text.substring(mark.start, mark.end) == "@$title")
							return@forEach
						val label = "@$title"
						text = text.replaceRange(mark.start, mark.end, label)
						val current = marks.first { it.start == mark.start && it.kind == mark.kind }
						marks =
							Marks.replace(marks - current, mark.start, mark.end, label.length) +
								mark.copy(end = mark.start + label.length)
					}
				if (text == block.text) block
				else {
					changed = true
					block.withText(text, marks)
				}
			}
		}
		return if (changed) result else source
	}

	private fun updateTrigger(id: String, text: String, cursor: Int, at: Int, typed: String) {
		val opened =
			listOf(Triggers.SLASH, Triggers.MENTION).firstOrNull {
				typed.isNotEmpty() && typed.last() == it && Triggers.opens(text, cursor, it)
			}
		if (opened != null) {
			trigger = Trigger(opened, id, cursor - 1)
			menuIndex = 0
			return
		}
		val open = trigger ?: return
		val query = if (open.blockId == id) Triggers.query(text, open, cursor) else null
		val next = query?.let { open.copy(query = it) }
		trigger = next
		menuIndex = 0
		// A finished word that matches nothing is just text.
		if (next != null && next.query.endsWith(' ') && suggestions().isEmpty()) trigger = null
	}

	/** What the open menu offers. */
	fun suggestions(): List<Suggestion> {
		val open = trigger ?: return emptyList()
		return if (open.symbol == Triggers.SLASH)
			SlashCommands.search(open.query).map { Suggestion.Command(it) }
		else notes(open.query).take(MAX_MENTIONS).map { Suggestion.Note(it) }
	}

	/** Notes that can be referenced, matching [query] by title. */
	fun notes(query: String): List<NoteTarget> {
		val term = SlashCommands.fold(query)
		return context.notes.filter {
			!it.isReminder && (context.inStudy || !it.isStudyNote) && term in SlashCommands.fold(it.title)
		}
	}

	private fun moveHighlight(direction: Int, size: Int): Boolean {
		menuIndex = (menuIndex + direction + size) % size
		return true
	}

	fun closeMenu() {
		trigger = null
	}

	fun choose(suggestion: Suggestion? = suggestions().getOrNull(menuIndex)) {
		val open = trigger ?: return
		val current = block(open.blockId) ?: return
		trigger = null
		if (suggestion == null) return
		val end = open.end.coerceAtMost(current.text.length)
		when (suggestion) {
			is Suggestion.Note -> insertReference(current.id, open.start, end, suggestion.target)
			is Suggestion.Command -> {
				val cleared =
					current.withText(
						current.text.removeRange(open.start, end),
						Marks.replace(current.marks, open.start, end, 0),
					)
				val prepared = BlockOps.replace(blocks, cleared)
				history.seal()
				val type = suggestion.command.type
				val request = request(type)
				if (request != null) {
					apply(Edit(prepared, Caret(current.id, open.start)))
					onRequest(request)
				} else apply(BlockOps.place(prepared, current.id, empty(type), newId))
			}
		}
	}

	private fun request(type: BlockType) =
		when (type) {
			BlockType.IMAGE -> BlockRequest.IMAGE
			BlockType.LINK -> BlockRequest.LINK
			BlockType.NOTE_REFERENCE -> BlockRequest.NOTE
			else -> null
		}

	private fun empty(type: BlockType) =
		if (type == BlockType.DIVIDER) dividerBlock(id = newId())
		else textBlock(type = type, id = newId())

	// Insertion

	/** The block menus act on: the highlighted one, the active one or the last. */
	val anchorId
		get() =
			highlighted?.takeIf { block(it) != null }
				?: activeId?.takeIf { block(it) != null }
				?: blocks.lastOrNull()?.id

	/** Adds a block chosen from the add menu, asking first for what it needs. */
	fun add(type: BlockType) {
		val request = request(type)
		if (request != null) onRequest(request) else insert(empty(type))
	}

	fun insert(chosen: Block, after: String? = anchorId) {
		trigger = null
		apply(BlockOps.place(blocks, after, chosen, newId))
	}

	fun insertAbove() {
		val id = anchorId ?: return
		apply(BlockOps.insertBefore(blocks, id, listOf(textBlock(id = newId()))))
	}

	fun insertBelow() {
		val id = anchorId ?: return
		apply(BlockOps.insertAfter(blocks, id, listOf(textBlock(id = newId()))))
	}

	/** Puts the cursor after everything, adding a line when the note does not end in one. */
	fun writeAtEnd() {
		val last = blocks.lastOrNull()
		val shown = BlockOps.visible(blocks).lastOrNull()
		if (
			last != null &&
				shown?.id == last.id &&
				last.type == BlockType.PARAGRAPH &&
				last.depth == 0
		)
			focus(Caret(last.id, last.text.length))
		else {
			val added = textBlock(id = newId())
			apply(Edit(blocks + added, Caret(added.id, 0)))
		}
	}

	/** Adds external blocks below the chosen one, or at the end. */
	fun append(added: List<Block>, after: String? = null) {
		if (added.isEmpty()) return
		val copies = added.map { it.copy(id = newId()) }
		history.seal()
		apply(BlockOps.insertAfter(blocks, after, copies))
	}

	fun paste(id: String, start: Int, end: Int, fragment: List<Block>) {
		trigger = null
		history.seal()
		apply(BlockOps.paste(blocks, id, start, end, fragment, newId))
	}

	/** Inserts dictated or suggested text at the cursor, separating it from the words around it. */
	fun insertText(value: String) {
		if (value.isBlank()) return
		val target = activeBlock?.takeIf { it.type.textual }
		if (target == null) {
			append(listOf(textBlock(value)), blocks.lastOrNull()?.id)
			return
		}
		val start = selection.start.coerceIn(0, target.text.length)
		val end = selection.end.coerceIn(start, target.text.length)
		val prefix =
			if (start > 0 && !target.text[start - 1].isWhitespace() && !value.first().isWhitespace())
				" "
			else ""
		val suffix =
			if (
				end < target.text.length &&
					!target.text[end].isWhitespace() &&
					!value.last().isWhitespace()
			)
				" "
			else ""
		paste(target.id, start, end, listOf(textBlock(prefix + value + suffix)))
	}

	/** Writes an inline reference over [start]..<[end] of a text block. */
	private fun insertReference(
		id: String,
		start: Int,
		end: Int,
		target: NoteTarget,
		separate: Boolean = false,
	) {
		val current = block(id) ?: return
		val label = "@" + target.title
		val prefix =
			if (separate && start > 0 && !current.text[start - 1].isWhitespace()) " " else ""
		val suffix = if (current.text.getOrNull(end)?.isWhitespace() == true) "" else " "
		val inserted = prefix + label + suffix
		val from = start + prefix.length
		val mark =
			TextMark(
				from,
				from + label.length,
				MarkKind.REFERENCE,
				target.id,
				target = target.createdAt,
			)
		val updated =
			current.withText(
				current.text.replaceRange(start, end, inserted),
				Marks.replace(current.marks, start, end, inserted.length) + mark,
			)
		history.seal()
		apply(Edit(BlockOps.replace(blocks, updated), Caret(id, from + label.length + 1)))
	}

	/** A reference chosen from the note picker: inline when writing, otherwise as its own block. */
	fun reference(target: NoteTarget) {
		val current = block(anchorId ?: "")
		if (
			current != null &&
				current.type.textual &&
				current.type != BlockType.CODE &&
				!current.isBlank
		) {
			val inCursor = current.id == activeId
			val start =
				if (inCursor) selection.start.coerceIn(0, current.text.length)
				else current.text.length
			val end =
				if (inCursor) selection.end.coerceIn(start, current.text.length)
				else current.text.length
			insertReference(current.id, start, end, target, separate = true)
		} else insert(referenceBlock(target.id, target.createdAt, target.title, newId()))
	}

	// Formatting

	/** The range formatting applies to: the selection, or the whole block without one. */
	private fun formatRange(block: Block): IntRange? {
		val start = selection.start.coerceIn(0, block.text.length)
		val end = selection.end.coerceIn(start, block.text.length)
		return when {
			block.text.isEmpty() -> null
			start == end -> 0 until block.text.length
			else -> start until end
		}
	}

	fun format(kind: String, value: Int = 0) {
		val current = activeBlock?.takeIf { it.type.textual && it.type != BlockType.CODE } ?: return
		val range = formatRange(current) ?: return
		val mark = TextMark(range.first, range.last + 1, kind, value)
		restyle(current, Marks.toggle(current.marks, mark, current.text.length))
	}

	fun clearFormat() {
		val current = activeBlock?.takeIf { it.type.textual } ?: return
		val range = formatRange(current) ?: return
		restyle(
			current,
			Marks.remove(current.marks, range.first, range.last + 1) {
				it != MarkKind.REFERENCE
			},
		)
	}

	private fun restyle(current: Block, marks: List<TextMark>) {
		history.seal()
		apply(
			Edit(
				BlockOps.replace(blocks, current.withText(current.text, marks)),
				Caret(current.id, selection.start, selection.end),
			)
		)
	}

	/** Kinds of formatting covering the whole selection. */
	val activeKinds: Set<String>
		get() {
			val current = activeBlock ?: return emptySet()
			val start = selection.start
			val end = selection.end
			return current.marks
				.filter {
					it.start <= start && it.end >= end && (start < end || start > it.start)
				}
				.mapTo(mutableSetOf()) { it.kind }
		}

	/** The link under the cursor or selection. */
	val activeLink: TextMark?
		get() =
			activeBlock?.marks?.firstOrNull {
				it.kind == MarkKind.LINK &&
					it.start <= selection.start &&
					it.end >= selection.end
			}

	/** The link block chosen with the block menu, which link editing then changes. */
	val chosenLink: Block?
		get() = highlighted?.let(::block)?.takeIf { it.type == BlockType.LINK }

	/** The text a new link would cover. */
	val selectedText: String
		get() {
			val current = activeBlock ?: return ""
			val start = selection.start.coerceIn(0, current.text.length)
			return current.text.substring(start, selection.end.coerceIn(start, current.text.length))
		}

	/**
	 * Links the selection or the link under the cursor. Without either, writes [label] at the
	 * cursor, or adds a link block when the line is empty.
	 */
	fun link(url: String, label: String = "") {
		val card = chosenLink
		if (card != null) {
			replaceBlock(card.copy(content = BlockContent.Link(url, label)))
			return
		}
		val current = activeBlock
		if (current == null || !current.type.textual || current.type == BlockType.CODE || current.isBlank) {
			insert(linkBlock(url, label, newId()))
			return
		}
		val existing = activeLink
		var start = existing?.start ?: selection.start.coerceIn(0, current.text.length)
		var end = existing?.end ?: selection.end.coerceIn(start, current.text.length)
		var text = current.text
		var marks = current.marks
		val wanted = label.ifBlank { if (start < end) text.substring(start, end) else url }
		if (start == end || wanted != text.substring(start, end)) {
			text = text.replaceRange(start, end, wanted)
			marks = Marks.replace(marks, start, end, wanted.length)
			end = start + wanted.length
		}
		marks =
			Marks.remove(marks, start, end) { it == MarkKind.LINK } +
				TextMark(start, end, MarkKind.LINK, url = url)
		history.seal()
		apply(Edit(BlockOps.replace(blocks, current.withText(text, marks)), Caret(current.id, end)))
	}

	fun removeLink() {
		val current = activeBlock ?: return
		val link = activeLink ?: return
		restyle(current, current.marks - link)
	}

	fun align(value: Int) {
		val current = block(anchorId ?: return) ?: return
		apply(
			Edit(
				BlockOps.replace(
					blocks,
					current.copy(properties = current.properties.copy(align = value)),
				),
				Caret(current.id, selection.start, selection.end),
			)
		)
	}

	// Block actions

	/** The blocks an action applies to. */
	private val targets: Set<String>
		get() = if (selecting) selected else setOfNotNull(anchorId)

	private fun cursor(edit: Edit): Edit {
		// Keep writing where the cursor was.
		val current = activeBlock ?: return edit
		return if (edit.focus == null && current.type.textual && highlighted == null && focused)
			edit.copy(focus = Caret(current.id, selection.start, selection.end))
		else edit
	}

	fun move(up: Boolean) {
		val ids = targets
		val edit = if (up) BlockOps.moveUp(blocks, ids) else BlockOps.moveDown(blocks, ids)
		val kept = highlighted
		apply(cursor(edit).copy(selected = kept))
	}

	fun indent() {
		apply(cursor(BlockOps.indent(blocks, targets)).copy(selected = highlighted))
	}

	fun outdent() {
		apply(cursor(BlockOps.outdent(blocks, targets)).copy(selected = highlighted))
	}

	fun duplicate() {
		val edit = BlockOps.duplicate(blocks, targets, newId)
		history.seal()
		apply(edit)
	}

	fun delete() {
		history.seal()
		apply(BlockOps.delete(blocks, targets))
		if (selecting && selected.isEmpty()) endSelection()
	}

	fun delete(id: String) {
		history.seal()
		apply(BlockOps.delete(blocks, setOf(id)), moveCursor = focused)
	}

	fun convert(type: BlockType) {
		var result = blocks
		var focus: Caret? = null
		targets.forEach { id ->
			val edit = BlockOps.convert(result, id, type, newId)
			result = edit.blocks
			focus = edit.focus ?: focus
		}
		history.seal()
		apply(Edit(result, focus))
	}

	fun replaceBlock(updated: Block) {
		history.seal()
		apply(Edit(BlockOps.replace(blocks, updated)))
	}

	/** Moves an image, link or other block one position among its neighbours. */
	fun move(id: String, up: Boolean) {
		val edit =
			if (up) BlockOps.moveUp(blocks, setOf(id)) else BlockOps.moveDown(blocks, setOf(id))
		apply(edit, moveCursor = false)
	}

	/** What a drag chooses: the block itself, or the whole selection it belongs to. */
	private fun draggedWith(draggedId: String) =
		if (selecting && draggedId in selected) selected else setOf(draggedId)

	/** Every block that moves when [draggedId] is dragged, nested content included. */
	fun movingWith(draggedId: String): Set<String> =
		BlockOps.subtrees(blocks, draggedWith(draggedId)).mapTo(mutableSetOf()) { it.id }

	/** Drops the dragged block, with the rest of the selection, before another one. */
	fun drop(draggedId: String, beforeId: String?) {
		val ids = draggedWith(draggedId)
		history.seal()
		apply(cursor(BlockOps.moveBefore(blocks, ids, beforeId)))
	}

	fun toggleChecked(id: String) {
		history.seal()
		shortcutBlock = null
		history.record(snapshot())
		show(BlockOps.toggleChecked(blocks, id))
	}

	/** Folding is a way of looking at the note, so it is stored but not part of undo. */
	fun toggleCollapsed(id: String) {
		show(BlockOps.toggleCollapsed(blocks, id))
		val active = activeId
		if (active != null && BlockOps.visible(blocks).none { it.id == active }) {
			focus(Caret(id, block(id)?.text?.length ?: 0))
		}
	}

	// Block selection

	fun startSelection(id: String? = anchorId) {
		trigger = null
		selecting = true
		selected = setOfNotNull(id)
		onBlur()
	}

	fun toggleSelected(id: String) {
		selected = if (id in selected) selected - id else selected + id
	}

	fun selectAll() {
		selected = blocks.mapTo(mutableSetOf()) { it.id }
	}

	fun endSelection() {
		selecting = false
		selected = emptySet()
	}

	/** The selected blocks with their content, for the clipboard. */
	fun selectedBlocks(): List<Block> = BlockOps.subtrees(blocks, targets)

	// Document

	/** Applies a change prepared elsewhere as a single undoable step. */
	fun transform(edit: Edit) {
		trigger = null
		history.seal()
		apply(edit)
	}

	/** Changes details outside the body, which undo does not cover. */
	fun update(transform: (NoteDocument) -> NoteDocument) {
		publish(transform(document))
	}

	companion object {
		const val MAX_MENTIONS = 6
	}
}

/**
 * Keeps the undo history of an editing session while its screen is recreated, as after a rotation or
 * a visit to a referenced note. A body replaced from storage starts a new one.
 */
class EditorHistoryStore {
	private var revision: Int? = null
	private var history = EditHistory<EditorSnapshot>()

	fun forRevision(next: Int): EditHistory<EditorSnapshot> {
		if (revision != null && revision != next) history = EditHistory()
		revision = next
		return history
	}
}
