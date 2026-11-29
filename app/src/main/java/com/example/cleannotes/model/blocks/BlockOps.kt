package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark

/** Where the cursor belongs after an operation. */
data class Caret(val blockId: String, val start: Int, val end: Int = start)

/** [selected] asks the editor to highlight a block that has no cursor, such as an image. */
data class Edit(val blocks: List<Block>, val focus: Caret? = null, val selected: String? = null)

/**
 * Every structural change to a note, as pure functions over its ordered blocks. Nesting is expressed
 * by depth: a block's subtree is itself followed by the deeper blocks after it.
 */
object BlockOps {
	const val MAX_DEPTH = 5

	/** Keeps at least one block and a depth that always has a parent to belong to. */
	fun normalize(blocks: List<Block>): List<Block> {
		if (blocks.isEmpty()) return listOf(textBlock())
		var previous = -1
		var changed = false
		val result = blocks.map { block ->
			val depth = block.depth.coerceIn(0, minOf(previous + 1, MAX_DEPTH))
			previous = depth
			block.withDepth(depth).also { if (it !== block) changed = true }
		}
		return if (changed) result else blocks
	}

	/** Index after the last descendant of the block at [index]. */
	fun subtreeEnd(blocks: List<Block>, index: Int): Int {
		var end = index + 1
		while (end < blocks.size && blocks[end].depth > blocks[index].depth) end++
		return end
	}

	fun hasChildren(blocks: List<Block>, index: Int) = subtreeEnd(blocks, index) > index + 1

	/** What is on screen: the content of collapsed toggles is hidden, never removed. */
	fun visible(blocks: List<Block>): List<Block> {
		if (blocks.none { it.collapsed }) return blocks
		val result = mutableListOf<Block>()
		var index = 0
		while (index < blocks.size) {
			result += blocks[index]
			index = if (blocks[index].collapsed) subtreeEnd(blocks, index) else index + 1
		}
		return result
	}

	/** The number shown by each numbered block. Runs continue across nested content. */
	fun numbers(blocks: List<Block>): Map<String, Int> {
		val result = mutableMapOf<String, Int>()
		val next = IntArray(MAX_DEPTH + 1) { 0 }
		blocks.forEach { block ->
			val depth = block.depth.coerceIn(0, MAX_DEPTH)
			for (deeper in depth + 1..MAX_DEPTH) next[deeper] = 0
			if (block.type == BlockType.NUMBERED) {
				val number = block.properties.start ?: (next[depth] + 1)
				result[block.id] = number
				next[depth] = number
			} else next[depth] = 0
		}
		return result
	}

	fun replace(blocks: List<Block>, block: Block) =
		blocks.map { if (it.id == block.id) block else it }

	fun split(
		blocks: List<Block>,
		id: String,
		from: Int,
		to: Int = from,
		newId: () -> String = ::newBlockId,
	): Edit {
		val index = blocks.indexOfFirst { it.id == id }
		val block = blocks.getOrNull(index)
		if (block == null || !block.type.textual) return Edit(blocks)
		val start = from.coerceIn(0, block.text.length)
		val end = to.coerceIn(start, block.text.length)
		val text = block.text.removeRange(start, end)
		val marks = Marks.replace(block.marks, start, end, 0)
		if (text.isEmpty() && block.type != BlockType.PARAGRAPH) {
			// Entering an empty item leaves the list, one level at a time.
			return if (block.type.listItem && block.depth > 0) outdent(blocks, setOf(id))
				.copy(focus = Caret(id, 0))
			else convert(blocks, id, BlockType.PARAGRAPH).copy(focus = Caret(id, 0))
		}
		val result = blocks.toMutableList()
		if (start == 0 && text.isNotEmpty()) {
			val type = if (block.type.listItem) block.type else BlockType.PARAGRAPH
			result[index] = block.withText(text, marks)
			result.add(index, textBlock(type = type, depth = block.depth, id = newId()))
			return Edit(normalize(result), Caret(id, 0))
		}
		val head = block.withText(text.substring(0, start), Marks.slice(marks, 0, start))
		val tail = text.substring(start)
		val tailMarks = Marks.slice(marks, start, text.length)
		result[index] = head
		val toggle = block.type == BlockType.TOGGLE
		val intoToggle = toggle && !block.collapsed && tail.isEmpty()
		val type =
			when {
				intoToggle -> BlockType.PARAGRAPH
				block.type.listItem -> block.type
				(block.type.heading ||
					block.type == BlockType.QUOTE ||
					block.type == BlockType.CALLOUT) && tail.isNotEmpty() -> block.type
				else -> BlockType.PARAGRAPH
			}
		val nested = intoToggle || !toggle && hasChildren(blocks, index)
		val depth = (if (nested) block.depth + 1 else block.depth).coerceAtMost(MAX_DEPTH)
		val added =
			textBlock(tail, type, tailMarks, depth, id = newId()).let {
				it.copy(properties = it.properties.copy(align = block.properties.align))
			}
		// A sibling of a toggle goes after its content, which stays with the original.
		val position = if (toggle && !intoToggle) subtreeEnd(blocks, index) else index + 1
		result.add(position, added)
		return Edit(normalize(result), Caret(added.id, 0))
	}

