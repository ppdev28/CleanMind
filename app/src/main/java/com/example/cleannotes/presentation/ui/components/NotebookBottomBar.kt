package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.ui.design.MindIcons

/**
 * The four destinations as icons in a floating pill, only as wide as they need. The selected one
 * sits in a circle; names are announced but not drawn.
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
		color = colors.tertiaryContainer,
		contentColor = colors.onTertiaryContainer,
		shadowElevation = 6.dp,
	) {
		Row(
			Modifier.padding(4.dp).selectableGroup(),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			NotesTab.entries.forEach { tab ->
				val label =
					stringResource(
						when (tab) {
							NotesTab.HOME -> R.string.home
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
					Modifier.size(56.dp)
						.clip(CircleShape)
						.background(
							if (selected) colors.onTertiaryContainer.copy(alpha = 0.14f)
							else Color.Transparent
						)
						.selectable(
							selected,
							enabled = enabled,
							role = Role.Tab,
							onClick = { onTabSelected(tab) },
						)
						.semantics { contentDescription = label },
					contentAlignment = Alignment.Center,
				) {
					Icon(
						icon,
						null,
						tint =
							LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.38f),
					)
				}
			}
		}
	}
}
