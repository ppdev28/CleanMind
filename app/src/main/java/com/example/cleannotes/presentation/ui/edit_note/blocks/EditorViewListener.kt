package com.example.cleannotes.presentation.ui.edit_note.blocks

import android.content.ClipData
import android.content.Context
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.textBlock
import com.example.cleannotes.presentation.ui.edit_note.EditorMedia

/** Translates what happens in the native fields into editor operations. */
internal class EditorViewListener(
	private val controller: BlockEditorController,
	private val media: EditorMedia,
	private val context: Context,
	/** The block an imported image has to follow. */
	private val imageAnchor: (String) -> Unit,
	private val reference: (Int, Long) -> Unit,
	private val link: (String) -> Unit,
) : BlockEditText.Listener {
	override fun textChanged(
		id: String,
		text: String,
		marks: List<TextMark>,
		cursor: Int,
		at: Int,
		removed: Int,
		typed: String,
	) = controller.textChanged(id, text, marks, cursor, at, removed, typed)

	override fun newlines(id: String, text: String, marks: List<TextMark>, at: Int, count: Int) =
		controller.newlines(id, text, marks, at, count) { ClipboardBlocks.fragment(it) }

	override fun enter(id: String, start: Int, end: Int) =
		controller.enter(id, minOf(start, end), maxOf(start, end))

	override fun backspaceAtStart(id: String) = controller.backspaceAtStart(id)

	override fun deleteAtEnd(id: String) = controller.deleteAtEnd(id)

	override fun key(id: String, key: EditorKey, edges: CursorEdges) =
		controller.key(id, key, edges)

	override fun selectionChanged(id: String, start: Int, end: Int) =
		controller.selectionChanged(id, start, end)

	override fun focusChanged(id: String, focused: Boolean) = controller.focusChanged(id, focused)

	override fun paste(id: String, start: Int, end: Int, clip: ClipData, plain: Boolean): Boolean {
		imageAnchor(id)
		if (!plain && media.pasteImages(context, clip)) return true
		val fragment =
			ClipboardBlocks.read(clip, plain)
				?: clip
					.takeIf { it.itemCount > 0 }
					?.getItemAt(0)
					?.coerceToText(context)
					?.takeIf { it.isNotEmpty() }
					?.let { listOf(textBlock(it.toString())) }
				?: return false
		controller.paste(id, start, end, fragment)
		return true
	}

	override fun openReference(noteId: Int, createdAt: Long) = reference(noteId, createdAt)

	override fun openLink(url: String) = link(url)
}