	/** Backspace with the cursor at the first character. Null when there is nothing to do. */
	fun backspace(blocks: List<Block>, id: String): Edit? {
		val index = blocks.indexOfFirst { it.id == id }
		val block = blocks.getOrNull(index)
		if (block == null || !block.type.textual) return null
		// Formatting goes away before any text is joined.
		if (block.type != BlockType.PARAGRAPH)
			return if (block.type.listItem && block.depth > 0)
				outdent(blocks, setOf(id)).copy(focus = Caret(id, 0))
			else convert(blocks, id, BlockType.PARAGRAPH).copy(focus = Caret(id, 0))
		if (block.depth > 0) return outdent(blocks, setOf(id)).copy(focus = Caret(id, 0))
		val shown = visible(blocks)
		val position = shown.indexOfFirst { it.id == id }
		val previous = shown.getOrNull(position - 1)
		if (previous == null) {
			if (block.text.isNotEmpty() || blocks.size == 1) return null
			val remaining = normalize(blocks - block)
			return Edit(remaining, firstCaret(remaining, 0))
		}
		fun without(removed: Block) = normalize(blocks.filterNot { it.id == removed.id })
		if (previous.type.textual) {
			val end = Caret(previous.id, previous.text.length)
			return when {
				block.text.isEmpty() -> Edit(without(block), end)
				// Prose is never poured into a code block.
				previous.type == BlockType.CODE -> Edit(blocks, end)
				else -> Edit(without(block).let { replace(it, join(previous, block)) }, end)
			}
		}
		if (previous.type == BlockType.DIVIDER) return Edit(without(previous), Caret(id, 0))
		if (block.text.isNotEmpty()) return Edit(blocks, selected = previous.id)
		val before = shown.take(position).lastOrNull { it.type.textual }
		return Edit(
			without(block),
			before?.let { Caret(it.id, it.text.length) },
			if (before == null) previous.id else null,
		)
	}

	/** Delete with the cursor after the last character: brings the next block up. */
	fun deleteForward(blocks: List<Block>, id: String): Edit? {
		val shown = visible(blocks)
		val block = shown.firstOrNull { it.id == id } ?: return null
		val next = shown.getOrNull(shown.indexOf(block) + 1) ?: return null
		val end = Caret(id, block.text.length)
		return when {
			next.type == BlockType.DIVIDER -> Edit(normalize(blocks - next), end)
			!next.type.textual -> Edit(blocks, selected = next.id)
			block.type == BlockType.CODE && next.text.isNotEmpty() -> null
			else -> Edit(replace(normalize(blocks - next), join(block, next)), end)
		}
	}

	private fun join(first: Block, second: Block) =
		first.withText(
			first.text + second.text,
			first.marks + Marks.shift(second.marks, first.text.length),
		)

	/** The first text position at or after [from], preferring earlier blocks when there is none. */
	private fun firstCaret(blocks: List<Block>, from: Int): Caret? {
		val shown = visible(blocks)
		val index = from.coerceIn(0, shown.lastIndex)
		val block =
			shown.drop(index).firstOrNull { it.type.textual }
				?: shown.take(index).lastOrNull { it.type.textual }
		return block?.let { Caret(it.id, 0) }
	}

	/** Adds [added] after the block and its content, at the same level. */
	fun insertAfter(blocks: List<Block>, id: String?, added: List<Block>): Edit {
		if (added.isEmpty()) return Edit(blocks)
		val index = blocks.indexOfFirst { it.id == id }
		val position = if (index < 0) blocks.size else subtreeEnd(blocks, index)
		val depth = blocks.getOrNull(index)?.depth ?: 0
		return inserted(blocks, position, added.map { it.withDepth(it.depth + depth) })
	}

