package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.ui.design.MindIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomTopBar(
	onSettings: () -> Unit,
	title: String,
	windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
	scrollBehavior: TopAppBarScrollBehavior? = null,
	onToggleLayout: (() -> Unit)? = null,
	gridLayout: Boolean = true,
	layoutLabel: String = "Cambiar vista",
	noteFilter: String? = null,
	onNoteFilter: (String) -> Unit = {},
	onMindUnload: (() -> Unit)? = null,
) {
	var optionsExpanded by remember { mutableStateOf(false) }
	TopAppBar(
		modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
			.padding(horizontal = 4.dp),
		expandedHeight = 64.dp,
		windowInsets = windowInsets,
		scrollBehavior = scrollBehavior,
		colors = TopAppBarDefaults.topAppBarColors(
			containerColor = MaterialTheme.colorScheme.surface,
			scrolledContainerColor = MaterialTheme.colorScheme.surface,
			titleContentColor = MaterialTheme.colorScheme.onSurface,
			actionIconContentColor = MaterialTheme.colorScheme.onSurface,
		),
		title = {
			Text(
				title,
				modifier = Modifier.semantics { heading() },
				style = MaterialTheme.typography.headlineLarge,
				fontWeight = FontWeight.Bold,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		},
		actions = {
			onMindUnload?.let { unload ->
				IconButton(onClick = unload, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.Notes, "Mind Unload")
				}
			}
			if (onToggleLayout == null) {
				IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.Settings, stringResource(R.string.settings))
				}
			} else Box {
				IconButton(onClick = { optionsExpanded = true }, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.MoreVert, stringResource(R.string.notebook_options))
				}
				DropdownMenu(expanded = optionsExpanded, onDismissRequest = { optionsExpanded = false }) {
					DropdownMenuItem(
						text = { Text(layoutLabel) },
						leadingIcon = { Icon(if (gridLayout) MindIcons.ViewList else MindIcons.GridView, null) },
						onClick = { optionsExpanded = false; onToggleLayout() },
					)
					if (noteFilter != null) {
						HorizontalDivider()
						listOf("Todas", "Fijadas", "Con imágenes").forEach { label ->
							DropdownMenuItem(
								text = { Text(label) },
								trailingIcon = { if (label == noteFilter) Icon(MindIcons.Check, "Filtro activo") },
								onClick = { optionsExpanded = false; onNoteFilter(label) },
							)
						}
						HorizontalDivider()
					}
					DropdownMenuItem(
						text = { Text(stringResource(R.string.settings)) },
						leadingIcon = { Icon(MindIcons.Settings, null) },
						onClick = { optionsExpanded = false; onSettings() },
					)
				}
			}
		},
	)
}
