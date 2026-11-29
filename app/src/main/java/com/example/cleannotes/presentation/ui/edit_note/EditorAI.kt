package com.example.cleannotes.presentation.ui.edit_note

import com.example.cleannotes.ai.services.EditorAssist
import com.example.cleannotes.ai.services.EditorLine
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditorController

enum class AIScope(val label: String) {
	SELECTION("Selección"),
	BLOCK("Bloque"),
	NOTE("Nota completa"),
}

enum class AIApply {
	REPLACE,
	INSERT_BELOW,
	APPEND,
}

/**
 * The content a request was made about, as it was then. A draft is applied only while that content
 * is still the same.
 */
data class AITarget(
	val scope: AIScope,
	val sources: List<Block>,
	val start: Int = 0,
	val end: Int = 0,
) {
	/** Exactly what is sent: the text of the chosen blocks, or of the selection. */
	val lines: List<EditorLine>
		get() {
			if (scope == AIScope.SELECTION) {
				val block = sources.single()
				return listOf(
					EditorLine(block.type.name.lowercase(), block.text.substring(start, end))
				)
			}
			val base = sources.minOfOrNull { it.depth } ?: 0
			return sources.map {
				EditorLine(it.type.name.lowercase(), it.text, it.checked, it.depth - base)
			}
		}
}

/** What can be sent at this moment, for each scope that has any text. */
fun BlockEditorController.aiTargets(): Map<AIScope, AITarget> = buildMap {
	val active = activeBlock?.takeIf { it.type.textual }
	if (active != null && !selecting) {
		val start = selection.start.coerceIn(0, active.text.length)
		val end = selection.end.coerceIn(start, active.text.length)
		if (active.text.substring(start, end).isNotBlank())
			put(AIScope.SELECTION, AITarget(AIScope.SELECTION, listOf(active), start, end))
	}
	val chosen =
		selectedBlocks().filter { it.type.textual && !it.isBlank }
	if (chosen.isNotEmpty()) put(AIScope.BLOCK, AITarget(AIScope.BLOCK, chosen))
	val all = blocks.filter { it.type.textual && !it.isBlank }
	if (all.isNotEmpty()) put(AIScope.NOTE, AITarget(AIScope.NOTE, all))
}

fun draftBlocks(lines: List<EditorLine>): List<Block> =
	BlockOps.normalize(
		lines.map { line ->
			val type =
				line.type
					.takeIf { it in EditorAssist.lineTypes }
					?.let { BlockType.valueOf(it.uppercase()) } ?: BlockType.PARAGRAPH
			textBlock(
				line.text,
				type,
				depth = line.level,
				checked = type == BlockType.CHECKLIST && line.checked,
			)
		}
	)

/** False when the content changed since the request, in which case nothing is touched. */
fun BlockEditorController.applyDraft(
	target: AITarget,
	lines: List<EditorLine>,
	mode: AIApply,
): Boolean {
	if (lines.isEmpty()) return false
	val unchanged = target.sources.all { source -> blocks.any { it == source } }
	if (!unchanged && mode != AIApply.APPEND) return false
	val added = draftBlocks(lines)
	val ids = target.sources.map { it.id }
	val edit =
		when (mode) {
			AIApply.REPLACE ->
				if (target.scope == AIScope.SELECTION)
					BlockRewrite.replaceRange(blocks, ids.single(), target.start, target.end, added)
				else BlockRewrite.replace(blocks, ids, added)
			AIApply.INSERT_BELOW -> {
				// After the last block sent, at the level of the first.
				val anchor = target.sources.last().id
				val index = blocks.indexOfFirst { it.id == anchor }
				val end = BlockOps.subtreeEnd(blocks, index)
				val level = target.sources.first().depth
				val result =
					blocks.toMutableList().apply {
						addAll(end, added.map { it.withDepth(it.depth + level) })
					}
				Edit(
					BlockOps.normalize(result),
					Caret(added.last().id, added.last().text.length),
				)
			}
			AIApply.APPEND -> {
				val last = blocks.lastOrNull()
				// The empty line left for writing stays at the end.
				val position =
					if (last != null && last.isBlank && last.type == BlockType.PARAGRAPH)
						blocks.lastIndex
					else blocks.size
				val result = blocks.toMutableList().apply { addAll(position, added) }
				Edit(BlockOps.normalize(result))
			}
		}
	transform(edit)
	return true
}
