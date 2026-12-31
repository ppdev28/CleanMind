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
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons

val TopBarHeight = 64.dp

/** The section's name, the search and one menu: whatever the tab, never more than that. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomTopBar(
	title: String,
	windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
	scrollBehavior: TopAppBarScrollBehavior? = null,
	/** Opens the search of everything; absent while searching. */
	onSearch: (() -> Unit)? = null,
	searchEnabled: Boolean = true,
	/** Optional discreet quick-capture action for Mind Unload. */
	onQuickUnload: (() -> Unit)? = null,
	/** The way back from a section, with where it leads. */
	onBack: (() -> Unit)? = null,
	backLabel: String = "Volver",
	menu: @Composable () -> Unit = {},
) {
	TopAppBar(
		modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
			.padding(horizontal = 4.dp),
		expandedHeight = TopBarHeight,
		windowInsets = windowInsets,
		scrollBehavior = scrollBehavior,
		colors = TopAppBarDefaults.topAppBarColors(
			containerColor = MaterialTheme.colorScheme.surface,
			scrolledContainerColor = MaterialTheme.colorScheme.surface,
			titleContentColor = MaterialTheme.colorScheme.onSurface,
			actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
			onQuickUnload?.let { capture ->
				IconButton(onClick = capture, enabled = searchEnabled, modifier = Modifier.size(48.dp)) {
					Icon(RoundedIcons.Brain, stringResource(R.string.unload_quick_title), Modifier.size(22.dp))
				}
			}
			onSearch?.let { open ->
				IconButton(onClick = open, enabled = searchEnabled, modifier = Modifier.size(48.dp)) {
					Icon(MindIcons.Search, stringResource(R.string.search))
				}
			}
			menu()
		},
	)
}
