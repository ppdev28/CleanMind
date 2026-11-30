package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.services.EditorAssist
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.blocks.*
import kotlinx.serialization.json.*

/**
 * The body of a note, block by block. The model names blocks by their position in the note; the
 * proposal keeps the blocks themselves, so it still points at them if positions move.
 */
internal object ContentTools {
	private const val PAGE_BLOCKS = 40
	private const val PAGE_CHARS = 6_000
	private const val MAX_BLOCK_CHARS = 6_000
	private const val MAX_CHANGES = 40

	private val noteId = "note_id" to JsonSchema.integer("Id de la nota.", 1)

	val all =
		listOf(
			AITool(
				"get_note_blocks",
				"Lee los bloques numerados de una nota. Úsala antes de cambiar su contenido. Si es " +
					"larga, vuelve a llamar con from=siguiente.",
				JsonSchema.obj(
					noteId,
					"from" to JsonSchema.integer("Primer bloque que se lee.", 1),
					required = listOf("note_id"),
				),
				needsNotes,
			) { args ->
				read(readableNote(args.int("note_id")), args.int("from") ?: 1)
			},
			AITool(
				"edit_note_content",
				"Propone reescribir, añadir, mover o eliminar bloques de una nota (párrafos, " +
					"listas, casillas, encabezados). Los números son los de get_note_blocks antes " +
					"de cualquier cambio. Envía en una sola llamada todos los cambios de una nota.",
				JsonSchema.obj(
					noteId,
					"changes" to
						JsonSchema.array(
							"Cambios.",
							JsonSchema.obj(
								"op" to
									JsonSchema.string(
										"Operación.",
										options = BlockEdit.Op.entries.map { it.name.lowercase() },
									),
								"block" to
									JsonSchema.integer(
										"Bloque que se cambia, mueve o elimina.",
										1,
									),
								"after" to
									JsonSchema.integer(
										"Para insert y move: bloque al que sigue. 0 es el " +
											"principio; si se omite, el final."
									),
								"type" to
									JsonSchema.string(
										"Tipo de bloque.",
										options = EditorAssist.lineTypes + "divider",
									),
								"text" to
									JsonSchema.string(
										"Texto sin marcas de lista ni Markdown.",
										MAX_BLOCK_CHARS,
									),
								"checked" to JsonSchema.boolean("Casilla marcada."),
								"level" to JsonSchema.integer("Nivel de anidación.", 0, 5),
								required = listOf("op"),
							),
							MAX_CHANGES,
						),
					required = listOf("note_id", "changes"),
				),
				needsNotes,
			) { args ->
				val note = readableNote(args.int("note_id"))
				val blocks = blocks(note)
				val edits = args.objects("changes").mapNotNull { edit(it, blocks) }
				if (edits.isEmpty()) throw ToolFailure("No hay nada que cambiar.")
				ToolOutcome.Proposal(AIAction.EditContent(requireNotNull(note.id), edits))
			},
		)

	private fun blocks(note: Note) = note.document.toBlockDocument().blocks.orEmpty()

	private fun Workspace.readableNote(id: Int?) =
		editableNote(id).also {
			if (NoteDocument.isUnreadable(it.content))
				throw ToolFailure("Esa nota no se puede leer ni modificar.")
		}

	private fun read(note: Note, from: Int): ToolOutcome {
		val blocks = blocks(note)
		var chars = 0
		var shown = 0
		var next = (from - 1).coerceAtMost(blocks.size)
		val page = buildJsonArray {
			while (next < blocks.size && shown < PAGE_BLOCKS) {
				val block = blocks[next]
				val text = describe(block)
				chars += text.length.coerceAtMost(MAX_BLOCK_CHARS)
				if (shown > 0 && chars > PAGE_CHARS) break
				shown++
				next++
				addJsonObject {
					put("n", next)
					put("tipo", block.type.name.lowercase())
					if (text.isNotEmpty()) put("texto", text.take(MAX_BLOCK_CHARS))
					if (text.length > MAX_BLOCK_CHARS) put("recortado", true)
					if (block.type == BlockType.CHECKLIST) put("hecho", block.checked)
					if (block.depth > 0) put("nivel", block.depth)
				}
			}
		}
		return ToolOutcome.Data(
			buildJsonObject {
				put("id", requireNotNull(note.id))
				put("titulo", note.title.take(Workspace.TITLE_CHARS))
				if (note.document.subtitle.isNotEmpty()) put("subtitulo", note.document.subtitle)
				put("total_bloques", blocks.size)
				put("bloques", page)
				if (next < blocks.size) put("siguiente", next + 1)
			},
			listOfNotNull(note.id),
		)
	}

	private fun describe(block: Block) =
		when (val content = block.content) {
			is BlockContent.Text -> content.text
			is BlockContent.Link -> "${content.title} ${content.url}".trim()
			is BlockContent.NoteReference -> content.title
			is BlockContent.Image,
			BlockContent.Divider -> ""
		}

	/** One validated change, or null when it would leave the block as it is. */
	private fun edit(args: ToolArgs, blocks: List<Block>): BlockEdit? {
		val op = BlockEdit.Op.valueOf(requireNotNull(args.text("op")).uppercase())
		val type = args.text("type")?.let { BlockType.valueOf(it.uppercase()) }
		val text = args.raw("text")
		val checked = args.flag("checked")
		val depth = args.int("level")
		fun block(number: Int) =
			blocks.getOrNull(number - 1) ?: throw ToolFailure("No existe el bloque $number.")
		val target =
			if (op == BlockEdit.Op.INSERT) null
			else block(args.int("block") ?: throw ToolFailure("Indica el número de bloque."))
		val position = args.int("after")
		val after = position?.takeIf { it > 0 }?.let(::block)
		return when (op) {
			BlockEdit.Op.DELETE -> BlockEdit(op, target)
			BlockEdit.Op.MOVE ->
				BlockEdit(op, target, after, atStart = position == 0, depth = depth)
					.takeUnless { after != null && after.id == target?.id }
			BlockEdit.Op.INSERT -> {
				if (type != BlockType.DIVIDER && text.isNullOrEmpty())
					throw ToolFailure("Falta el texto del bloque nuevo.")
				BlockEdit(
					op,
					after = after,
					atStart = position == 0,
					type = type,
					text = text,
					checked = checked,
					depth = depth,
				)
			}
			BlockEdit.Op.UPDATE -> {
				val block = requireNotNull(target)
				if ((text != null || type != null || checked != null) && !block.type.textual)
					throw ToolFailure("Ese bloque no tiene texto: solo se puede mover o eliminar.")
				if (type == BlockType.DIVIDER)
					throw ToolFailure("Un texto no se convierte en separador.")
				if (text != null && block.text.length > MAX_BLOCK_CHARS)
					throw ToolFailure("Ese bloque es demasiado largo para reescribirlo.")
				if (checked != null && (type ?: block.type) != BlockType.CHECKLIST)
					throw ToolFailure("Solo las casillas se marcan.")
				// Only what differs is kept, so the review names nothing that stays the same.
				val newType = type?.takeIf { it != block.type }
				val change =
					BlockEdit(
						op,
						block,
						type = newType,
						// Compared trimmed, so an unchanged text is not rewritten.
						text = text?.takeIf { it != block.text.trim() },
						checked = checked?.takeIf { newType != null || it != block.checked },
						depth = depth?.takeIf { it != block.depth },
					)
				change.takeUnless { it == BlockEdit(op, block) }
			}
		}
	}
}
