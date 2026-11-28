package com.example.cleannotes.presentation.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.ui.design.MindIcons

/** Four destinations in an 80 dp navigation bar attached to the window edge. */
@Composable
fun NotebookBottomBar(
	selectedTab: NotesTab,
	onTabSelected: (NotesTab) -> Unit,
	enabled: Boolean = true,
) {
	val colors = NavigationBarItemDefaults.colors(
		selectedIconColor = MaterialTheme.colorScheme.tertiary,
		selectedTextColor = MaterialTheme.colorScheme.onSurface,
		indicatorColor = MaterialTheme.colorScheme.tertiaryContainer,
		unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
		unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
	)
	NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
		NotesTab.entries.forEach { tab ->
			val label = when (tab) {
				NotesTab.HOME -> stringResource(R.string.home)
				NotesTab.NOTES -> stringResource(R.string.notes)
				NotesTab.REMINDERS -> stringResource(R.string.nav_reminders)
				NotesTab.SEARCH -> stringResource(R.string.search)
			}
			val icon = when (tab) {
				NotesTab.HOME -> MindIcons.Home
				NotesTab.NOTES -> MindIcons.StickyNote2
				NotesTab.REMINDERS -> MindIcons.Notifications
				NotesTab.SEARCH -> MindIcons.Search
			}
			NavigationBarItem(
				selected = selectedTab == tab,
				onClick = { onTabSelected(tab) },
				icon = { Icon(icon, null) },
				label = {
					Text(
						label,
						style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
						textAlign = TextAlign.Center,
						maxLines = 2,
					)
				},
				modifier = Modifier.semantics { contentDescription = label },
				enabled = enabled,
				colors = colors,
			)
		}
	}
}
