package com.example.cleannotes.presentation.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.PillAction
import com.example.cleannotes.presentation.ui.settings.SettingsItemRow
import com.example.cleannotes.presentation.spaces.SpaceIcon
import com.example.cleannotes.presentation.spaces.SpaceRow
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.update.UpdateState
import com.example.cleannotes.update.UpdateStep

/** What changes in the new version, and one button that takes it as far as Android's installer. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
	state: UpdateState,
	onDownload: () -> Unit,
	onCancel: () -> Unit,
	onInstall: () -> Unit,
	onDismiss: () -> Unit,
) {
	val release = state.release ?: return
	// The installer opens by itself after a download asked for here, not each time the sheet does.
	var requested by remember { mutableStateOf(false) }
	LaunchedEffect(state.step, requested) {
		if (requested && state.step == UpdateStep.READY) {
			requested = false
			onInstall()
		}
	}
	AppBottomSheet(onDismissRequest = onDismiss) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			val colors = MaterialTheme.colorScheme
			Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text("Clean Mind ${release.version}", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
				val size = android.text.format.Formatter.formatShortFileSize(LocalContext.current, release.size)
				Text("Tienes la ${state.installed} · $size", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
			}
			state.error?.let {
				Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
					style = MaterialTheme.typography.bodyMedium, color = colors.error)
			}
			if (state.step == UpdateStep.DOWNLOADING) {
				Text("Descargando… ${(state.progress * 100).toInt()} %", style = MaterialTheme.typography.bodyMedium)
				LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth(), color = colors.tertiary)
				TextButton(onCancel) { Text("Cancelar") }
			} else {
				PillAction(
					if (state.step == UpdateStep.READY) "Instalar" else "Descargar e instalar",
					MindIcons.FileDownload,
					{ if (state.step == UpdateStep.READY) onInstall() else { requested = true; onDownload() } },
					Modifier.fillMaxWidth(), primary = true, enabled = state.step != UpdateStep.CHECKING,
				)
				Text(
					"Tus notas se conservan. Android te pedirá confirmación y, la primera vez, permiso para instalar desde Clean Mind.",
					style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
				)
			}
			if (release.notes.isNotBlank()) {
				Text("Novedades", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
				Text(release.notes, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
			}
		}
	}
}

/** The installed version in Ajustes; it looks for another one, or shows the one found. */
@Composable
fun UpdateRow(state: UpdateState, onCheck: () -> Unit, onOpen: () -> Unit) {
	val release = state.release
	SettingsItemRow(
		title = if (release != null) "Actualizar a la ${release.version}" else "Buscar actualizaciones",
		icon = MindIcons.FileDownload,
		subtitle = "Versión ${state.installed} · " + when {
			state.step == UpdateStep.CHECKING -> "Buscando…"
			state.step == UpdateStep.DOWNLOADING -> "Descargando la nueva…"
			state.error != null -> state.error
			release != null -> "Hay una nueva"
			state.checkedAt > 0 -> "Al día · ${DateUtils.recent(state.checkedAt)}"
			else -> "Se comprueba sola dos veces al día"
		},
		onClick = if (release != null) onOpen else onCheck,
	)
}

/** On Inicio, until it is installed or closed. */
@Composable
fun UpdateCard(version: String, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
	val colors = MaterialTheme.colorScheme
	DesignGroup(modifier) {
		SpaceRow(
			"Clean Mind $version disponible", "Ver novedades y actualizar", onClick = onOpen,
			leading = { SpaceIcon(MindIcons.FileDownload, colors.tertiaryContainer, colors.tertiary) },
			trailing = { DesignIconButton(MindIcons.Close, "Ocultar aviso de actualización", onClick = onDismiss) },
		)
	}
}