	fun insertBefore(blocks: List<Block>, id: String, added: List<Block>): Edit {
		val index = blocks.indexOfFirst { it.id == id }
		if (index < 0 || added.isEmpty()) return Edit(blocks)
		return inserted(blocks, index, added.map { it.withDepth(it.depth + blocks[index].depth) })
	}

	private fun inserted(blocks: List<Block>, position: Int, added: List<Block>): Edit {
		val result = normalize(blocks.toMutableList().apply { addAll(position, added) })
		val last = added.last()
		return Edit(
			result,
			if (last.type.textual) Caret(last.id, last.text.length) else null,
			if (last.type.textual) null else last.id,
		)
	}

	/** Selected blocks in order, leaving out those already moved along with a selected parent. */
	fun roots(blocks: List<Block>, ids: Set<String>): List<String> {
		val result = mutableListOf<String>()
		var index = 0
		while (index < blocks.size) {
			if (blocks[index].id in ids) {
				result += blocks[index].id
				index = subtreeEnd(blocks, index)
			} else index++
		}
		return result
	}

	/** The selected blocks with everything nested inside them. */
	fun subtrees(blocks: List<Block>, ids: Set<String>): List<Block> =
		roots(blocks, ids).flatMap { id ->
			val index = blocks.indexOfFirst { it.id == id }
			blocks.subList(index, subtreeEnd(blocks, index))
		}

	fun delete(blocks: List<Block>, ids: Set<String>): Edit {
		val removed = subtrees(blocks, ids).mapTo(mutableSetOf()) { it.id }
		if (removed.isEmpty()) return Edit(blocks)
		val first = blocks.indexOfFirst { it.id in removed }
		val remaining = normalize(blocks.filterNot { it.id in removed })
		val before =
			visible(remaining)
				.takeWhile { block -> blocks.indexOfFirst { it.id == block.id } in 0 until first }
				.lastOrNull { it.type.textual }
		return Edit(
			remaining,
			before?.let { Caret(it.id, it.text.length) } ?: firstCaret(remaining, 0),
		)
	}

	/** Copies each selection after the original, with new identifiers. */
	fun duplicate(blocks: List<Block>, ids: Set<String>, newId: () -> String = ::newBlockId): Edit {
		val result = blocks.toMutableList()
		var focus: Caret? = null
		var selected: String? = null
		roots(blocks, ids).asReversed().forEach { id ->
			val index = result.indexOfFirst { it.id == id }
			val end = subtreeEnd(result, index)
			val copies = result.subList(index, end).map { it.copy(id = newId()) }
			result.addAll(end, copies)
			val root = copies.first()
			focus = if (root.type.textual) Caret(root.id, root.text.length) else null
			selected = if (root.type.textual) null else root.id
		}
		return Edit(result, focus, selected)
	}

	fun moveUp(blocks: List<Block>, ids: Set<String>): Edit {
		var result = blocks
		val roots = roots(blocks, ids)
		roots.forEach { id ->
			val start = result.indexOfFirst { it.id == id }
			if (start <= 0) return@forEach
			val end = subtreeEnd(result, start)
			// The previous sibling with its content, or the parent.
			var target = start - 1
			while (target > 0 && result[target].depth > result[start].depth) target--
			if (result[target].id in roots) return@forEach
			result =
				result.subList(0, target) +
					result.subList(start, end) +
					result.subList(target, start) +
					result.subList(end, result.size)
			result = normalize(result)
		}
		return Edit(reveal(result, ids))
	}

	fun moveDown(blocks: List<Block>, ids: Set<String>): Edit {
		var result = blocks
		val roots = roots(blocks, ids)
		roots.asReversed().forEach { id ->
			val start = result.indexOfFirst { it.id == id }
			if (start < 0) return@forEach
			val end = subtreeEnd(result, start)
			if (end >= result.size || result[end].id in roots) return@forEach
			val next =
				if (result[end].depth < result[start].depth) end + 1 else subtreeEnd(result, end)
			result =
				result.subList(0, start) +
					result.subList(end, next) +
					result.subList(start, end) +
					result.subList(next, result.size)
			result = normalize(result)
		}
		return Edit(reveal(result, ids))
	}

