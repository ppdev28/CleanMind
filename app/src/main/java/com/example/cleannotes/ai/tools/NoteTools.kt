package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.model.*
import kotlinx.serialization.json.*

/** Reading and writing notes. Read tools answer at once; write tools only return a proposal. */
internal object NoteTools {
	private const val DETAIL_CHARS = 6_000
	private const val DUPLICATE_SCAN = 300

	private val id = "id" to JsonSchema.integer("Id del elemento.", 1)
	private fun tags(description: String) =
		"tags" to JsonSchema.array(description, JsonSchema.string("Etiqueta.", MAX_TAG_CHARS), MAX_TAGS)
	private val filters =
		arrayOf(
			"kind" to
				JsonSchema.string("Tipo de elemento.", options = listOf("note", "task", "any")),
			"created_after" to JsonSchema.string("Creado desde este día, YYYY-MM-DD.", 10),
			"created_before" to JsonSchema.string("Creado hasta este día incluido, YYYY-MM-DD.", 10),
			"limit" to JsonSchema.integer("Máximo de resultados.", 1, 50),
			"offset" to JsonSchema.integer("Resultados que se saltan, para ver los siguientes."),
		)

	val all =
		listOf(
			AITool(
				"search_notes",
				"Busca notas y tareas que contengan un texto en el título o el contenido. Usa una " +
					"sola palabra o expresión corta; si no hay resultados, prueba un sinónimo.",
				JsonSchema.obj(
					"query" to JsonSchema.string("Texto a buscar.", 100),
					*filters,
					required = listOf("query"),
				),
				needsAny,
			) { args ->
				val query = args.text("query") ?: throw ToolFailure("query está vacío.")
				results(filtered(args).filter { it.matches(query) }, args)
			},
			AITool(
				"list_notes",
				"Lista notas y tareas recientes, opcionalmente por carpeta, etiqueta o fecha de " +
					"creación.",
				JsonSchema.obj(
					"folder" to JsonSchema.string("Nombre de carpeta.", 40),
					"tag" to JsonSchema.string("Etiqueta.", MAX_TAG_CHARS),
					*filters,
				),
				needsAny,
			) { args ->
				val folder = args.text("folder")?.let { name -> findFolder(name) }
				val tag = args.text("tag")?.trimStart('#')
				results(
					filtered(args).filter { note ->
						(folder == null || note.folderId == folder.id) &&
							(tag == null || note.document.tags.any { it.equals(tag, true) })
					},
					args,
				)
			},
			AITool(
				"get_note",
				"Lee una nota o tarea completa. Si es larga, vuelve a llamar con siguiente_offset.",
				JsonSchema.obj(
					id,
					"offset" to JsonSchema.integer("Carácter desde el que leer."),
					required = listOf("id"),
				),
				needsAny,
			) { args ->
				val note = require(args.int("id"))
				ToolOutcome.Data(
					detail(note, args.int("offset") ?: 0, DETAIL_CHARS),
					listOfNotNull(note.id),
				)
			},
			AITool(
				"find_duplicates",
				"Detecta notas posiblemente duplicadas por título o por palabras compartidas.",
				JsonSchema.obj(),
				needsNotes,
			) { _ ->
				duplicates()
			},
			AITool(
				"create_note",
				"Propone crear una nota. Las ideas, pensamientos y listas son notas.",
				JsonSchema.obj(
					"title" to JsonSchema.string("Título breve.", 120),
					"text" to JsonSchema.string("Cuerpo en texto plano.", 4_000),
					"folder" to JsonSchema.string("Carpeta existente o nueva, solo si ayuda.", 40),
					"checklist" to
						JsonSchema.array("Casillas.", JsonSchema.string("Elemento.", 200), 30),
					tags("Etiquetas, solo si ayudan."),
					required = listOf("title"),
				),
				needsNotes,
			) { args ->
				ToolOutcome.Proposal(
					AIAction.CreateNote(
						args.text("title") ?: throw ToolFailure("title está vacío."),
						args.text("text").orEmpty(),
						args.text("folder")?.let(::folderName),
						args.texts("checklist"),
						normalizedTags(args.texts("tags")),
					)
				)
			},
			AITool(
				"update_note",
				"Propone cambiar el título, subtítulo, etiquetas o icono de una nota, o añadir " +
					"texto al final. Para reescribir o borrar contenido usa edit_note_content.",
				JsonSchema.obj(
					id,
					"title" to JsonSchema.string("Título nuevo.", 120),
					"subtitle" to JsonSchema.string("Subtítulo nuevo.", 200),
					"append_text" to JsonSchema.string("Texto que se añade al final.", 4_000),
					tags("Todas las etiquetas que debe tener: sustituyen a las actuales; [] las quita."),
					"icon" to JsonSchema.string("Un emoji; vacío quita el icono.", 8),
					required = listOf("id"),
				),
				needsNotes,
			) { args ->
				val note = editableNote(args.int("id"))
				val action =
					AIAction.UpdateNote(
						requireNotNull(note.id),
						args.text("title"),
						args.raw("subtitle")?.takeIf { it != note.document.subtitle },
						args.text("append_text"),
						args.textsOrNull("tags")
							?.let(::normalizedTags)
							?.takeIf { it != note.document.tags },
						args.raw("icon")?.takeIf { it != note.document.icon },
					)
				if (action == AIAction.UpdateNote(action.targetId))
					throw ToolFailure("Indica qué cambiar.")
				ToolOutcome.Proposal(action)
			},
			AITool(
				"delete_item",
				"Propone eliminar para siempre una nota o tarea entera. Solo si el usuario lo pide.",
				JsonSchema.obj(id, required = listOf("id")),
				needsAny,
			) { args ->
				val item = require(args.int("id"))
				ToolOutcome.Proposal(
					AIAction.DeleteItem(requireNotNull(item.id), item.fingerprint(), item.isReminder)
				)
			},
		)

