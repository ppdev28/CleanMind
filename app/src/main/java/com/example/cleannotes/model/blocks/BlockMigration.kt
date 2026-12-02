package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.TextMark

private val listPrefix = Regex("^(\\s*)(• |☐ |☑ |(\\d{1,9})\\. )(.*)$", RegexOption.DOT_MATCHES_ALL)

/**
 * Upgrades an older document in memory. It is deterministic, so converting the same note twice gives
 * the same blocks, and idempotent, so a block document is returned untouched. Nothing is written
 * here: a stored note only changes when its owner edits it.
 */
fun NoteDocument.toBlockDocument(): NoteDocument {
	if (blocks != null) return this
	var next = 0
	val ids = { "legacy-${next++}" }
	val body =
		when {
			text.isEmpty() -> emptyList()
			markdown -> MarkdownBlocks.parse(text, ids)
			else -> legacyBlocks(text, marks, textAlignment, ids)
		}
	val checks =
		checklist.map {
			textBlock(it.text, BlockType.CHECKLIST, checked = it.done, id = it.id)
		}
	val pictures = images.map { imageBlock(it, "image-$it") }
	val used = mutableSetOf<String>()
	val all =
		(body + checks + pictures).map { block ->
			var id = block.id.ifBlank { ids() }
			while (!used.add(id)) id += "-copy"
			if (id == block.id) block else block.copy(id = id)
		}
	return copy(
		blocks = BlockOps.normalize(all.ifEmpty { listOf(textBlock(id = ids())) }),
		text = "",
		marks = emptyList(),
		images = emptyList(),
		checklist = emptyList(),
		markdown = false,
		textAlignment = 0,
	)
}

/** One block per line, recognising the list markers and sizes written by the former editor. */
private fun legacyBlocks(
	text: String,
	marks: List<TextMark>,
	alignment: Int,
	newId: () -> String,
): List<Block> {
	var from = 0
	return text.split('\n').map { line ->
		val start = from
		val end = start + line.length
		from = end + 1
		val match = listPrefix.matchEntire(line)
		var content = line
		var type = BlockType.PARAGRAPH
		var depth = 0
		var checked = false
		var number: Int? = null
		var offset = 0
		if (match != null) {
			val (spaces, marker, digits, rest) = match.destructured
			content = rest
			offset = line.length - rest.length
			depth = spaces.length / 2
			type =
				when {
					digits.isNotEmpty() -> BlockType.NUMBERED
					marker.startsWith("•") -> BlockType.BULLET
					else -> BlockType.CHECKLIST
				}
			checked = marker.startsWith("☑")
			number = digits.toIntOrNull()
		}
		var kept = Marks.slice(marks, start + offset, end)
		// Paragraph settings were stored as ranges; they now belong to the block.
		val align = kept.lastOrNull { it.kind == "align" }?.value ?: alignment
		if (kept.any { it.kind == "indent" && it.value > 0 }) depth++
		kept = kept.filterNot { it.kind == "align" || it.kind == "indent" }
		if (type == BlockType.PARAGRAPH && content.isNotBlank()) {
			val size =
				kept.lastOrNull {
					it.kind == MarkKind.SIZE &&
						it.start == 0 &&
						it.end >= content.length &&
						it.value >= 135
				}
			if (size != null) {
				type =
					when {
						size.value >= 170 -> BlockType.HEADING1
						size.value >= 145 -> BlockType.HEADING2
						else -> BlockType.HEADING3
					}
				kept = kept.filterNot { it.kind == MarkKind.SIZE }
			}
		}
		val block = textBlock(content, type, kept, depth, checked, newId())
		block.copy(
			properties =
				block.properties.copy(
					align = align.coerceIn(0, 2),
					// Written numbers are kept even when a list did not start at one.
					start = number,
				)
		)
	}
		.let(::withoutRedundantStarts)
}

/** Drops explicit numbers that automatic numbering already produces. */
private fun withoutRedundantStarts(blocks: List<Block>): List<Block> {
	val result = BlockOps.normalize(blocks).toMutableList()
	result.indices.forEach { index ->
		val block = result[index]
		val written = block.properties.start ?: return@forEach
		val plain = block.copy(properties = block.properties.copy(start = null))
		result[index] = plain
		if (BlockOps.numbers(result.subList(0, index + 1))[block.id] != written)
			result[index] = block
	}
	return result
}
