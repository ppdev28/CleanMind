package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.MindIcons

/** One entry of the note menu. */
internal data class NoteAction(
	val label: String,
	val icon: ImageVector,
	val destructive: Boolean = false,
	val onClick: () -> Unit,
)

/** The quiet state of saving. A new, untouched note says nothing. */
internal fun saveLabel(state: EditNoteUiState) =
	when {
		state.loadFailed -> "No se pudo abrir"
		state.saveStatus == SaveStatus.ERROR -> "No se pudo guardar"
		state.saveStatus == SaveStatus.SAVING -> "Guardando…"
		state.hasChanges -> "Cambios sin guardar"
		state.saveStatus == SaveStatus.SAVED -> "Guardado"
		else -> ""
	}

@Composable
internal fun EditorTopBar(
	state: EditNoteUiState,
	actions: List<NoteAction>,
	enabled: Boolean,
	onBack: () -> Unit,
	onRetry: () -> Unit,
) {
	var menu by remember { mutableStateOf(false) }
	val failed = state.saveStatus == SaveStatus.ERROR && !state.loadFailed
	Row(
		Modifier.fillMaxWidth()
			.background(MaterialTheme.colorScheme.background)
			.statusBarsPadding()
			.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
			.padding(horizontal = 8.dp)
			.padding(top = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		DesignIconButton(MindIcons.ArrowBack, "Volver", onClick = onBack)
		Box(Modifier.weight(1f).padding(start = 8.dp)) {
			Text(
				saveLabel(state) + if (failed) " · Reintentar" else "",
				Modifier.clip(RoundedCornerShape(8.dp))
					.then(
						if (failed)
							Modifier.clickable(role = Role.Button, onClick = onRetry)
								.heightIn(min = 48.dp)
								.wrapContentHeight()
						else Modifier
					)
					.padding(horizontal = 4.dp)
					.semantics {
						// Only a failure interrupts a screen reader.
						if (failed) liveRegion = LiveRegionMode.Polite
					},
				style = MaterialTheme.typography.bodySmall,
				color =
					if (state.saveStatus == SaveStatus.ERROR) MaterialTheme.colorScheme.error
					else MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
		Box {
			DesignIconButton(MindIcons.MoreVert, "Más opciones", enabled) { menu = true }
			DropdownMenu(menu, { menu = false }) {
				actions.forEach { action ->
					val color =
						if (action.destructive) MaterialTheme.colorScheme.error
						else MaterialTheme.colorScheme.onSurface
					DropdownMenuItem(
						text = { Text(action.label, color = color) },
						leadingIcon = { Icon(action.icon, null, tint = color) },
						onClick = {
							menu = false
							action.onClick()
						},
					)
				}
			}
		}
	}
}
