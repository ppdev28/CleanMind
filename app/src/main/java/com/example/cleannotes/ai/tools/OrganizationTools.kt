package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.model.*
import kotlinx.serialization.json.*

/** The app classifies with folders, tags and pins; it has no priority field. */
internal object OrganizationTools {
	private val noteId = "note_id" to JsonSchema.integer("Id de la nota.", 1)
	private val folderParam = "folder" to JsonSchema.string("Nombre de carpeta.", 40)

	val all =
		listOf(
			AITool(
				"list_folders",
				"Lista las carpetas y las etiquetas, con cuántas notas tiene cada una.",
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
						putJsonArray("etiquetas") {
							notes
								.filter { !it.isReminder }
								.flatMap { it.document.tags }
								.groupBy { it.lowercase() }
								.values
								.sortedByDescending { it.size }
								.take(50)
								.forEach { uses ->
									addJsonObject {
										put("nombre", uses.first())
										put("notas", uses.size)
									}
								}
						}
					}
				)
			},
			AITool(
				"create_folder",
				"Propone crear una carpeta vacía.",
				JsonSchema.obj(folderParam, required = listOf("folder")),
				needsNotes,
			) { args ->
				val name = folderName(args.text("folder").orEmpty())
				if (folders.any { folderNameKey(it.name) == folderNameKey(name) })
					throw ToolFailure("Ya existe una carpeta con ese nombre.")
				ToolOutcome.Proposal(AIAction.CreateFolder(name))
			},
			AITool(
				"rename_folder",
				"Propone cambiar el nombre de una carpeta.",
				JsonSchema.obj(
					folderParam,
					"new_name" to JsonSchema.string("Nombre nuevo.", 40),
					required = listOf("folder", "new_name"),
				),
				needsNotes,
			) { args ->
				val folder = findFolder(args.text("folder").orEmpty())
				val name = folderName(args.text("new_name").orEmpty())
				if (name == folder.name) throw ToolFailure("La carpeta ya se llama así.")
				if (
					folders.any {
						it.id != folder.id && folderNameKey(it.name) == folderNameKey(name)
					}
				)
					throw ToolFailure("Ya existe una carpeta con ese nombre.")
				ToolOutcome.Proposal(AIAction.RenameFolder(folder.name, name))
			},
			AITool(
				"delete_folder",
				"Propone eliminar una carpeta. Sus notas se conservan sin carpeta. Solo si el " +
					"usuario lo pide o al reorganizar.",
				JsonSchema.obj(folderParam, required = listOf("folder")),
				needsNotes,
			) { args ->
				val folder = findFolder(args.text("folder").orEmpty())
				ToolOutcome.Proposal(
					AIAction.DeleteFolder(folder.name, notes.count { it.folderId == folder.id })
				)
			},
			AITool(
				"move_note_to_folder",
				"Propone clasificar una nota en una carpeta. Un nombre nuevo crea la carpeta; " +
					"vacío la saca de su carpeta.",
				JsonSchema.obj(
					noteId,
					folderParam,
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
				"rename_tag",
				"Propone cambiar una etiqueta en todas las notas que la tienen. Con new_name " +
					"vacío la elimina. Para las etiquetas de una sola nota usa update_note.",
				JsonSchema.obj(
					"tag" to JsonSchema.string("Etiqueta actual.", MAX_TAG_CHARS),
					"new_name" to
						JsonSchema.string("Etiqueta nueva; vacío la elimina.", MAX_TAG_CHARS),
					required = listOf("tag", "new_name"),
				),
				needsNotes,
			) { args ->
				val tag = args.text("tag")?.trimStart('#').orEmpty()
				val tagged =
					notes.filter { note ->
						!note.isReminder && note.document.tags.any { it.equals(tag, true) }
					}
				if (tagged.isEmpty()) throw ToolFailure("Ninguna nota tiene esa etiqueta.")
				val current = tagged.first().document.tags.first { it.equals(tag, true) }
				val name = normalizedTags(listOf(args.raw("new_name").orEmpty())).firstOrNull()
				if (name == current) throw ToolFailure("La etiqueta ya se llama así.")
				ToolOutcome.Proposal(
					AIAction.RenameTag(current, name, tagged.mapNotNull { it.id })
				)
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
