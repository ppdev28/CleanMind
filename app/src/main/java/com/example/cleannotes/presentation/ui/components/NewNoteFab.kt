package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons
import androidx.compose.foundation.BorderStroke

/** Space a list leaves, besides the bottom bar, after its last item. */
val ListEndSpace = 16.dp

/** The notebook's create button, in the bottom row of every tab: a note or a reminder. */
@Composable
fun NewNoteFab(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	folderName: String? = null,
	enabled: Boolean = true,
) {
	NotebookActionFab(
		icon = MindIcons.Add,
		label = "Crear nota o recordatorio",
		onClick = onClick,
		enabled = enabled,
		size = 56.dp,
		containerColor = MaterialTheme.colorScheme.onSurface,
		contentColor = MaterialTheme.colorScheme.surface,
		shape = RoundedCornerShape(16.dp),
		iconSize = 28.dp,
		modifier = modifier.semantics {
			if (folderName != null) stateDescription = "Notas nuevas en $folderName"
		},
	)
}

@Composable
internal fun NotebookActionFab(
	icon: ImageVector,
	label: String,
	onClick: () -> Unit,
	size: Dp,
	containerColor: Color,
	contentColor: Color,
	border: BorderStroke? = null,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	iconSize: Dp = 24.dp,
	iconOffsetX: Dp = 0.dp,
	shape: Shape = CircleShape,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		enabled = enabled,
		color = if (enabled) containerColor else colors.onSurface.copy(alpha = 0.12f),
		contentColor = if (enabled) contentColor else colors.onSurface.copy(alpha = 0.38f),
		shape = shape,
		border = border,
		modifier =
			modifier.size(size).semantics {
				contentDescription = label
				role = Role.Button
			},
	) {
		Box(contentAlignment = Alignment.Center) {
			// Center the visible strokes of symbols with uneven padding in their viewport.
			Icon(icon, null, Modifier.size(iconSize).absoluteOffset(x = iconOffsetX))
		}
	}
}
