package com.example.cleannotes.presentation.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
import androidx.compose.ui.text.font.FontStyle
import com.example.cleannotes.presentation.util.DateUtils

@Composable
fun DesignIcon(
	asset: ImageVector,
	description: String? = null,
	modifier: Modifier = Modifier,
	tint: Color = MaterialTheme.colorScheme.onSurface,
) {
	Icon(asset, description, modifier.size(24.dp), tint = tint)
}

@Composable
fun DesignIconButton(
	asset: ImageVector,
	description: String,
	enabled: Boolean = true,
	onClick: () -> Unit,
) {
	IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
		DesignIcon(
			asset,
			description,
			tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
		)
	}
}

@Composable
fun DesignRow(
	title: String,
	icon: ImageVector,
	subtitle: String? = null,
	selected: Boolean = false,
	onClick: () -> Unit,
) {
	Surface(
		onClick = onClick,
		modifier = Modifier.appSurface(RoundedCornerShape(16.dp), selected = selected),
		shape = RoundedCornerShape(16.dp),
		color = Color.Transparent,
	) {
		Row(
			Modifier.fillMaxWidth()
				.heightIn(min = 64.dp)
				.padding(horizontal = 16.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			DesignIcon(icon)
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text(title, style = MaterialTheme.typography.bodyMedium)
				subtitle?.let {
					Text(
						it,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			}
			DesignIcon(if (selected) MindIcons.Check else MindIcons.Arrow)
		}
	}
}

@Composable
fun DesignNoteCard(
	note: Note,
	modifier: Modifier = Modifier,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	compact: Boolean = false,
	selectionMode: Boolean = false,
	selected: Boolean = false,
	containerColor: Color = MaterialTheme.colorScheme.surface,
	/** The folder it is kept in, if any. */
	folder: String? = null,
) {
	val interactions = remember { MutableInteractionSource() }
	val pressed by interactions.collectIsPressedAsState()
	val scale by animateFloatAsState(if (pressed) 0.985f else 1f, tween(120), label = "notePress")
	val doc = note.document
	val colors = MaterialTheme.colorScheme
	val createdAt = note.creationTimestamp()
	val date = when {
		DateUtils.isToday(createdAt) -> "Hoy"
		DateUtils.isYesterday(createdAt) -> "Ayer"
		else -> DateUtils.shortDate(createdAt)
	}
	val images = pluralStringResource(R.plurals.note_image_count, doc.imageCount, doc.imageCount)
	Surface(
		modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
		shape = RoundedCornerShape(16.dp),
		color = if (selected) colors.surfaceContainerLow else containerColor,
		contentColor = colors.onSurface,
		border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.surfaceVariant),
	) {
		Row(
			Modifier.fillMaxWidth()
				.combinedClickable(
					interactionSource = interactions, indication = LocalIndication.current,
					onClick = onClick, onLongClick = onLongClick,
					onLongClickLabel = if (selectionMode) "Alternar selección" else "Seleccionar nota"
				)
				.semantics { if (selectionMode) this.selected = selected }
				.padding(if (compact) 12.dp else 16.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				val title = note.title.ifBlank { "Sin título" }
				Text(
					title,
					style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
					fontStyle = if (title == "Sin título") FontStyle.Italic else FontStyle.Normal,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				if (doc.subtitle.isNotBlank()) Text(
					doc.subtitle,
					style = MaterialTheme.typography.bodyMedium,
					color = colors.onSurfaceVariant,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Row(verticalAlignment = Alignment.CenterVertically) {
					Text("$date · $images", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
					// Among narrow cards there is no column to spare for it, and adding one would move the text.
					if (compact && selected) Icon(MindIcons.CheckCircle, null, Modifier.size(16.dp), tint = colors.onSurface)
				}
				folder?.let { LinkChip(it, RoundedIcons.Folder) }
			}
			// Every sign takes the same room, so selecting never reflows the text.
			if (!compact || doc.pinned) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
				when {
					selectionMode && !compact -> Checkbox(selected, null, Modifier.size(24.dp))
					doc.pinned -> Icon(MindIcons.PushPin, stringResource(R.string.note_pinned),
						Modifier.size(16.dp), tint = colors.onSurfaceVariant)
					!compact -> Icon(MindIcons.Arrow, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
				}
			}
		}
	}
}

/** Where something belongs, such as its folder. */
@Composable
internal fun LinkChip(text: String, icon: ImageVector) {
	val colors = MaterialTheme.colorScheme
	Surface(shape = CircleShape, color = colors.surfaceContainer, contentColor = colors.onSurfaceVariant) {
		Row(
			Modifier.padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Icon(icon, null, Modifier.size(14.dp))
			Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
	}
}

@Composable
fun DesignSnackbarHost(state: SnackbarHostState) {
	SnackbarHost(state) { data ->
		Surface(
			onClick = {
				if (data.visuals.actionLabel != null) data.performAction() else data.dismiss()
			},
			modifier = Modifier.padding(horizontal = 24.dp),
			shape = RoundedCornerShape(14.dp),
			color = MaterialTheme.colorScheme.surfaceContainer,
		) {
			Row(
				Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(
					data.visuals.message + (data.visuals.actionLabel?.let { " · $it" } ?: ""),
					style = MaterialTheme.typography.bodyMedium,
				)
			}
		}
	}
}
