package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * True when dropping before [beforeId] (null: at the end) would leave every block where it is:
 * the moved blocks already sit right above that place.
 */
fun dropChangesNothing(order: List<String>, moving: Set<String>, beforeId: String?): Boolean {
	if (beforeId in moving) return true
	val above = if (beforeId == null) order else order.take(order.indexOf(beforeId).coerceAtLeast(0))
	return moving.isNotEmpty() && above.takeLast(moving.size).toSet() == moving
}

/** The room opened where the blocks would land, with the drop line drawn in its middle. */
val DropGap = 14.dp

/** The state of one drag, in the coordinates of the list. */
@Stable
class BlockDragState {
	var dragged by mutableStateOf<String?>(null)
		private set

	/** Every block that travels with the dragged one: its content and the rest of a selection. */
	var moving by mutableStateOf(emptySet<String>())
		private set

	var pointer by mutableFloatStateOf(0f)
		private set

	/** Where the drag began, so that holding near an edge does not scroll by itself. */
	var origin = 0f
		private set

	private var dropAt by mutableStateOf<DropTarget?>(null)

	/**
	 * Where the blocks would land. Only kept during a drag: the tracking that sets it may still run
	 * once after the finger is lifted, and a target left behind would keep its line on screen.
	 */
	var target: DropTarget?
		get() = dropAt
		set(value) {
			dropAt = value?.takeIf { dragged != null }
		}

	internal var list: LayoutCoordinates? = null

	fun start(id: String, y: Float, with: Set<String> = setOf(id)) {
		dragged = id
		moving = with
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
		moving = emptySet()
		target = null
	}
}

/** One element that can start a drag, placed within the list. */
private class DragSource(
	private val id: String,
	private val drag: BlockDragState,
	private val controller: BlockEditorController,
) {
	var coordinates: LayoutCoordinates? = null

	private fun inList(position: Offset): Float {
		val from = coordinates?.takeIf { it.isAttached } ?: return drag.pointer
		val list = drag.list?.takeIf { it.isAttached } ?: return drag.pointer
		return list.localPositionOf(from, position).y
	}

	/**
	 * Carries the block with the pointer that went down at [down] until it is lifted, and drops it
	 * there. Returns false when it was lifted without having been taken anywhere.
	 */
	suspend fun AwaitPointerEventScope.carry(
		down: Offset,
		from: PointerInputChange,
		pass: PointerEventPass,
	): Boolean {
		drag.start(id, inList(down), controller.movingWith(id))
		try {
			var taken = (from.position - down).getDistance() > viewConfiguration.touchSlop
			if (taken) drag.move(inList(from.position))
			while (true) {
				val change =
					awaitPointerEvent(pass).changes.firstOrNull { it.id == from.id } ?: return true
				if (change.changedToUpIgnoreConsumed()) {
					change.consume()
					if (taken)
						drag.end()?.let { (dragged, target) ->
							controller.drop(dragged, target.beforeId)
						}
					return taken
				}
				// Something else took the gesture over: nothing moves.
				if (change.isConsumed) return true
				taken = taken || (change.position - down).getDistance() > viewConfiguration.touchSlop
				if (taken) drag.move(inList(change.position))
				change.consume()
			}
		} finally {
			drag.cancel()
		}
	}
}

/**
 * The handle of a block: touch it for the block menu; drag it, or hold it, to move the block. It
 * claims its strip of the screen edge, where a sideways finger would otherwise mean "back".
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
	val source = remember(id, drag, controller) { DragSource(id, drag, controller) }
	Box(
		modifier
			.width(BlockGutter)
			.fillMaxHeight()
			.systemGestureExclusion()
			.onGloballyPositioned { source.coordinates = it }
			.pointerInput(source) {
				awaitEachGesture {
					val down = awaitFirstDown(requireUnconsumed = false)
					var slid: PointerInputChange? = null
					val early =
						withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
							// Consuming the movement keeps the list from scrolling instead.
							slid = awaitTouchSlopOrCancellation(down.id) { change, _ ->
								change.consume()
							}
							true
						} == true
					val start =
						slid
							?: if (early) null
							else currentEvent.changes.firstOrNull { it.id == down.id && it.pressed }
					if (start == null) {
						// Released in place: a tap.
						val up = currentEvent.changes.firstOrNull { it.id == down.id }
						if (up != null && !up.pressed && !up.isConsumed) {
							up.consume()
							menu()
						}
						return@awaitEachGesture
					}
					haptics.performHapticFeedback(HapticFeedbackType.LongPress)
					with(source) { carry(down.position, start, PointerEventPass.Main) }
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
		contentAlignment = Alignment.TopCenter,
	) {
		Icon(
			MindIcons.DragIndicator,
			null,
			Modifier.padding(top = 6.dp).size(18.dp),
			tint = MaterialTheme.colorScheme.onSurfaceVariant,
		)
	}
}

/**
 * A block without text has no cursor to protect, so holding it anywhere picks it up. Holding and
 * lifting the finger in place offers its actions instead.
 */
@Composable
internal fun Modifier.holdToDrag(
	id: String,
	drag: BlockDragState,
	controller: BlockEditorController,
	enabled: Boolean,
	onMenu: () -> Unit,
): Modifier {
	val haptics = LocalHapticFeedback.current
	val menu by rememberUpdatedState(onMenu)
	val source = remember(id, drag, controller) { DragSource(id, drag, controller) }
	if (!enabled) return this
	return onGloballyPositioned { source.coordinates = it }
		.pointerInput(source) {
			awaitEachGesture {
				val down = awaitFirstDown(requireUnconsumed = false)
				val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
				haptics.performHapticFeedback(HapticFeedbackType.LongPress)
				// Seen before the block's own controls, so lifting the finger does not open it.
				val taken =
					with(source) { carry(held.position, held, PointerEventPass.Initial) }
				if (!taken) menu()
			}
		}
		.semantics {
			onLongClick("Acciones del bloque") {
				menu()
				true
			}
		}
}

/** What is being moved, carried just above the finger so that the drop line stays in sight. */
@Composable
internal fun DragPreview(drag: BlockDragState, label: String, modifier: Modifier = Modifier) {
	val others = drag.moving.size - 1
	Surface(
		modifier =
			modifier
				.layout { measurable, constraints ->
					val placeable = measurable.measure(constraints)
					layout(placeable.width, placeable.height) {
						val above = drag.pointer - placeable.height - 20.dp.toPx()
						placeable.place(0, above.coerceAtLeast(0f).toInt())
					}
				}
				.padding(horizontal = BlockGutter)
				.fillMaxWidth()
				.clearAndSetSemantics { contentDescription = "Moviendo $label" },
		shape = RoundedCornerShape(12.dp),
		color = MaterialTheme.colorScheme.surfaceContainer,
		border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
		shadowElevation = 8.dp,
	) {
		Row(
			Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Icon(MindIcons.DragIndicator, null, Modifier.size(18.dp))
			Text(
				label,
				Modifier.weight(1f),
				style = MaterialTheme.typography.bodyMedium,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (others > 0)
				Text("+$others", style = MaterialTheme.typography.labelLarge)
		}
	}
}
