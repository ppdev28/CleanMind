package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme

@Preview(
	name = "Editor · vacío",
	widthDp = 393,
	heightDp = 852,
	locale = "es",
	showBackground = true,
)
@Composable
private fun EmptyEditorPreview() {
	CleanMindTheme { EditNoteScreen(EditNoteUiState(), {}, {}, {}) }
}

@Preview(
	name = "Editor · claro",
	widthDp = 393,
	heightDp = 852,
	locale = "es",
	showBackground = true,
)
@Composable
private fun LightEditorPreview() = EditorPreview(false)

@Preview(
	name = "Editor · oscuro",
	widthDp = 393,
	heightDp = 852,
	locale = "es",
	showBackground = true,
)
@Composable
private fun DarkEditorPreview() = EditorPreview(true)

@Preview(
	name = "Editor · texto grande",
	widthDp = 320,
	heightDp = 740,
	fontScale = 1.5f,
	locale = "es",
	showBackground = true,
)
@Composable
private fun LargeTextEditorPreview() = EditorPreview(false)

@Composable
private fun EditorPreview(dark: Boolean) {
	CleanMindTheme(darkTheme = dark) {
		EditNoteScreen(
			EditNoteUiState(
				title = "Ideas para el fin de semana",
				body =
					NoteBody.of(
						NoteDocument(
							icon = "🌱",
							tags = listOf("descanso"),
							blocks =
								listOf(
									textBlock("Salir sin prisa", BlockType.HEADING2),
									textBlock(
										"Pasear por el parque y descubrir una cafetería nueva.",
										marks = listOf(TextMark(0, 20, MarkKind.BOLD)),
									),
									textBlock("Llevar un libro", BlockType.CHECKLIST, checked = true),
									textBlock("Silenciar el móvil", BlockType.CHECKLIST),
									dividerBlock(),
									textBlock("Sin agenda, sin listas largas.", BlockType.QUOTE),
								),
						)
					),
				saveStatus = SaveStatus.SAVED,
			),
			{},
			{},
			{},
		)
	}
}
