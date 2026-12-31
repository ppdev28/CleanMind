package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons
import com.example.cleannotes.sync.SyncPhase

/** What the menu shows about web synchronisation. */
data class SyncIndicator(val phase: SyncPhase, val message: String) {
	val visible: Boolean get() = phase != SyncPhase.UNLINKED
	val needsAttention: Boolean get() = phase == SyncPhase.OFFLINE || phase == SyncPhase.ATTENTION
}

/**
 * Everything of the app that is not the section on screen, behind one button that is the same on
 * every tab. A dot appears only when something inside is worth a look.
 */
@Composable
fun AppMenuButton(
	onSettings: () -> Unit,
	sync: SyncIndicator? = null,
	onSync: () -> Unit = {},
	/** Absent while the AI is disabled. */
	onAssistant: (() -> Unit)? = null,
	assistantEnabled: Boolean = true,
	/** Absent where there is only one layout. */
	onToggleLayout: (() -> Unit)? = null,
	gridLayout: Boolean = false,
	/** The version that can be installed, if there is one. */
	update: String? = null,
	onUpdate: () -> Unit = {},
) {
	var open by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	val linked = sync?.takeIf { it.visible }
	val problem = linked?.needsAttention == true
	Box {
		IconButton(
			onClick = { open = true },
			modifier = Modifier.size(48.dp).semantics {
				contentDescription = "Más opciones"
				listOfNotNull(linked?.message?.takeIf { problem }, update?.let { "Versión $it disponible" })
					.takeIf { it.isNotEmpty() }?.let { stateDescription = it.joinToString(". ") }
			},
		) {
			Icon(MindIcons.MoreVert, null)
			if (problem || update != null) Box(
				// Its ring keeps it apart from the three dots, which share its colour in the light theme.
				Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 7.dp).size(12.dp)
					.background(colors.surface, CircleShape).padding(2.dp)
					.background(if (problem) colors.error else colors.tertiary, CircleShape)
			)
		}
		DropdownMenu(open, { open = false }) {
			@Composable
			fun entry(label: String, icon: ImageVector, enabled: Boolean = true, detail: String? = null, busy: Boolean = false, onClick: () -> Unit) =
				DropdownMenuItem(
					text = {
						Column {
							Text(label)
							detail?.let {
								Text(it, style = MaterialTheme.typography.bodySmall,
									color = if (problem) colors.error else colors.onSurfaceVariant)
							}
						}
					},
					onClick = { open = false; onClick() },
					enabled = enabled,
					leadingIcon = {
						if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = colors.onSurfaceVariant, strokeWidth = 2.dp)
						else Icon(icon, null, Modifier.size(20.dp))
					},
				)
			update?.let { entry("Actualizar a la $it", MindIcons.FileDownload, onClick = onUpdate) }
			onAssistant?.let { entry("Asistente", AIIcons.Spark, assistantEnabled, onClick = it) }
			onToggleLayout?.let {
				if (gridLayout) entry("Ver como lista", MindIcons.ViewList, onClick = it)
				else entry("Ver en cuadrícula", MindIcons.GridView, onClick = it)
			}
			linked?.let {
				val syncing = it.phase == SyncPhase.SYNCING
				entry(
					"Sincronizar ahora",
					when (it.phase) {
						SyncPhase.OFFLINE -> MindIcons.CloudOff
						SyncPhase.ATTENTION -> MindIcons.ErrorOutline
						else -> RoundedIcons.CloudDone
					},
					!syncing, it.message, syncing, onSync,
				)
			}
			if (update != null || onAssistant != null || onToggleLayout != null || linked != null)
				HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
			entry(stringResource(R.string.settings), MindIcons.Settings, onClick = onSettings)
		}
	}
}
