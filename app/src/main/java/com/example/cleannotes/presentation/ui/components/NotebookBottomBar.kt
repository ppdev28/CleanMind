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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.ui.design.RoundedIcons
import com.example.cleannotes.presentation.ui.theme.labelTones

private val BarTabs = listOf(NotesTab.HOME, NotesTab.UNLOAD, NotesTab.NOTES, NotesTab.REMINDERS, NotesTab.SPACES)

/** From this font scale the names no longer fit under their icons, so TalkBack keeps them alone. */
private const val LargeText = 1.3f

/**
 * Full-width docked bottom navigation bar with five destinations:
 * Inicio, Bandeja, Notas, Recordar and Espacios.
 * A section inside Espacios keeps Espacios marked, and tapping it returns to the hub.
 */
@Composable
fun NotebookBottomBar(
	selectedTab: NotesTab,
	onTabSelected: (NotesTab) -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	unloadPendingCount: Int = 0,
) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	val current = if (selectedTab.isSection) NotesTab.SPACES else selectedTab
	val named = LocalDensity.current.fontScale < LargeText
	Surface(
		modifier = modifier.fillMaxWidth(),
		color = colors.surface,
		contentColor = colors.onSurface,
	) {
		Column(Modifier.fillMaxWidth()) {
			HorizontalDivider(color = colors.surfaceVariant)
			Row(
				Modifier
					.fillMaxWidth()
					.windowInsetsPadding(
						WindowInsets.safeDrawing.only(
							WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
						)
					)
					.padding(horizontal = 4.dp, vertical = 4.dp)
					.selectableGroup(),
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				BarTabs.forEach { tab ->
					val selected = current == tab
					val label = when (tab) {
						NotesTab.HOME -> stringResource(R.string.notebook)
						NotesTab.UNLOAD -> stringResource(R.string.nav_unload)
						NotesTab.NOTES -> stringResource(R.string.notes)
						NotesTab.REMINDERS -> stringResource(R.string.nav_reminders)
						else -> stringResource(R.string.spaces)
					}
					val icon = when (tab) {
						NotesTab.HOME -> if (selected) RoundedIcons.HomeFilled else RoundedIcons.Home
						NotesTab.UNLOAD -> if (selected) RoundedIcons.InboxFilled else RoundedIcons.Inbox
						NotesTab.NOTES -> if (selected) RoundedIcons.NoteFilled else RoundedIcons.Note
						NotesTab.REMINDERS -> if (selected) RoundedIcons.BellFilled else RoundedIcons.Bell
						else -> if (selected) RoundedIcons.GridSpacesFilled else RoundedIcons.GridSpaces
					}
					val tint = (if (selected) colors.tertiary else tones.muted)
						.copy(alpha = if (enabled) 1f else 0.38f)
					val tabDescription = if (tab == NotesTab.UNLOAD && unloadPendingCount > 0) {
						"$label, $unloadPendingCount"
					} else label
					Column(
						Modifier
							.weight(1f)
							.heightIn(min = 56.dp)
							.selectable(
								selected,
								enabled = enabled,
								role = Role.Tab,
								onClick = { onTabSelected(tab) },
							)
							.semantics { contentDescription = tabDescription },
						verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
						horizontalAlignment = Alignment.CenterHorizontally,
					) {
						Box(contentAlignment = Alignment.TopEnd) {
							Icon(icon, null, Modifier.size(22.dp), tint = tint)
							if (tab == NotesTab.UNLOAD && unloadPendingCount > 0) {
								Box(
									Modifier
										.size(6.dp)
										.clip(CircleShape)
										.background(colors.tertiary)
								)
							}
						}
						if (named) Text(
							label,
							Modifier.clearAndSetSemantics {},
							style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
							fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
							color = tint,
							maxLines = 1,
							softWrap = false,
						)
					}
				}
			}
		}
	}
}
