package com.example.cleannotes.presentation.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.presentation.ui.theme.LocalNoteCardContainer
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
	folderName: String? = null,
	selectionMode: Boolean = false,
	selected: Boolean = false,
) {
	val interactions = remember { MutableInteractionSource() }
	val pressed by interactions.collectIsPressedAsState()
	val scale by animateFloatAsState(if (pressed) 0.985f else 1f, tween(120), label = "notePress")
	val selectionChecked = selected
	val doc = note.document
	val colors = MaterialTheme.colorScheme
	val detailColor = colors.onSurfaceVariant
	Surface(
		modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
		shape = RoundedCornerShape(14.dp),
		color = if (selected) colors.tertiaryContainer else LocalNoteCardContainer.current,
		contentColor = if (selected) colors.onTertiaryContainer else colors.onSurface,
		border = BorderStroke(1.dp, if (selected) colors.tertiary else colors.outlineVariant.copy(alpha = 0.72f)),
	) {
		Column(
			Modifier.fillMaxWidth().heightIn(min = if (compact) 112.dp else 132.dp)
				// Keep the indication inside Surface, whose rounded shape clips its drawing.
				.combinedClickable(
					interactionSource = interactions, indication = LocalIndication.current,
					onClick = onClick, onLongClick = onLongClick,
					onLongClickLabel = if (selectionMode) "Alternar selección" else "Seleccionar nota"
				)
				.semantics { if (selectionMode) this.selected = selectionChecked }
				.padding(if (compact) 12.dp else 16.dp),
		) {
			Row(
				Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.Top,
			) {
				Text(
					note.title,
					Modifier.weight(1f),
					style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				if (selectionMode) Checkbox(selected, null, Modifier.size(24.dp))
				else if (doc.pinned) Icon(
					MindIcons.PushPin,
					stringResource(R.string.note_pinned),
					Modifier.size(16.dp),
					tint = detailColor,
				)
			}
			if (doc.subtitle.isNotBlank())
				Text(
					doc.subtitle,
					Modifier.padding(top = 6.dp),
					style = MaterialTheme.typography.bodyMedium,
					color = detailColor,
					maxLines = if (compact) 2 else 4,
					overflow = TextOverflow.Ellipsis,
				)
			Spacer(Modifier.weight(1f))
			FlowRow(
				Modifier.padding(top = 12.dp),
				horizontalArrangement = Arrangement.spacedBy(10.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				Text(
					DateUtils.shortDate(note.creationTimestamp()),
					style = MaterialTheme.typography.bodySmall,
					color = detailColor,
				)
				if (!folderName.isNullOrBlank()) NoteCardMetadata(MindIcons.FolderOpen, folderName)
				val images = doc.imageCount
				if (images > 0) {
					val label = pluralStringResource(R.plurals.note_image_count, images, images)
					NoteCardMetadata(MindIcons.Image, images.toString(), label)
				}
			}
		}
	}
}

@Composable
private fun NoteCardMetadata(icon: ImageVector, text: String, description: String? = null) {
	val color = MaterialTheme.colorScheme.onSurfaceVariant
	val semantics = if (description == null) Modifier else Modifier.clearAndSetSemantics {
		contentDescription = description
	}
	Row(
		semantics,
		horizontalArrangement = Arrangement.spacedBy(4.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, null, Modifier.size(14.dp), tint = color)
		Text(
			text, style = MaterialTheme.typography.bodySmall, color = color,
			maxLines = 1, overflow = TextOverflow.Ellipsis,
		)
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