	/** Moves the selection in front of [beforeId], or to the end when it is null. */
	fun moveBefore(blocks: List<Block>, ids: Set<String>, beforeId: String?): Edit {
		val groups =
			roots(blocks, ids).map { id ->
				val index = blocks.indexOfFirst { it.id == id }
				blocks.subList(index, subtreeEnd(blocks, index))
			}
		val moving = groups.flatten().mapTo(mutableSetOf()) { it.id }
		if (moving.isEmpty() || beforeId in moving) return Edit(blocks)
		val result = blocks.filterNot { it.id in moving }.toMutableList()
		var position =
			if (beforeId == null) result.size else result.indexOfFirst { it.id == beforeId }
		if (position < 0) return Edit(blocks)
		val following = result.getOrNull(position)?.depth ?: 0
		groups.forEach { group ->
			val highest = result.getOrNull(position - 1)?.depth?.plus(1) ?: 0
			// Never adopt the blocks that follow: they keep the parent they had.
			val depth = group.first().depth.coerceAtLeast(following).coerceAtMost(highest)
			val delta = depth - group.first().depth
			result.addAll(
				position,
				group.map { it.withDepth((it.depth + delta).coerceIn(0, MAX_DEPTH)) },
			)
			position += group.size
		}
		val ordered = normalize(result)
		return Edit(if (ordered == blocks) blocks else reveal(ordered, ids))
	}

	/** Opens any collapsed toggle that would hide a block the user has just moved. */
	fun reveal(blocks: List<Block>, ids: Set<String>): List<Block> {
		var result = blocks
		while (true) {
			val shown = visible(result).mapTo(mutableSetOf()) { it.id }
			val hidden = result.indexOfFirst { it.id in ids && it.id !in shown }
			if (hidden < 0) return result
			val parent =
				result.subList(0, hidden).indices.lastOrNull {
					result[it].collapsed && subtreeEnd(result, it) > hidden
				} ?: return result
			result =
				result.toMutableList().apply {
					this[parent] =
						this[parent].copy(
							properties = this[parent].properties.copy(collapsed = false)
						)
				}
		}
	}

	fun indent(blocks: List<Block>, ids: Set<String>): Edit {
		var result = blocks
		roots(blocks, ids).forEach { id ->
			val index = result.indexOfFirst { it.id == id }
			val previous = result.getOrNull(index - 1) ?: return@forEach
			val depth = result[index].depth
			if (depth > previous.depth || depth >= MAX_DEPTH) return@forEach
			result = shiftSubtree(result, index, 1)
		}
		return Edit(reveal(result, ids))
	}

	fun outdent(blocks: List<Block>, ids: Set<String>): Edit {
		var result = blocks
		roots(blocks, ids).forEach { id ->
			val index = result.indexOfFirst { it.id == id }
			if (index >= 0 && result[index].depth > 0) result = shiftSubtree(result, index, -1)
		}
		return Edit(result)
	}

	private fun shiftSubtree(blocks: List<Block>, index: Int, delta: Int): List<Block> {
		val end = subtreeEnd(blocks, index)
		return normalize(
			blocks.mapIndexed { position, block ->
				if (position in index until end)
					block.withDepth((block.depth + delta).coerceIn(0, MAX_DEPTH))
				else block
			}
		)
	}

	/**
	 * Changes what a block is without discarding anything: text and formatting travel between text
	 * types, links and references become text, and a divider is added beside written text.
	 */
	fun convert(
		blocks: List<Block>,
		id: String,
		type: BlockType,
		newId: () -> String = ::newBlockId,
	): Edit {
		val block = blocks.firstOrNull { it.id == id } ?: return Edit(blocks)
		val content = block.content
		if (block.type == type) return Edit(blocks)
		if (type == BlockType.DIVIDER) {
			val divider = dividerBlock(block.depth, newId())
			return if (block.isBlank)
				Edit(replace(blocks, block.copy(type = type, content = divider.content)))
			else insertAfter(blocks, id, listOf(divider.withDepth(0)))
		}
		if (!type.textual) return Edit(blocks)
		val text: BlockContent.Text =
			when (content) {
				is BlockContent.Text -> content
				BlockContent.Divider -> BlockContent.Text()
				is BlockContent.Link -> {
					val label = content.title.ifBlank { content.url }
					BlockContent.Text(
						label,
						listOf(TextMark(0, label.length, MarkKind.LINK, url = content.url)),
					)
				}
				is BlockContent.NoteReference -> {
					val label = "@" + content.title
					BlockContent.Text(
						label,
						listOf(
							TextMark(
								0,
								label.length,
								MarkKind.REFERENCE,
								content.noteId,
								target = content.noteCreatedAt,
							)
						),
					)
				}
				// An image has no text to keep.
				is BlockContent.Image -> return Edit(blocks)
			}
		val properties =
			block.properties.copy(
				checked = type == BlockType.CHECKLIST && block.checked,
				collapsed = false,
				start = null,
			)
		return Edit(
			replace(blocks, block.copy(type = type, content = text, properties = properties)),
			Caret(id, text.text.length),
		)
	}

