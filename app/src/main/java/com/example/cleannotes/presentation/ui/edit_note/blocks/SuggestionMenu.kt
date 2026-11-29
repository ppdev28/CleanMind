package com.example.cleannotes.presentation.ui.edit_note.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.cleannotes.model.blocks.Triggers
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.blockIcon

/**
 * Places a menu beside the cursor: below it when it fits above the keyboard and the toolbar,
 * otherwise above it.
 */
internal class CursorPosition(
	/** The cursor line relative to the anchor, in pixels. */
	private val cursorLeft: Int,
	private val cursorTop: Int,
	private val cursorBottom: Int,
	/**
	 * The lowest position the menu may reach, in the coordinates of the anchor. It comes from the
	 * editor's window: the size given to popups may or may not already leave out the keyboard.
	 */
	private val bottomLimit: Int,
	private val margin: Int,
) : PopupPositionProvider {
	override fun calculatePosition(
		anchorBounds: IntRect,
		windowSize: IntSize,
		layoutDirection: LayoutDirection,
		popupContentSize: IntSize,
	): IntOffset {
		val widest = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
		val x = (anchorBounds.left + cursorLeft).coerceIn(margin, widest)
		val below = anchorBounds.top + cursorBottom + margin
		val y =
			if (below + popupContentSize.height <= bottomLimit) below
			else
				(anchorBounds.top + cursorTop - margin - popupContentSize.height)
					.coerceAtLeast(margin)
		return IntOffset(x, y)
	}
}

/**
 * The "/" and "@" menu. It never takes the focus: typing keeps filtering it, and hardware keys move
 * through it from the text field.
 */
@Composable
internal fun SuggestionMenu(field: BlockEditText, controller: BlockEditorController) {
	val trigger = controller.trigger ?: return
	val suggestions = controller.suggestions()
	val mention = trigger.symbol == Triggers.MENTION
	if (suggestions.isEmpty() && !mention) return
	val density = LocalDensity.current
	val margin = with(density) { 8.dp.roundToPx() }
	val toolbar = with(density) { 56.dp.roundToPx() }
	val covered =
		toolbar +
			maxOf(
				WindowInsets.ime.getBottom(density),
				WindowInsets.navigationBars.getBottom(density),
			)
	val cursor = field.cursorRect() ?: android.graphics.Rect()
	val location = IntArray(2).also(field::getLocationInWindow)
	val bottomLimit = LocalWindowInfo.current.containerSize.height - covered
	val space =
		maxOf(
			bottomLimit - location[1] - cursor.bottom,
			location[1] + cursor.top - WindowInsets.statusBars.getTop(density),
		) - 2 * margin
	// A short screen gets a shorter menu, which scrolls, rather than one covering the line.
	val height = with(density) { space.toDp() }.coerceIn(96.dp, 320.dp)
	val list = rememberLazyListState()
	LaunchedEffect(controller.menuIndex, suggestions.size) {
		val visible = list.layoutInfo.visibleItemsInfo
		if (
			suggestions.isNotEmpty() &&
				(visible.none { it.index == controller.menuIndex } ||
					visible.lastOrNull()?.index == controller.menuIndex)
		)
			list.scrollToItem((controller.menuIndex - 1).coerceAtLeast(0))
	}
	Popup(
		popupPositionProvider =
			CursorPosition(cursor.left, cursor.top, cursor.bottom, bottomLimit, margin),
		properties =
			PopupProperties(
				focusable = false,
				dismissOnBackPress = false,
				dismissOnClickOutside = false,
			),
	) {
		Surface(
			Modifier.width(272.dp).heightIn(max = height).semantics {
				paneTitle = if (mention) "Notas para referenciar" else "Bloques para insertar"
			},
			shape = RoundedCornerShape(16.dp),
			color = MaterialTheme.colorScheme.surfaceContainer,
			border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
			shadowElevation = 6.dp,
		) {
			if (suggestions.isEmpty())
				Text(
					"No hay notas que coincidan",
					Modifier.padding(16.dp),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			else
				LazyColumn(state = list, contentPadding = PaddingValues(vertical = 4.dp)) {
					itemsIndexed(suggestions) { index, suggestion ->
						val highlighted = index == controller.menuIndex
						Row(
							Modifier.fillMaxWidth()
								.background(
									if (highlighted)
										MaterialTheme.colorScheme.surfaceContainerHighest
									else androidx.compose.ui.graphics.Color.Transparent
								)
								.clickable(role = Role.Button) { controller.choose(suggestion) }
								.semantics { selected = highlighted }
								.heightIn(min = 48.dp)
								.padding(horizontal = 16.dp, vertical = 4.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							val (icon, label, hint) =
								when (suggestion) {
									is Suggestion.Command ->
										Triple(
											blockIcon(suggestion.command.type),
											suggestion.command.label,
											"/" + suggestion.command.keywords.first(),
										)
									is Suggestion.Note ->
										Triple(MindIcons.Notes, suggestion.target.title, "")
								}
							Icon(icon, null, Modifier.size(20.dp))
							Text(
								label,
								Modifier.weight(1f),
								style = MaterialTheme.typography.bodyMedium,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							if (hint.isNotEmpty())
								Text(
									hint,
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
								)
						}
					}
				}
		}
	}
}
