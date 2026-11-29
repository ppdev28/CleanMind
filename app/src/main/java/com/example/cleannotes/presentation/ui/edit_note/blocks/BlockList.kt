package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.blocks.BlockOps
import com.example.cleannotes.presentation.ui.edit_note.EditorContext

private fun key(id: String) = "block:$id"

/**
 * The document: a header, the blocks and whatever follows them, in one scrolling column. Only the
 * rows on screen exist, so long notes open and type at the same speed as short ones.
 */
@Composable
internal fun BlockList(
	controller: BlockEditorController,
	listener: BlockEditText.Listener,
	actions: BlockActions,
	context: EditorContext,
	state: LazyListState,
	enabled: Boolean,
	modifier: Modifier = Modifier,
	header: @Composable () -> Unit,
	footer: @Composable () -> Unit,
) {
	val blocks = controller.blocks
	val shown = remember(blocks) { BlockOps.visible(blocks) }
	val numbers = remember(blocks) { BlockOps.numbers(blocks) }
	val palette = rememberEditorPalette()
	val spacing = EditorSpacing(controller.document)
	// A new cursor position outside the screen is brought into view so its field can exist.
	val requested = controller.focusRequest?.caret?.blockId
	LaunchedEffect(requested) {
		if (requested == null) return@LaunchedEffect
		withFrameNanos {}
		val index = shown.indexOfFirst { it.id == requested }
		if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.key == key(requested) })
			state.animateScrollToItem(index + 1)
	}
	LazyColumn(
		modifier = modifier,
		state = state,
		contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
	) {
		item(key = "header") { header() }
		items(shown, key = { key(it.id) }, contentType = { it.type }) { block ->
			BlockRow(
				block,
				numbers[block.id],
				controller,
				listener,
				actions,
				context,
				palette,
				spacing,
				enabled,
				solitary = blocks.size == 1,
			)
		}
		item(key = "end") {
			// Touching below the text keeps writing at the end, as on a sheet of paper.
			Box(
				Modifier.fillMaxWidth()
					.height(160.dp)
					.clickable(
						interactionSource = remember { MutableInteractionSource() },
						indication = null,
						enabled = enabled && !controller.selecting,
						onClickLabel = "Escribir al final",
					) {
						controller.writeAtEnd()
					}
					.semantics { contentDescription = "Escribir al final de la nota" }
			)
		}
		item(key = "footer") { footer() }
	}
}