	fun toggleChecked(blocks: List<Block>, id: String) = blocks.map {
		if (it.id == id) it.copy(properties = it.properties.copy(checked = !it.checked)) else it
	}

	fun toggleCollapsed(blocks: List<Block>, id: String) = blocks.map {
		if (it.id == id && it.type == BlockType.TOGGLE)
			it.copy(properties = it.properties.copy(collapsed = !it.collapsed))
		else it
	}

	/**
	 * Turns the block into [chosen], as picked from the menus. A blank block is reused; written
	 * content is left in place and the new block follows it.
	 */
	fun place(
		blocks: List<Block>,
		id: String?,
		chosen: Block,
		newId: () -> String = ::newBlockId,
	): Edit {
		val target = blocks.firstOrNull { it.id == id }
		if (target != null && target.isBlank) {
			if (chosen.type.textual) {
				val converted = convert(blocks, target.id, chosen.type)
				return converted.copy(focus = Caret(target.id, target.text.length))
			}
			// The empty line moves below the new block: its field, and the keyboard, stay.
			val line = convert(blocks, target.id, BlockType.PARAGRAPH).blocks
			val above = insertBefore(line, target.id, listOf(chosen.withDepth(0))).blocks
			return Edit(above, Caret(target.id, 0))
		}
		var result = insertAfter(blocks, id, listOf(chosen)).blocks
		if (chosen.type.textual) return Edit(result, Caret(chosen.id, chosen.text.length))
		// There must always be somewhere to keep writing.
		val index = result.indexOfFirst { it.id == chosen.id }
		val next = result.getOrNull(index + 1)
		if (next == null || !next.type.textual) {
			val paragraph = textBlock(depth = result[index].depth, id = newId())
			result = result.toMutableList().apply { add(index + 1, paragraph) }
		}
		return Edit(result, Caret(result[index + 1].id, 0))
	}

	/** Inserts pasted content at the selection, merging its first and last lines into the text. */
	fun paste(
		blocks: List<Block>,
		id: String,
		from: Int,
		to: Int,
		fragment: List<Block>,
		newId: () -> String = ::newBlockId,
	): Edit {
		val index = blocks.indexOfFirst { it.id == id }
		val block = blocks.getOrNull(index)
		if (block == null || !block.type.textual || fragment.isEmpty()) return Edit(blocks)
		val start = from.coerceIn(0, block.text.length)
		val end = to.coerceIn(start, block.text.length)
		val single = fragment.singleOrNull()
		val inline =
			block.type == BlockType.CODE ||
				single != null && single.type == BlockType.PARAGRAPH && single.depth == 0
		if (inline) {
			val code = block.type == BlockType.CODE
			val text = if (code) BlockText.raw(fragment) else single!!.text
			val marks = if (code) emptyList() else single!!.marks
			val updated =
				block.withText(
					block.text.replaceRange(start, end, text),
					Marks.replace(block.marks, start, end, text.length) + Marks.shift(marks, start),
				)
			return Edit(replace(blocks, updated), Caret(id, start + text.length))
		}
		val head = block.text.substring(0, start)
		val headMarks = Marks.slice(block.marks, 0, start)
		val tail = block.text.substring(end)
		val tailMarks = Marks.slice(block.marks, end, block.text.length)
		val pasted =
			fragment
				.map { it.copy(id = newId()).withDepth(it.depth + block.depth) }
				.toMutableList()
		val first = pasted.first()
		when {
			head.isEmpty() -> pasted[0] = first.copy(id = block.id)
			first.type == BlockType.PARAGRAPH ->
				pasted[0] =
					block.withText(
						head + first.text,
						headMarks + Marks.shift(first.marks, head.length),
					)
			else -> pasted.add(0, block.withText(head, headMarks))
		}
		val last = pasted.last()
		val caret: Caret
		if (last.type.textual) {
			caret = Caret(last.id, last.text.length)
			pasted[pasted.lastIndex] =
				last.withText(last.text + tail, last.marks + Marks.shift(tailMarks, last.text.length))
		} else {
			val after = textBlock(tail, marks = tailMarks, depth = block.depth, id = newId())
			pasted.add(after)
			caret = Caret(after.id, 0)
		}
		val result =
			blocks.toMutableList().apply {
				removeAt(index)
				addAll(index, pasted)
			}
		return Edit(normalize(result), caret)
	}
}
