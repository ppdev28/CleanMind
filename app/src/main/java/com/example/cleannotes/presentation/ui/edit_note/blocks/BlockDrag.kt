package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons

/** The vertical space a visible block takes in the list. */
data class BlockSpan(val id: String, val top: Float, val bottom: Float)

/** Where a drop would place the dragged blocks, and where to draw the line that shows it. */
data class DropTarget(val beforeId: String?, val line: Float)

/**
 * How far the list should scroll in one frame: only when the pointer has been taken towards an edge
 * and is within [edge] of it, faster the closer it gets.
 */
fun edgeScroll(pointer: Float, origin: Float, height: Float, edge: Float, slop: Float): Float {
	val beyond =
		when {
			pointer < edge && pointer < origin - slop -> pointer - edge
			pointer > height - edge && pointer > origin + slop -> pointer - (height - edge)
			else -> 0f
		}
	return (beyond / 4).coerceIn(-48f, 48f)
}

/**
 * [spans] are the blocks on screen from top to bottom and [order] every block that can be seen by
 * scrolling. A block is inserted before the first one whose middle lies below the pointer.
 */
fun dropTarget(spans: List<BlockSpan>, order: List<String>, y: Float): DropTarget? {
	val below = spans.firstOrNull { y < (it.top + it.bottom) / 2 }
	if (below != null) return DropTarget(below.id, below.top)
	val last = spans.lastOrNull() ?: return null
	return DropTarget(order.getOrNull(order.indexOf(last.id) + 1), last.bottom)
}

/** The state of one drag, in the coordinates of the list. */
@Stable
class BlockDragState {
	var dragged by mutableStateOf<String?>(null)
		private set

	var pointer by mutableFloatStateOf(0f)
		private set

	/** Where the drag began, so that holding near an edge does not scroll by itself. */
	var origin = 0f
		private set

	var target by mutableStateOf<DropTarget?>(null)

	internal var list: LayoutCoordinates? = null

	fun start(id: String, y: Float) {
		dragged = id
		origin = y
		pointer = y
		target = null
	}

	/** The position is given anew each time, because the list moves while it scrolls. */
	fun move(y: Float) {
		pointer = y
	}

	fun end(): Pair<String, DropTarget>? {
		val result = dragged?.let { id -> target?.let { id to it } }
		cancel()
		return result
	}

	fun cancel() {
		dragged = null
		target = null
	}
}

/**
 * The handle of a block: touch it for the block menu; hold it, or drag it with a mouse, to move the
 * block. Holding keeps scrolling and text selection working everywhere else.
 */
@Composable
internal fun DragHandle(
	id: String,
	drag: BlockDragState,
	controller: BlockEditorController,
	onMenu: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val haptics = LocalHapticFeedback.current
	val menu by rememberUpdatedState(onMenu)
	var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
	fun inList(position: Offset): Float {
		val from = coordinates?.takeIf { it.isAttached } ?: return 0f
		val list = drag.list?.takeIf { it.isAttached } ?: return 0f
		return list.localPositionOf(from, position).y
	}
	fun finish() {
		drag.end()?.let { (dragged, target) -> controller.drop(dragged, target.beforeId) }
	}
	Box(
		modifier
			.size(24.dp, 32.dp)
			.onGloballyPositioned { coordinates = it }
			.pointerInput(id, drag) {
				awaitEachGesture {
					val down = awaitFirstDown(requireUnconsumed = false)
					val start =
						if (down.type == PointerType.Mouse)
							awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
						else awaitLongPressOrCancellation(down.id)
					if (start == null) {
						// Released in place: a tap. A moved finger belongs to scrolling.
						val up = currentEvent.changes.firstOrNull { it.id == down.id }
						if (
							up != null &&
								!up.pressed &&
								!up.isConsumed &&
								(up.position - down.position).getDistance() <=
									viewConfiguration.touchSlop
						) {
							up.consume()
							menu()
						}
						return@awaitEachGesture
					}
					haptics.performHapticFeedback(HapticFeedbackType.LongPress)
					drag.start(id, inList(start.position))
					try {
						val completed =
							drag(start.id) { change ->
								drag.move(inList(change.position))
								change.consume()
							}
						if (completed) finish()
					} finally {
						drag.cancel()
					}
				}
			}
			.semantics {
				contentDescription = "Mover bloque"
				role = Role.Button
				onClick("Acciones del bloque") {
					menu()
					true
				}
				customActions =
					listOf(
						CustomAccessibilityAction("Subir bloque") {
							controller.move(id, up = true)
							true
						},
						CustomAccessibilityAction("Bajar bloque") {
							controller.move(id, up = false)
							true
						},
					)
			},
		contentAlignment = Alignment.Center,
	) {
		Icon(
			MindIcons.DragIndicator,
			null,
			Modifier.size(18.dp),
			tint = MaterialTheme.colorScheme.onSurfaceVariant,
		)
	}
}
