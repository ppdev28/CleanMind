package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.cleannotes.R
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.*

/** Something the create button makes. The current section's own comes first. */
class CreateOption(val title: String, val icon: ImageVector, val detail: String, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteCreationSheet(options: List<CreateOption>, onDismiss: () -> Unit) {
	AppBottomSheet(onDismissRequest = onDismiss) {
		Column(
			Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp)
		) {
			Text(stringResource(R.string.create), style = MaterialTheme.typography.titleLarge)
			options.forEach { DesignRow(it.title, it.icon, it.detail, onClick = it.onClick) }
		}
	}
}
