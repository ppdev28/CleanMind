package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.model.folderNameKey
import kotlinx.serialization.json.*

/** The app classifies with folders and pins; it has no tags or priority fields. */
internal object OrganizationTools {
	private val noteId = "note_id" to JsonSchema.integer("Id de la nota.", 1)

	val all =
		listOf(
			AITool(
				"list_folders",
				"Lista las carpetas, que son las categorías disponibles. No existen etiquetas.",
				JsonSchema.obj(),
				needsNotes,
			) { _ ->
				ToolOutcome.Data(
					buildJsonObject {
						putJsonArray("carpetas") {
							folders.take(50).forEach { folder ->
								addJsonObject {
									put("nombre", folder.name)
									put("notas", notes.count { it.folderId == folder.id })
								}
							}
						}
						put("sin_carpeta", notes.count { !it.isReminder && it.folderId == null })
					}
				)
			},
			AITool(
				"move_note_to_folder",
				"Propone clasificar una nota en una carpeta. Un nombre nuevo crea la carpeta; " +
					"vacío la saca de su carpeta.",
				JsonSchema.obj(
					noteId,
					"folder" to JsonSchema.string("Nombre de carpeta.", 40),
					required = listOf("note_id", "folder"),
				),
				needsNotes,
			) { args ->
				val note = editableNote(args.int("note_id"))
				val folder = args.text("folder")?.let(::folderName)
				val current = folderName(note)
				if (folder?.let(::folderNameKey) == current?.let(::folderNameKey))
					throw ToolFailure("La nota ya está ahí.")
				ToolOutcome.Proposal(AIAction.MoveToFolder(requireNotNull(note.id), folder))
			},
			AITool(
				"set_pinned",
				"Propone fijar o desfijar una nota para destacarla.",
				JsonSchema.obj(
					noteId,
					"pinned" to JsonSchema.boolean("Fijada."),
					required = listOf("note_id", "pinned"),
				),
				needsNotes,
			) { args ->
				val note = editableNote(args.int("note_id"))
				val pinned = args.flag("pinned") == true
				if (note.document.pinned == pinned) throw ToolFailure("La nota ya está así.")
				ToolOutcome.Proposal(AIAction.SetPinned(requireNotNull(note.id), pinned))
			},
		)
}
