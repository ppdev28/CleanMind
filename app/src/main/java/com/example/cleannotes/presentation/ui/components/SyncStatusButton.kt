package com.example.cleannotes.presentation.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.sync.SyncPhase

/** What the top bar shows about web synchronisation. */
data class SyncIndicator(val phase: SyncPhase, val message: String) {
	val visible: Boolean get() = phase != SyncPhase.UNLINKED
}

/** A check while everything is in step; tapping it tells where things stand and syncs again. */
@Composable
fun SyncStatusButton(indicator: SyncIndicator, onSync: () -> Unit, onOpenSettings: () -> Unit) {
	var open by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	Box {
		IconButton(
			onClick = { open = true },
			modifier = Modifier.size(48.dp).semantics {
				contentDescription = "Sincronización: ${indicator.message}"
			},
		) {
			when (indicator.phase) {
				SyncPhase.SYNCING -> CircularProgressIndicator(
					Modifier.size(18.dp),
					color = colors.onSurfaceVariant,
					strokeWidth = 2.dp,
				)
				SyncPhase.ATTENTION -> Icon(MindIcons.ErrorOutline, null)
				SyncPhase.OFFLINE -> Icon(MindIcons.CloudOff, null, tint = colors.error)
				SyncPhase.IDLE -> Icon(MindIcons.CheckCircle, null, tint = colors.onSurfaceVariant)
				SyncPhase.SYNCED, SyncPhase.UNLINKED -> Icon(MindIcons.CheckCircle, null)
			}
		}
		DropdownMenu(open, { open = false }) {
			DropdownMenuItem(
				text = {
					Text(
						indicator.message,
						style = MaterialTheme.typography.bodyMedium,
						color = colors.onSurfaceVariant,
					)
				},
				onClick = {},
				enabled = false,
			)
			DropdownMenuItem(
				text = { Text("Sincronizar ahora") },
				onClick = { open = false; onSync() },
				enabled = indicator.phase != SyncPhase.SYNCING,
			)
			DropdownMenuItem(
				text = { Text("Ajustes de sincronización") },
				onClick = { open = false; onOpenSettings() },
			)
		}
	}
}