	private fun Workspace.filtered(args: ToolArgs): List<Note> {
		val after = args.text("created_after")?.let { day(it) }
		val before = args.text("created_before")?.let { day(it) + DAY_MILLIS }
		val kind = args.text("kind") ?: "any"
		return notes.filter {
			(kind == "any" || (kind == "task") == it.isTask) &&
				(after == null || it.creationTimestamp() >= after) &&
				(before == null || it.creationTimestamp() < before)
		}
	}

	private fun Workspace.results(found: List<Note>, args: ToolArgs): ToolOutcome {
		val skipped = args.int("offset") ?: 0
		val shown =
			found.sortedByDescending { it.timestamp }.drop(skipped).take(args.int("limit") ?: 10)
		return ToolOutcome.Data(
			buildJsonObject {
				put("total", found.size)
				put("resultados", JsonArray(shown.map { summary(it) }))
				if (skipped + shown.size < found.size) put("siguiente_offset", skipped + shown.size)
			},
			shown.mapNotNull { it.id },
		)
	}

	private fun Workspace.duplicates(): ToolOutcome {
		val candidates =
			notes
				.filter { !it.isReminder }
				.sortedByDescending { it.timestamp }
				.take(DUPLICATE_SCAN)
				.map { Triple(it, titleKey(it.title), words(it)) }
		val pairs = buildList {
			for (i in candidates.indices) for (j in i + 1 until candidates.size) {
				val (first, firstTitle, firstWords) = candidates[i]
				val (second, secondTitle, secondWords) = candidates[j]
				val shared = firstWords.count { it in secondWords }
				val union = firstWords.size + secondWords.size - shared
				if (firstTitle == secondTitle || union >= 5 && shared * 10 >= union * 7)
					add(first to second)
				if (size == 8) return@buildList
			}
		}
		return ToolOutcome.Data(
			buildJsonObject {
				putJsonArray("posibles_duplicados") {
					pairs.forEach { (first, second) ->
						add(JsonArray(listOf(summary(first), summary(second))))
					}
				}
			},
			pairs.flatMap { listOfNotNull(it.first.id, it.second.id) }.distinct(),
		)
	}

	private fun words(note: Note) =
		"${note.title} ${note.searchableText}"
			.lowercase()
			.split(Regex("[^\\p{L}\\p{N}]+"))
			.filter { it.length > 3 }
			.toSet()
}

internal const val DAY_MILLIS = 24 * 60 * 60 * 1_000L

internal fun titleKey(title: String) = title.trim().replace(Regex("\\s+"), " ").lowercase()

internal fun day(text: String) =
	AIDates.parseDay(text) ?: throw ToolFailure("Usa una fecha real con formato YYYY-MM-DD.")

internal fun Workspace.findFolder(name: String): NoteFolder {
	val key = folderNameKey(folderName(name))
	return folders.firstOrNull { folderNameKey(it.name) == key }
		?: throw ToolFailure("No existe una carpeta con ese nombre.")
}

internal fun folderName(value: String) =
	runCatching { normalizedFolderName(value) }
		.getOrElse { throw ToolFailure("El nombre de carpeta admite de 1 a 40 caracteres.") }

/** Reminders have their own editor, which shows no text, folder or checklist. */
internal fun Workspace.editableNote(id: Int?): Note =
	require(id).also {
		if (it.isReminder) throw ToolFailure("Es una tarea; esta herramienta solo admite notas.")
	}
