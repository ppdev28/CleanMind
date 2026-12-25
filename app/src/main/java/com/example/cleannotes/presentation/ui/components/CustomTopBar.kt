package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.MindIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomTopBar(
	onSettings: (() -> Unit)?,
	title: String,
	windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
	scrollBehavior: TopAppBarScrollBehavior? = null,
	onToggleLayout: (() -> Unit)? = null,
	gridLayout: Boolean = true,
	layoutLabel: String = "Cambiar vista",
	onAssistant: (() -> Unit)? = null,
	assistantEnabled: Boolean = true,
	/** Opens the search of everything; absent while searching. */
	onSearch: (() -> Unit)? = null,
	/** The way back from a section, with where it leads. */
	onBack: (() -> Unit)? = null,
	backLabel: String = "Volver",
	/** Shown just before Settings, such as the synchronisation status. */
	beforeSettings: (@Composable () -> Unit)? = null,
) {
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
				softWrap = false,
				// Shrinks beside the actions instead of losing letters with large text.
				autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = MaterialTheme.typography.headlineLarge.fontSize),
				overflow = TextOverflow.Clip,
			)
		},
		navigationIcon = {
			onBack?.let {
				IconButton(onClick = it, modifier = Modifier.size(48.dp)) { Icon(MindIcons.ArrowBack, backLabel) }
			}
		},
		actions = {
			onSearch?.let { open ->
				IconButton(onClick = open, enabled = assistantEnabled, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.Search, stringResource(R.string.search))
				}
			}
			onAssistant?.let { open ->
				IconButton(onClick = open, enabled = assistantEnabled, modifier = Modifier.size(48.dp)) {
					Icon(AIIcons.Spark, "Abrir asistente")
				}
			}
			onToggleLayout?.let { toggle ->
				IconButton(onClick = toggle, modifier = Modifier.size(48.dp)) {
					Icon(
						if (gridLayout) MindIcons.ViewList else MindIcons.GridView,
						layoutLabel
					)
				}
			}
			beforeSettings?.invoke()
			onSettings?.let {
				IconButton(onClick = it, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.Settings, stringResource(R.string.settings))
				}
			}
		},
	)
}
