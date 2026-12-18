package com.example.cleannotes.presentation.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

private val GroupShape = RoundedCornerShape(16.dp)

/** One rounded block holding a list of rows, so a section reads as a single thing. */
@Composable
fun DesignGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = GroupShape,
		color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
	) {
		Column { content() }
	}
}

/** The line between two rows of a [DesignGroup]. */
@Composable
fun GroupDivider() =
	HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceVariant)

/** A quiet line of text standing in for the rows of an empty [DesignGroup]. */
@Composable
fun GroupEmpty(text: String) =
	Text(
		text,
		Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
		style = MaterialTheme.typography.bodyMedium,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
	)

/**
 * The first button takes whatever the others leave on the line. When large text leaves no room
 * for every label in full, the buttons stack, each the full width.
 */
@Composable
fun ActionRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
		val gap = 8.dp.roundToPx()
		val width = constraints.maxWidth
		val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
		val rest = natural.drop(1).sum() + gap * (measurables.size - 1)
		val fits = natural.first() + rest <= width
		val placeables =
			if (fits) measurables.mapIndexed { index, item ->
				item.measure(Constraints.fixedWidth(if (index == 0) width - rest else natural[index]))
			}
			else measurables.map { it.measure(Constraints.fixedWidth(width)) }
		val height =
			if (fits) placeables.maxOf { it.height }
			else placeables.sumOf { it.height } + gap * (placeables.size - 1)
		layout(width, height) {
			var x = 0
			var y = 0
			placeables.forEach {
				it.placeRelative(x, if (fits) (height - it.height) / 2 else y)
				if (fits) x += it.width + gap else y += it.height + gap
			}
		}
	}
}

/**
 * A 48 dp pill for an [ActionRow]: filled for the main action, outlined for the others. A short
 * [label] can stand on screen while [description] says the whole thing to TalkBack.
 */
@Composable
fun PillAction(
	label: String,
	icon: ImageVector,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	primary: Boolean = false,
	description: String? = null,
	busy: Boolean = false,
) {
	val colors = MaterialTheme.colorScheme
	val content = if (primary) colors.surface else colors.onSurface
	Surface(
		onClick = onClick,
		enabled = enabled,
		shape = CircleShape,
		color = if (primary) colors.onSurface else colors.surfaceContainer,
		contentColor = content,
		border = if (primary) null else BorderStroke(1.dp, colors.surfaceVariant),
		// The description replaces the visible label for TalkBack; the click action stays.
		modifier = modifier.then(
			if (description != null) Modifier.semantics { contentDescription = description } else Modifier
		),
	) {
		Row(
			Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp)
				.then(if (description != null) Modifier.clearAndSetSemantics {} else Modifier),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
		) {
			if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp)
			else Icon(icon, null, Modifier.size(20.dp))
			Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, softWrap = false)
		}
	}
}
