package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.NoteDocument

/**
 * One change to the body of a note. [target] and [after] are the blocks as they were seen when the
 * change was described.
 */
data class BlockEdit(
	val op: Op,
	/** The block that is rewritten, deleted or moved. Null for an insertion. */
	val target: Block? = null,
	/** The block that an inserted or moved one follows. Null means an end of the note. */
	val after: Block? = null,
	/** With no [after]: the beginning of the note instead of its end. */
	val atStart: Boolean = false,
	val type: BlockType? = null,
	val text: String? = null,
	val checked: Boolean? = null,
	val depth: Int? = null,
) {
	enum class Op {
		UPDATE,
		INSERT,
		MOVE,
		DELETE,
	}
}

/**
 * Applies [edits] to the note, converting an older one first. Returns null, changing nothing, when a
 * block they name was edited or removed in the meantime.
 */
fun NoteDocument.applyEdits(edits: List<BlockEdit>): NoteDocument? {
	val document = toBlockDocument()
	val original = document.blocks.orEmpty()
	val current = original.associateBy { it.id }
	val stale =
		edits.any { edit ->
			edit.target != null && current[edit.target.id] != edit.target ||
				edit.after != null && edit.after.id !in current
		}
	if (stale) return null
	val blocks = original.toMutableList()
	/** The last block placed at each point, so several keep the order in which they were given. */
	val tails = mutableMapOf<String, String>()

	fun place(block: Block, edit: BlockEdit) {
		val key = edit.after?.id ?: if (edit.atStart) "start" else "end"
		val tail = tails[key]?.let { id -> blocks.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
		val position =
			when {
				tail != null -> tail + 1
				edit.after != null -> blocks.indexOfFirst { it.id == edit.after.id } + 1
				edit.atStart -> 0
				// The empty line left for writing stays last.
				blocks.lastOrNull()?.let { it.type == BlockType.PARAGRAPH && it.text.isEmpty() } ==
					true -> blocks.lastIndex
				else -> blocks.size
			}
		blocks.add(position, block)
		tails[key] = block.id
	}

	// Deletions come last: a deleted block may still mark where its replacement goes.
	edits.sortedBy { it.op }.forEach { edit ->
		val id = edit.target?.id
		val index = blocks.indexOfFirst { it.id == id }
		when (edit.op) {
			BlockEdit.Op.UPDATE -> blocks[index] = blocks[index].changed(edit)
			BlockEdit.Op.INSERT ->
				place(
					if (edit.type == BlockType.DIVIDER) dividerBlock(edit.depth ?: 0)
					else
						textBlock(
							edit.text.orEmpty(),
							edit.type ?: BlockType.PARAGRAPH,
							depth = edit.depth ?: 0,
							checked = edit.checked == true,
						),
					edit,
				)
			BlockEdit.Op.MOVE ->
				if (edit.after?.id != id) {
					val moved = blocks.removeAt(index)
					place(moved.withDepth(edit.depth ?: moved.depth), edit)
				}
			BlockEdit.Op.DELETE -> if (index >= 0) blocks.removeAt(index)
		}
	}
	return document.copy(
		blocks = BlockOps.normalize(blocks.ifEmpty { listOf(textBlock()) })
	)
}

/** Formatting survives a change of type or state; rewritten words keep their links. */
private fun Block.changed(edit: BlockEdit): Block {
	var result = copy(type = edit.type ?: type)
	if (edit.text != null && edit.text != text)
		result = BlockRewrite.relink(listOf(this), listOf(result.withText(edit.text, emptyList())))[0]
	return result.copy(
		properties =
			result.properties.copy(
				checked =
					result.type == BlockType.CHECKLIST && (edit.checked ?: result.properties.checked),
				depth = edit.depth ?: result.depth,
			)
	)
}
