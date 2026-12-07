package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.MindIcons

/** One entry of the note menu. */
internal data class NoteAction(
	val label: String,
	val icon: ImageVector,
	val destructive: Boolean = false,
	val enabled: Boolean = true,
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
	selectionCount: Int?,
	enabled: Boolean,
	onBack: () -> Unit,
	onRetry: () -> Unit,
	onOptions: () -> Unit,
) {
	val failed = state.saveStatus == SaveStatus.ERROR && !state.loadFailed
	Row(
		Modifier.fillMaxWidth()
			.statusBarsPadding()
			.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
			.padding(horizontal = 16.dp, vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
			DesignIconButton(
				if (selectionCount == null) MindIcons.ArrowBack else MindIcons.Close,
				if (selectionCount == null) "Volver" else "Terminar selección",
				onClick = onBack,
			)
		}
		Box(Modifier.weight(1f).padding(start = 8.dp)) {
			Text(
				if (selectionCount == null || failed)
					saveLabel(state) + if (failed) " · Reintentar" else ""
				else if (selectionCount == 1) "1 bloque seleccionado"
				else "$selectionCount bloques seleccionados",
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
		Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
			DesignIconButton(MindIcons.MoreVert, "Más opciones", enabled, onOptions)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteActionsSheet(
	title: String,
	groups: List<List<NoteAction>>,
	onDismiss: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val scrollHeight = (LocalConfiguration.current.screenHeightDp * 0.53f).dp
	AppBottomSheet(onDismissRequest = onDismiss) {
		Row(
			Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(
				title,
				Modifier.weight(1f).semantics { heading() },
				style = MaterialTheme.typography.titleMedium,
			)
			DesignIconButton(MindIcons.Close, "Cerrar opciones", onClick = onDismiss)
		}
		Column(
			Modifier.fillMaxWidth()
				.heightIn(max = scrollHeight)
				.verticalScroll(rememberScrollState())
				.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			for (group in groups) {
				Surface(
					shape = RoundedCornerShape(18.dp),
					color = colors.surfaceContainerHigh,
				) {
					Column {
						group.forEachIndexed { index, action ->
							if (index > 0) HorizontalDivider(
								modifier = Modifier.padding(start = 52.dp, end = 16.dp),
								color = colors.outlineVariant,
							)
							val color = when {
								!action.enabled -> colors.onSurface.copy(alpha = 0.38f)
								action.destructive -> colors.error
								else -> colors.onSurface
							}
							Row(
								Modifier.fillMaxWidth()
									.clickable(enabled = action.enabled, role = Role.Button) {
										onDismiss()
										action.onClick()
									}
									.heightIn(min = 52.dp)
									.padding(horizontal = 16.dp, vertical = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(16.dp),
							) {
								Icon(action.icon, null, Modifier.size(20.dp), tint = color)
								Text(
									action.label,
									style = MaterialTheme.typography.bodyLarge,
									color = color,
								)
							}
						}
					}
				}
			}
		}
	}
}
