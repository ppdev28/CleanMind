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
import com.example.cleannotes.presentation.ui.theme.AccentBlue
import com.example.cleannotes.presentation.ui.theme.Gray0

/** Space a list leaves, besides the bottom bar, after its last item. */
val ListEndSpace = 16.dp

/** Creation action in the notebook's bottom row. */
@Composable
fun NewNoteFab(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	folderName: String? = null,
) {
	NotebookActionFab(
		icon = MindIcons.EditNote,
		label = "Nueva nota",
		onClick = onClick,
		size = 64.dp,
		containerColor = AccentBlue,
		shape = RoundedCornerShape(20.dp),
		iconSize = 42.dp,
		iconOffsetX = (-1.5).dp,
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
		contentColor = if (enabled) Gray0 else colors.onSurface.copy(alpha = 0.38f),
		shape = shape,
		shadowElevation = 12.dp,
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
