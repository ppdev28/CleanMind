package com.example.cleannotes.presentation.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.presentation.ui.components.SyncIndicator
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import com.example.cleannotes.sync.SyncPhase

@Preview(
	name = "Inicio · claro",
	widthDp = 390,
	heightDp = 844,
	locale = "es",
	showBackground = true,
)
@Composable
private fun HomeLightPreview() = HomePreview(dark = false)

@Preview(
	name = "Inicio · oscuro",
	widthDp = 390,
	heightDp = 844,
	locale = "es",
	showBackground = true,
)
@Composable
private fun HomeDarkPreview() = HomePreview(dark = true)

@Preview(
	name = "Inicio vacío · texto grande",
	widthDp = 360,
	heightDp = 800,
	fontScale = 1.5f,
	locale = "es",
	showBackground = true,
)
@Composable
private fun HomeEmptyPreview() = HomePreview(dark = false, empty = true)

@Composable
private fun HomePreview(dark: Boolean, empty: Boolean = false) {
	val now = System.currentTimeMillis()
	val day = 86_400_000L
	val notes =
		if (empty) emptyList()
		else
			listOf(
				Note(1, "Reyes Saris", NoteDocument(text = "Ideas de regalos").encode(), now - day),
				Note(2, "Falla en tarjeta Sevilla", NoteDocument(text = "Notas técnicas").encode(), now - 2 * day),
				Note(3, "Arquitectura Clean Mind", NoteDocument(text = "Sync y Room v7").encode(), now - 2 * day),
				Note(4, "FEATURE: Mind Unload", NoteDocument(text = "Captura rápida", pinned = true).encode(), now - 2 * day),
				Note(5, "Ideas para campaña Q1", NoteDocument(text = "Borrador").encode(), now - 3 * day),
				Note(6, "Reunión de producto", NoteDocument(text = "Resumen").encode(), now - 4 * day),
				Note(7, "Lista de tareas pendientes", NoteDocument(text = "Checklist").encode(), now - 5 * day),
				Note(8, "Roadmap de diseño", NoteDocument(text = "Pantallas").encode(), now - 7 * day),
			)
	CleanMindTheme(darkTheme = dark) {
		com.example.cleannotes.presentation.notebook.NotebookScreen(
			state =
				com.example.cleannotes.presentation.notebook.NotesUiState(
					allNotes = notes,
					isLoading = false,
				),
			onTabSelected = {},
			onQueryChange = {},
			onRetry = {},
			onDismissError = {},
			onOpenNote = {},
			onCreate = {},
			onSettings = {},
			onAssistant = {},
			onQuickUnload = {},
			sync = SyncIndicator(SyncPhase.SYNCED, "Sincronizado"),
		)
	}
}
