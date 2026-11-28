package com.example.cleannotes.presentation.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons

/** Bottom space a list needs to scroll its last item clear of the floating button. */
val FabClearance = 96.dp

/** Creation action floating above the navigation bar. */
@Composable
fun NewNoteFab(onClick: () -> Unit, folderName: String? = null) {
	ExtendedFloatingActionButton(
		onClick = onClick,
		icon = { Icon(MindIcons.Add, null) },
		text = { Text("Nueva nota", style = MaterialTheme.typography.labelLarge) },
		containerColor = MaterialTheme.colorScheme.primary,
		contentColor = MaterialTheme.colorScheme.onPrimary,
		modifier = Modifier.semantics {
			contentDescription = "Nueva nota"
			if (folderName != null) stateDescription = "Notas nuevas en $folderName"
		},
	)
}
