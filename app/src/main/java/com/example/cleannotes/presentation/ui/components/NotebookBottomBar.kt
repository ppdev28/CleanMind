package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.ui.design.MindIcons

/**
 * Four icon destinations in a floating pill that can narrow alongside the creation button.
 */
@Composable
fun NotebookBottomBar(
	selectedTab: NotesTab,
	onTabSelected: (NotesTab) -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier,
		shape = CircleShape,
		color = colors.surfaceContainerHighest,
		contentColor = colors.onSurface,
		border = BorderStroke(1.dp, colors.outlineVariant),
		shadowElevation = 4.dp,
	) {
		Row(
			Modifier.widthIn(max = 300.dp).fillMaxWidth().padding(4.dp).selectableGroup(),
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			NotesTab.entries.forEach { tab ->
				val label =
					stringResource(
						when (tab) {
							NotesTab.HOME -> R.string.notebook
							NotesTab.NOTES -> R.string.notes
							NotesTab.REMINDERS -> R.string.nav_reminders
							NotesTab.SEARCH -> R.string.search
						}
					)
				val icon =
					when (tab) {
						NotesTab.HOME -> MindIcons.Home
						NotesTab.NOTES -> MindIcons.StickyNote2
						NotesTab.REMINDERS -> MindIcons.Notifications
						NotesTab.SEARCH -> MindIcons.Search
					}
				val selected = selectedTab == tab
				Box(
					Modifier.weight(1f, fill = false).size(56.dp)
						.clip(CircleShape)
						.selectable(
							selected,
							enabled = enabled,
							role = Role.Tab,
							onClick = { onTabSelected(tab) },
						)
						.semantics { contentDescription = label },
					contentAlignment = Alignment.Center,
				) {
					if (selected) {
						Box(
							Modifier.fillMaxWidth().aspectRatio(1f)
								.background(colors.onPrimaryFixed, CircleShape)
								.border(1.dp, colors.primary, CircleShape),
						)
					}
					Icon(
						icon,
						null,
						tint = (if (selected) colors.primaryFixed else LocalContentColor.current)
							.copy(alpha = if (enabled) 1f else 0.38f),
					)
				}
			}
		}
	}
}
