package com.example.cleannotes.presentation.ui.edit_note.blocks

import com.example.cleannotes.model.blocks.BlockType
import java.text.Normalizer

/** A block that can be inserted from the "/" menu and from the add button. */
data class SlashCommand(
	val type: BlockType,
	val label: String,
	/** What can be typed after the slash, the first one being the documented name. */
	val keywords: List<String>,
)

object SlashCommands {
	val all =
		listOf(
			SlashCommand(BlockType.PARAGRAPH, "Texto", listOf("text", "texto", "parrafo")),
			SlashCommand(BlockType.HEADING1, "Título 1", listOf("heading", "h1", "titulo")),
			SlashCommand(BlockType.HEADING2, "Título 2", listOf("heading2", "h2", "subtitulo")),
			SlashCommand(BlockType.HEADING3, "Título 3", listOf("heading3", "h3", "encabezado")),
			SlashCommand(
				BlockType.CHECKLIST,
				"Lista de tareas",
				listOf("todo", "check", "tarea", "casilla"),
			),
			SlashCommand(BlockType.BULLET, "Lista", listOf("bullet", "lista", "vinetas")),
			SlashCommand(BlockType.NUMBERED, "Lista numerada", listOf("numbered", "numeros")),
			SlashCommand(BlockType.TOGGLE, "Plegable", listOf("toggle", "plegable")),
			SlashCommand(BlockType.QUOTE, "Cita", listOf("quote", "cita")),
			SlashCommand(BlockType.CALLOUT, "Destacado", listOf("callout", "destacado", "aviso")),
			SlashCommand(BlockType.DIVIDER, "Separador", listOf("divider", "separador", "linea")),
			SlashCommand(BlockType.CODE, "Código", listOf("code", "codigo")),
			SlashCommand(BlockType.IMAGE, "Imagen", listOf("image", "imagen", "foto")),
			SlashCommand(BlockType.LINK, "Enlace", listOf("link", "enlace", "url")),
			SlashCommand(
				BlockType.NOTE_REFERENCE,
				"Referencia a nota",
				listOf("note", "nota", "referencia"),
			),
		)

	fun label(type: BlockType) = all.first { it.type == type }.label

	/** Ignores case and accents, in Spanish or with the English names. */
	fun search(query: String): List<SlashCommand> {
		val term = fold(query)
		if (term.isEmpty()) return all
		val starting = all.filter { command ->
			command.keywords.any { it.startsWith(term) } || fold(command.label).startsWith(term)
		}
		return (starting + all.filter { term in fold(it.label) }).distinct()
	}

	fun fold(value: String) =
		Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
			.replace(Regex("\\p{Mn}+"), "")
			.lowercase()
}
