package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons

/** Space a list leaves, besides the bottom bar, after its last item. */
val ListEndSpace = 16.dp

/**
 * Creation action, outlined over whatever is behind it. It sits above the navigation bar, beside
 * the assistant bar when there is one.
 */
@Composable
fun NewNoteFab(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	folderName: String? = null,
) {
	// A plain surface: the floating button of the theme cannot be lower than 56 dp.
	Surface(
		onClick = onClick,
		color = Color.Transparent,
		contentColor = MaterialTheme.colorScheme.primary,
		shape = RoundedCornerShape(18.dp),
		border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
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
