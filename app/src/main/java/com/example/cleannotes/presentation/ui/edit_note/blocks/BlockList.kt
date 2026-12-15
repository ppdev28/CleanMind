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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockOps
import com.example.cleannotes.presentation.ui.edit_note.EditorContext

private fun key(row: String) = "block:$row"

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
	if (drag.dragged != null) {
		val order = shown.map { it.id }
		val rows = shown.associate { key(controller.rowKey(it.id)) to it.id }
		DragTracking(drag, state, order, rows)
	}
	// A new cursor position outside the screen is brought into view so its field can exist.
	val requested = controller.focusRequest?.caret?.blockId
	LaunchedEffect(requested) {
		if (requested == null) return@LaunchedEffect
		withFrameNanos {}
		val index = shown.indexOfFirst { it.id == requested }
		val row = key(controller.rowKey(requested))
		if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.key == row })
			state.animateScrollToItem(index + 1)
	}
	val indicator = MaterialTheme.colorScheme.primary
	Box(modifier) {
		LazyColumn(
			modifier =
				Modifier.fillMaxSize()
					.onGloballyPositioned { drag.list = it }
					.drawWithContent {
						drawContent()
						// Clipped to the list, so the line never paints over the bars around it.
						drag.target?.let {
							clipRect {
								drawRoundRect(
									indicator,
									Offset(BlockGutter.toPx(), it.line - 1.dp.toPx()),
									Size(size.width - 2 * BlockGutter.toPx(), 2.dp.toPx()),
									CornerRadius(1.dp.toPx()),
								)
							}
						}
					},
			state = state,
			contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
		) {
			item(key = "header") { header() }
			items(
				shown,
				key = { key(controller.rowKey(it.id)) },
				// Converting between text types keeps the same field, so the keyboard stays open.
				contentType = { if (it.type.textual) "text" else it.type },
			) { block ->
				// The drop opens a gap where the blocks would land, so the line never crosses text.
				val target = drag.target
				val gapAbove = target != null && target.beforeId == block.id
				val gapBelow = target != null && target.beforeId == null && block.id == shown.lastOrNull()?.id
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
						Modifier.padding(
							top = if (gapAbove) DropGap else 0.dp,
							bottom = if (gapBelow) DropGap else 0.dp,
						).then(if (block.id in drag.moving) Modifier.alpha(0.35f) else Modifier),
					drag = drag,
					row = controller.rowKey(block.id),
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
		drag.dragged?.let { id ->
			blocks.firstOrNull { it.id == id }?.let { DragPreview(drag, describe(it)) }
		}
	}
}

/** The few words that name a block while it is carried. */
private fun describe(block: Block): String =
	when (val content = block.content) {
		is BlockContent.Text -> content.text.lineSequence().first()
		is BlockContent.Link -> content.title.ifBlank { content.url }
		is BlockContent.NoteReference -> content.title
		is BlockContent.Image -> "Imagen"
		BlockContent.Divider -> "Separador"
	}.ifBlank { SlashCommands.label(block.type) }

/** While dragging, the target follows the pointer and the list scrolls near its edges. */
@Composable
private fun DragTracking(
	drag: BlockDragState,
	state: LazyListState,
	order: List<String>,
	/** The block shown by each row of the list. */
	rows: Map<String, String>,
) {
	val current by rememberUpdatedState(order)
	val blocksByRow by rememberUpdatedState(rows)
	val haptics = LocalHapticFeedback.current
	// A light tick each time the block would land somewhere else.
	LaunchedEffect(drag) {
		snapshotFlow { drag.target?.let { it.beforeId ?: "" } }
			.collect {
				if (it != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
			}
	}
	val edge = with(LocalDensity.current) { 56.dp.toPx() }
	val halfGap = with(LocalDensity.current) { DropGap.toPx() / 2 }
	val slop = with(LocalDensity.current) { 12.dp.toPx() }
	LaunchedEffect(drag, state) {
		snapshotFlow { drag.pointer to state.layoutInfo }
			.collect { (pointer, info) ->
				val spans =
					info.visibleItemsInfo.mapNotNull { item ->
						blocksByRow[item.key]?.let { id ->
							val top = (item.offset - info.viewportStartOffset).toFloat()
							BlockSpan(id, top, top + item.size)
						}
					}
				// Where lifting the finger changes nothing there is no line.
				val target =
					dropTarget(spans, current, pointer)
						?.takeUnless { dropChangesNothing(current, drag.moving, it.beforeId) }
				// The line sits in the middle of the gap the target row opens for it.
				drag.target =
					target?.let { found ->
						val row = spans.firstOrNull { it.id == found.beforeId }
						when {
							row != null -> found.copy(line = row.top + halfGap)
							found.beforeId == null && spans.lastOrNull()?.id == current.lastOrNull() ->
								found.copy(line = found.line - halfGap)
							else -> found
						}
					}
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
