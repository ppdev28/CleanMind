package com.example.cleannotes.presentation.share

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.matches
import com.example.cleannotes.presentation.spaces.SearchField
import com.example.cleannotes.presentation.ui.ai.AIActivity
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.GroupDivider
import com.example.cleannotes.presentation.ui.design.GroupEmpty
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.spaces.SpaceIcon
import com.example.cleannotes.presentation.spaces.SpaceRow
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.share.ShareState

/** Asks where to keep what another app shared. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(
	state: ShareState,
	onNewNote: () -> Unit,
	onAddTo: (noteId: Int) -> Unit,
	onUpload: () -> Unit,
	onDismiss: () -> Unit,
) {
	var choosing by rememberSaveable { mutableStateOf(false) }
	AppBottomSheet(onDismissRequest = onDismiss) {
		BackHandler(choosing) { choosing = false }
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
				.padding(horizontal = 24.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			val picking = choosing && state.busy == null
			Row(verticalAlignment = Alignment.CenterVertically) {
				if (picking) DesignIconButton(MindIcons.ArrowBack, "Volver a las opciones") { choosing = false }
				Text(
					if (picking) "Añadir a una nota" else "Guardar en Clean Mind",
					Modifier.semantics { heading() },
					style = MaterialTheme.typography.titleLarge,
				)
			}
			if (!picking) SharedPreview(state)
			state.error?.let {
				Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
					style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
			}
			when {
				state.busy != null -> AIActivity(state.busy, Modifier.padding(vertical = 12.dp))
				picking -> NoteChoice(state, onAddTo)
				else -> {
					DesignRow("Nueva nota", MindIcons.EditNote, "Se abre para que puedas seguir escribiendo", onClick = onNewNote)
					if (state.notes.isNotEmpty())
						DesignRow("Añadir a una nota", MindIcons.Notes, "Al final de una que ya tengas") { choosing = true }
					if (state.linked && state.files.isNotEmpty())
						DesignRow("Subir a Documentos", MindIcons.Upload, "También en la web, hasta 64 MB por archivo", onClick = onUpload)
				}
			}
		}
	}
}

@Composable
private fun SharedPreview(state: ShareState) {
	val colors = MaterialTheme.colorScheme
	DesignGroup {
		if (state.subject.isNotBlank() || state.text.isNotBlank())
			Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				if (state.subject.isNotBlank()) Text(state.subject, style = MaterialTheme.typography.titleSmall,
					maxLines = 2, overflow = TextOverflow.Ellipsis)
				if (state.text.isNotBlank()) Text(state.text, style = MaterialTheme.typography.bodyMedium,
					color = colors.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
			}
		state.files.take(3).forEach { file ->
			Row(
				Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
				horizontalArrangement = Arrangement.spacedBy(12.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(if (file.isImage) MindIcons.Image else MindIcons.InsertDriveFile, null, Modifier.size(20.dp),
					tint = colors.onSurfaceVariant)
				Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
			}
		}
		if (state.files.size > 3) GroupEmpty("y ${state.files.size - 3} más")
	}
}

@Composable
private fun NoteChoice(state: ShareState, onAddTo: (Int) -> Unit) {
	var query by rememberSaveable { mutableStateOf("") }
	val matches = remember(state.notes, query) { state.notes.filter { it.matches(query.trim()) } }
	SearchField(query, { query = it }, "Buscar nota")
	DesignGroup(Modifier.heightIn(min = 68.dp)) {
		if (matches.isEmpty()) GroupEmpty("Ninguna nota coincide.")
		// For picking, not browsing: typing narrows a long collection.
		matches.take(30).forEachIndexed { index, note ->
			if (index > 0) GroupDivider()
			SpaceRow(
				note.title, DateUtils.recent(note.timestamp), onClick = { onAddTo(requireNotNull(note.id)) },
				leading = {
					val colors = MaterialTheme.colorScheme
					SpaceIcon(MindIcons.Notes, colors.surfaceContainerHigh, colors.onSurface)
				},
			)
		}
	}
}
