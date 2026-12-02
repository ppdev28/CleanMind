package com.example.cleannotes.mindunload

import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.prompts.MindUnloadPrompt
import com.example.cleannotes.ai.services.AIClock
import com.example.cleannotes.ai.services.AIService
import com.example.cleannotes.ai.tools.JsonSchema
import com.example.cleannotes.ai.tools.ToolArgs
import com.example.cleannotes.ai.tools.titleKey
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.model.isTask
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

class AnalyzeMindUnloadUseCase @Inject constructor(
	private val ai: AIService,
	private val repository: NoteRepository,
	private val clock: AIClock,
) {
	suspend operator fun invoke(text: String, shareContext: Boolean = false): UnloadReview =
		withContext(Dispatchers.Default) {
			if (text.isBlank()) throw AIException(AIErrorKind.EMPTY_INPUT)
			if (text.length > MAX_ANALYSIS_CHARS) throw AIException(AIErrorKind.CONTENT_TOO_LONG)

			val now = clock.now()
			var candidates = emptyList<Note>()
			var shared = emptyList<Note>()
			val answer = ai.requestStructured(MindUnloadPrompt.text, schema) { settings ->
				candidates = authorizedNotes(settings)
				if (shareContext) shared = relevant(text, candidates)
				buildJsonObject {
					put("original", text)
					put("today", AIDates.day(now))
					if (shared.isNotEmpty()) putJsonArray("related_metadata") {
						shared.forEach { note ->
							addJsonObject {
								put("id", requireNotNull(note.id))
								put("title", note.title.take(120))
								put("type", if (note.isTask) "task" else "note")
								put("tags", JsonArray(note.document.tags.take(8).map(::JsonPrimitive)))
							}
						}
					}
				}.toString()
			}
			validateAnswer(answer, text, now, candidates, shared)
		}

	private suspend fun authorizedNotes(settings: AISettings): List<Note> {
		if (!settings.allowNotes && !settings.allowTasks) return emptyList()
		return repository.observeNotes().first().filter {
			it.id != null && if (it.isReminder) settings.allowTasks else settings.allowNotes
		}
	}

	private fun relevant(text: String, notes: List<Note>): List<Note> {
		val sourceWords = words(text)
		return notes.asSequence().map { note ->
			note to words(note.title).count { it in sourceWords }
		}.filter { it.second > 0 }.sortedByDescending { it.second }.take(8).map { it.first }.toList()
	}

	companion object {
		const val MAX_ANALYSIS_CHARS = 32_000
		private const val MAX_ITEMS = 30
		private const val MAX_RESPONSE_CHARS = 96_000
		private val idPattern = Regex("[A-Za-z0-9_-]{1,32}")
		private val wordPattern = Regex("[\\p{L}\\p{N}]{4,}")

		internal val schema = JsonSchema.obj(
			"summary" to JsonSchema.string("Resumen breve opcional.", 360),
			"items" to JsonSchema.array(
				"Elementos independientes.",
				JsonSchema.obj(
					"id" to JsonSchema.string("Id breve y único.", 32),
					"type" to JsonSchema.string("Categoría.", options = UnloadType.entries.map { it.wireName }),
					"title" to JsonSchema.string("Título.", 120),
					"description" to JsonSchema.string("Detalles explícitos.", 1_000),
					"sourceExcerpt" to JsonSchema.string("Fragmento literal del original.", 1_200),
					"suggestedTags" to JsonSchema.array("Etiquetas existentes.", JsonSchema.string("Etiqueta.", 30), 8),
					"suggestedPriority" to JsonSchema.string("Sugerencia.", options = UnloadPriority.entries.map { it.wireName }),
					"suggestedDurationMinutes" to JsonSchema.integer("Minutos sugeridos.", 1, 1_440),
					"dateEvidence" to JsonSchema.string("Fecha u hora literal en el fragmento.", 120),
					"subtasks" to JsonSchema.array("Pasos sugeridos.", JsonSchema.string("Paso.", 180), 12),
					"relatedEntityIds" to JsonSchema.array("Id de los metadatos.", JsonSchema.integer("Id.", 1), 5),
					"dependency" to JsonSchema.string("Dependencia literal del fragmento.", 240),
					"requiresClarification" to JsonSchema.boolean("Faltan datos."),
					required = listOf("id", "type", "title", "sourceExcerpt"),
				),
				MAX_ITEMS,
			),
			"suggestedFirstStep" to JsonSchema.obj(
				"action" to JsonSchema.string("Primer paso opcional.", 180),
				"reason" to JsonSchema.string("Motivo breve.", 220),
				required = listOf("action", "reason"),
			),
			required = listOf("items"),
		)

		internal fun validateAnswer(
			answer: String,
			original: String,
			now: Long,
			candidates: List<Note>,
			shared: List<Note>,
		): UnloadReview {
			if (answer.length > MAX_RESPONSE_CHARS) invalid()
			val json = try {
				Json.parseToJsonElement(answer) as? JsonObject ?: invalid()
			} catch (_: IllegalArgumentException) {
				invalid()
			}
			if (JsonSchema.validate(schema, json) != null) invalid()
			val sharedById = shared.associateBy { it.id }
			val tags = candidates.flatMap { it.document.tags }.distinctBy { it.lowercase() }
			val sharedTags = shared.flatMap { it.document.tags }.associateBy { it.lowercase() }
			val ids = mutableSetOf<String>()
			val items = ToolArgs(json).objects("items").map { item ->
				val modelId = item.text("id") ?: invalid()
				if (!idPattern.matches(modelId) || !ids.add(modelId)) invalid()
				val type = UnloadType.entries.first { it.wireName == item.text("type") }
				val title = item.text("title")?.takeUnless { '\n' in it } ?: invalid()
				val excerpt = item.text("sourceExcerpt")?.takeIf { original.contains(it) } ?: invalid()
				val evidence = item.text("dateEvidence")
				val groundedEvidence = evidence?.takeIf { excerpt.contains(it) }
				val date = groundedEvidence?.let { MindUnloadDates.fromExcerpt(it, now) }
					?.takeIf { it == MindUnloadDates.fromExcerpt(excerpt, now) }
				val titleWords = words(title)
				val duplicates = candidates.asSequence()
					.filter { note ->
						note.isTask == type.isTask && (titleKey(note.title) == titleKey(title) ||
							titleWords.size >= 2 && words(note.title) == titleWords)
					}.take(5).toList()
				val related = item.texts("relatedEntityIds").map {
					sharedById[it.toIntOrNull()] ?: invalid()
				}
				val matchingNotes = (duplicates + related).distinctBy { it.id }.take(5)
				UnloadItem(
					UUID.randomUUID().toString(), type, title, item.text("description").orEmpty(), excerpt,
					tags = item.texts("suggestedTags").mapNotNull { sharedTags[it.lowercase()] }.distinct(),
					subtasks = item.texts("subtasks").distinctBy { titleKey(it) },
					priority = UnloadPriority.entries.firstOrNull { it.wireName == item.text("suggestedPriority") },
					durationMinutes = item.int("suggestedDurationMinutes"),
					dueDate = date,
					dateEvidence = groundedEvidence,
					dependency = item.text("dependency")?.takeIf { excerpt.contains(it) },
					requiresClarification = item.flag("requiresClarification") == true ||
						(evidence != null && date == null) ||
						(type == UnloadType.REMINDER && date?.contains('T') != true),
					relations = matchingNotes.map {
						UnloadRelation(requireNotNull(it.id), it.title.take(120), it.creationTimestamp(), it.isTask, it in duplicates)
					},
					selected = duplicates.isEmpty(),
				)
			}.distinctBy { it.type to titleKey(it.title) }
			val first = (json["suggestedFirstStep"] as? JsonObject)?.let(::ToolArgs)
			val firstStep = first?.text("action")?.let { action ->
				first.text("reason")?.let { reason -> UnloadFirstStep(action, reason) }
			}
			return UnloadReview(
				UUID.randomUUID().toString(), ToolArgs(json).text("summary"), items,
				firstStep.takeIf { items.isNotEmpty() }, tags.take(40),
			)
		}

		private fun words(text: String) = wordPattern.findAll(text.lowercase()).map { it.value }.toSet()

		private fun invalid(): Nothing = throw AIException(AIErrorKind.INVALID_OUTPUT)
	}
}
