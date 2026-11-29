package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons

/** Bottom space a list needs to scroll its last item clear of the floating button. */
val FabClearance = 96.dp

/** The same space when the button is docked beside the assistant bar and covers nothing. */
val DockedClearance = 16.dp

/**
 * Creation action. It floats above the navigation bar, or sits beside the assistant bar, where it
 * stays flat and shares its height.
 */
@Composable
fun NewNoteFab(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	folderName: String? = null,
	docked: Boolean = false,
) {
	// A plain surface: the floating button of the theme cannot be lower than 56 dp.
	Surface(
		onClick = onClick,
		color = MaterialTheme.colorScheme.primary,
		contentColor = MaterialTheme.colorScheme.onPrimary,
		shape = RoundedCornerShape(18.dp),
		shadowElevation = if (docked) 0.dp else 6.dp,
		modifier =
			modifier.semantics {
				contentDescription = "Nueva nota"
				role = Role.Button
				if (folderName != null) stateDescription = "Notas nuevas en $folderName"
			},
	) {
		Row(
			Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 16.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Icon(MindIcons.Add, null, Modifier.size(20.dp))
			Text("Nueva", style = MaterialTheme.typography.labelLarge, maxLines = 1)
		}
	}
}
