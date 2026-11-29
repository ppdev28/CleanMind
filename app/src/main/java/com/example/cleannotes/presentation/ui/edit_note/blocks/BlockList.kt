package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.blocks.BlockOps
import com.example.cleannotes.presentation.ui.edit_note.EditorContext

private const val KEY_PREFIX = "block:"

private fun key(id: String) = KEY_PREFIX + id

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
	/** Room below the text that keeps writing at the end when touched. */
	endSpace: Dp = 160.dp,
	header: @Composable () -> Unit,
	footer: @Composable () -> Unit,
) {
	val blocks = controller.blocks
	val shown = remember(blocks) { BlockOps.visible(blocks) }
	val numbers = remember(blocks) { BlockOps.numbers(blocks) }
	val palette = rememberEditorPalette()
	val spacing = EditorSpacing(controller.document)
	val drag = remember { BlockDragState() }
	val order = shown.map { it.id }
	if (drag.dragged != null) DragTracking(drag, state, order)
	// A new cursor position outside the screen is brought into view so its field can exist.
	val requested = controller.focusRequest?.caret?.blockId
	LaunchedEffect(requested) {
		if (requested == null) return@LaunchedEffect
		withFrameNanos {}
		val index = shown.indexOfFirst { it.id == requested }
		if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.key == key(requested) })
			state.animateScrollToItem(index + 1)
	}
	val indicator = MaterialTheme.colorScheme.primary
	LazyColumn(
		modifier =
			modifier
				.onGloballyPositioned { drag.list = it }
				.drawWithContent {
					drawContent()
					drag.target?.let {
						drawRoundRect(
							indicator,
							Offset(BlockGutter.toPx(), it.line - 1.5.dp.toPx()),
							Size(size.width - 2 * BlockGutter.toPx(), 3.dp.toPx()),
							CornerRadius(2.dp.toPx()),
						)
					}
				},
		state = state,
		contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
	) {
		item(key = "header") { header() }
		items(
			shown,
			key = { key(it.id) },
			// Converting between text types keeps the same field, so the keyboard stays open.
			contentType = { if (it.type.textual) "text" else it.type },
		) { block ->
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
				modifier =
					if (drag.dragged == block.id) Modifier.alpha(0.4f) else Modifier,
				drag = drag,
				menu = { SuggestionMenu(it, controller) },
			)
		}
		item(key = "end") {
			// Touching below the text keeps writing at the end, as on a sheet of paper.
			Box(
				Modifier.fillMaxWidth()
					.height(endSpace)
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

/** While dragging, the target follows the pointer and the list scrolls near its edges. */
@Composable
private fun DragTracking(drag: BlockDragState, state: LazyListState, order: List<String>) {
	val current by rememberUpdatedState(order)
	val edge = with(LocalDensity.current) { 56.dp.toPx() }
	val slop = with(LocalDensity.current) { 12.dp.toPx() }
	LaunchedEffect(drag, state) {
		snapshotFlow { drag.pointer to state.layoutInfo }
			.collect { (pointer, info) ->
				val spans =
					info.visibleItemsInfo.mapNotNull { item ->
						val key = item.key as? String
						if (key == null || !key.startsWith(KEY_PREFIX)) null
						else {
							val top = (item.offset - info.viewportStartOffset).toFloat()
							BlockSpan(key.removePrefix(KEY_PREFIX), top, top + item.size)
						}
					}
				drag.target = dropTarget(spans, current, pointer)
			}
	}
	val speed by
		remember(drag, state, edge) {
			derivedStateOf {
				val height = state.layoutInfo.viewportSize.height.toFloat()
				val wanted = edgeScroll(drag.pointer, drag.origin, height, edge, slop)
				val possible =
					if (wanted < 0) state.canScrollBackward else state.canScrollForward
				if (possible) wanted else 0f
			}
		}
	val scrolling = speed != 0f
	LaunchedEffect(scrolling) {
		while (scrolling) {
			withFrameNanos {}
			state.scrollBy(speed)
		}
	}
}
