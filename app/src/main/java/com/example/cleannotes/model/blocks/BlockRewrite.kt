package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark

/** Replaces chosen content with a proposal the user accepted, losing nothing that was not sent. */
object BlockRewrite {
	/**
	 * Puts [replacement] where the blocks in [ids] were. Blocks that were not part of the request,
	 * such as images between them, stay where they are.
	 */
	fun replace(blocks: List<Block>, ids: List<String>, replacement: List<Block>): Edit {
		val sources = blocks.filter { it.id in ids }
		val first = sources.firstOrNull()
		if (first == null || replacement.isEmpty()) return Edit(blocks)
		val base = replacement.minOf { it.depth }
		val added =
			relink(sources, replacement)
				.map { it.withDepth(it.depth - base + first.depth) }
				.toMutableList()
		// The first line keeps the identity of the block it replaces.
		added[0] = added[0].copy(id = first.id)
		val position = blocks.indexOfFirst { it.id == first.id }
		val result = blocks.filterNot { it.id in ids }.toMutableList()
		result.addAll(position, added)
		val last = added.last()
		return Edit(BlockOps.normalize(result), Caret(last.id, last.text.length))
	}

	/** Replaces part of one block. */
	fun replaceRange(
		blocks: List<Block>,
		id: String,
		start: Int,
		end: Int,
		replacement: List<Block>,
	): Edit {
		val block = blocks.firstOrNull { it.id == id } ?: return Edit(blocks)
		if (replacement.isEmpty()) return Edit(blocks)
		val selected =
			textBlock(block.text.substring(start, end), marks = Marks.slice(block.marks, start, end))
		var lines = relink(listOf(selected), replacement)
		// A single line stays part of the sentence, whatever type it was given.
		lines.singleOrNull()?.let {
			lines = listOf(it.copy(type = BlockType.PARAGRAPH).withDepth(0))
		}
		return BlockOps.paste(blocks, id, start, end, lines)
	}

	/**
	 * Rewritten text comes back without formatting. Links and note references whose words survive
	 * are restored, so a reference is never silently turned into plain text.
	 */
	fun relink(originals: List<Block>, replacement: List<Block>): List<Block> {
		val pending: MutableList<Pair<String, TextMark>> =
			originals
				.flatMap { block ->
					block.marks
						.filter { it.kind == MarkKind.REFERENCE || it.kind == MarkKind.LINK }
						.map { block.text.substring(it.start, it.end) to it }
				}
				.toMutableList()
		return replacement.map { block ->
			var marks = block.marks
			val iterator = pending.iterator()
			while (iterator.hasNext()) {
				val (words, mark) = iterator.next()
				val at = block.text.indexOf(words)
				if (at < 0) continue
				marks = marks + mark.copy(start = at, end = at + words.length)
				iterator.remove()
			}
			if (marks == block.marks) block else block.withText(block.text, marks)
		}
	}
}
