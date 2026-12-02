package com.example.cleannotes.mindunload

import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.domain.AISettingsRepository
import com.example.cleannotes.ai.services.AIClock
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.model.CheckItem
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.ReminderConfig
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.model.isTask
import com.example.cleannotes.model.normalizedTags
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Applies only a batch explicitly accepted by the user. Each retry uses the same operation id. */
class ApplyMindUnload @Inject constructor(
	private val repository: NoteRepositoryImpl,
	private val settingsRepository: AISettingsRepository,
	private val clock: AIClock,
) {
	suspend fun original(draft: UnloadDraft) {
		require(draft.text.isNotBlank())
		val document = NoteDocument(blocks = draft.text.split('\n').map { textBlock(it) })
		save("${draft.id}:original", document.fallbackTitle(), document)
	}

	suspend fun item(draft: UnloadDraft, item: UnloadItem) {
		val operation = "${draft.id}:${requireNotNull(draft.review).id}:${item.id}"
		val linkOnly = item.disposition == UnloadDisposition.LINK
		if (repository.resumeUnloadWrite(operation, linkOnly) != null) return
		val settings = settingsRepository.settings.first()
		if (item.disposition == UnloadDisposition.CREATE) {
			checkPermission(if (item.type.isTask) settings.allowTasks else settings.allowNotes)
			val text = itemDetails(item, stepsAsText = true)
			val document = if (item.type.isTask) {
				val at = item.dueDate?.let(AIDates::parseDateTime)?.takeIf { it > clock.now() }
				NoteDocument(
					text = text, tags = normalizedTags(item.tags),
					reminder = at?.let { ReminderConfig(it, text) },
				)
			} else {
				NoteDocument(blocks = itemBlocks(item), tags = normalizedTags(item.tags))
			}
			save(operation, item.title, document, item.type.isTask)
			return
		}

		val existing = target(item, settings)
		if (linkOnly) {
			repository.saveUnloadNote(operation, existing, existing, linkOnly = true)
		} else {
			val document = existing.document
			val headingAndDetails = listOf(item.title, itemDetails(item, stepsAsText = existing.isReminder))
				.filter { it.isNotBlank() }.joinToString("\n\n")
			val appended = document.appendText(headingAndDetails)
				.copy(tags = normalizedTags(document.tags + item.tags))
			val updated = if (existing.isReminder || item.subtasks.isEmpty()) appended
				else appended.appendChecklist(item.subtasks.map { CheckItem(UUID.randomUUID().toString(), it) })
			repository.saveUnloadNote(
				operation, existing.copy(content = updated.encode(), timestamp = clock.now()), existing,
			)
		}
	}

	suspend fun grouped(draft: UnloadDraft, items: List<UnloadItem>, includeOriginal: Boolean) {
		require(items.isNotEmpty())
		val review = requireNotNull(draft.review)
		val key = items.map { it.id }.sorted().joinToString(",")
		val operation = "${draft.id}:${review.id}:group:$key"
		if (repository.resumeUnloadWrite(operation) != null) return
		val settings = settingsRepository.settings.first()
		checkPermission(settings.allowNotes)
		val references = items.filter { it.disposition != UnloadDisposition.CREATE }.associate {
			it.id to target(it, settings)
		}
		val blocks = buildList {
			items.groupBy { it.type }.forEach { (type, group) ->
				add(textBlock(type.label, BlockType.HEADING2))
				group.forEach { item ->
					val reference = references[item.id]
					if (reference == null || item.disposition == UnloadDisposition.APPEND) {
						add(textBlock(item.title, if (type.isTask) BlockType.CHECKLIST else BlockType.BULLET))
						addAll(itemBlocks(item, depth = 1))
					}
					if (reference != null) {
						add(referenceBlock(requireNotNull(reference.id), reference.creationTimestamp(), reference.title))
					}
				}
			}
			if (includeOriginal) {
				add(dividerBlock())
				val fold = textBlock("Texto original", BlockType.TOGGLE)
				add(fold.copy(properties = fold.properties.copy(collapsed = true)))
				draft.text.split('\n').forEach { add(textBlock(it, depth = 1)) }
			}
		}
		save(
			operation, "Mind Unload — ${AIDates.day(clock.now())}",
			NoteDocument(blocks = blocks, tags = normalizedTags(items.flatMap { it.tags })),
		)
	}

	private suspend fun target(item: UnloadItem, settings: AISettings): Note {
		val relation = item.target ?: error("No target")
		val current = repository.getNote(relation.id) ?: error("Target missing")
		checkPermission(if (current.isReminder) settings.allowTasks else settings.allowNotes)
		check(current.creationTimestamp() == relation.createdAt && current.isTask == relation.isTask)
		check(current.title.take(120) == relation.title)
		return current
	}

	private suspend fun save(operation: String, title: String, document: NoteDocument, task: Boolean = false) {
		repository.saveUnloadNote(
			operation, Note(title = title, content = document.encode(), timestamp = clock.now(), isReminder = task),
		)
	}

	private fun checkPermission(allowed: Boolean) {
		if (!allowed) throw AIException(AIErrorKind.PERMISSION_REQUIRED)
	}

	private fun itemBlocks(item: UnloadItem, depth: Int = 0): List<Block> = buildList {
		itemDetails(item).takeIf { it.isNotBlank() }?.lines()?.forEach { add(textBlock(it, depth = depth)) }
		item.subtasks.forEach { add(textBlock(it, BlockType.CHECKLIST, depth = depth)) }
	}

	private fun itemDetails(item: UnloadItem, stepsAsText: Boolean = false) = buildList {
		if (item.description.isNotBlank()) add(item.description)
		item.dueDate?.let { add("Fecha: $it") }
		item.dependency?.let { add("Depende de: $it") }
		item.priority?.let { add("Prioridad sugerida: ${it.label}") }
		item.durationMinutes?.let { add("Duración estimada: $it min") }
		if (stepsAsText) item.subtasks.forEach { add("• $it") }
	}.joinToString("\n")
}
