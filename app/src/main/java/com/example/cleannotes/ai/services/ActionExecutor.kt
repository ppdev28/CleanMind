package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.tools.titleKey
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.*
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ActionException(message: String) : Exception(message)

/**
 * The only path from a proposal to storage, called after the user confirms. It checks permissions and
 * the current state again, writes through the app's repository and applies each proposal at most once.
 */
@Singleton
class ActionExecutor
@Inject
constructor(
	private val repository: NoteRepository,
	private val settingsRepository: AISettingsRepository,
	private val applied: AppliedActions,
	private val clock: AIClock,
) {
	private val mutex = Mutex()
	private val results = mutableMapOf<String, Int>()

	/** Returns the id of the written note. Throws [ActionException] with a message for the user. */
	suspend fun execute(proposal: ActionProposal): Int =
		mutex.withLock {
			results[proposal.id]?.let {
				return@withLock it
			}
			// A started write finishes and is recorded even if the screen goes away.
			withContext(NonCancellable) {
				val id =
					try {
						apply(proposal.action)
					} catch (error: ActionException) {
						throw error
					} catch (error: CancellationException) {
						throw error
					} catch (_: Exception) {
						throw ActionException("No se pudo guardar el cambio. Vuelve a intentarlo.")
					}
				results[proposal.id] = id
				applied.add(proposal.action)
				id
			}
		}

	private suspend fun apply(action: AIAction): Int {
		val settings = settingsRepository.settings.first()
		if (!settings.enabled) reject("La IA está desactivada.")
		val now = clock.now()
		return when (action) {
			is AIAction.CreateNote -> {
				allow(settings.allowNotes)
				val title = title(action.title)
				val folder = action.folder?.let { folderId(it) }
				val document =
					NoteDocument(
						text = action.text.trim(),
						checklist = checkItems(action.checklist),
					)
				repository.saveNote(Note(null, title, document.encode(), now, false, folder))
			}
			is AIAction.CreateTask -> {
				allow(settings.allowTasks)
				val reminder =
					action.dueAt?.let {
						checkFuture(it)
						ReminderConfig(it, action.details.trim(), repeatUnit = action.repeat)
					}
				val document = NoteDocument(text = action.details.trim(), reminder = reminder)
				repository.saveNote(
					Note(null, title(action.title), document.encode(), now, true)
				)
			}
			is AIAction.UpdateNote -> {
				val note = editableNote(action.targetId, settings)
				val document = note.document
				val appended =
					action.appendText?.trim()?.takeIf { it.isNotEmpty() }
				save(
					note.copy(
						title = action.title?.let(::title) ?: note.title,
						timestamp = now,
					),
					document.copy(
						subtitle = action.subtitle?.trim() ?: document.subtitle,
						// Existing characters are untouched, so formatting offsets stay valid.
						text = appended?.let { append(document.text, it) } ?: document.text,
					),
				)
			}
			is AIAction.UpdateTask -> {
				val task = task(action.targetId, settings)
				allow(settings.allowTasks)
				val document = task.document
				action.dueAt?.let { checkFuture(it) }
				val reminder =
					when {
						action.clearDue -> null
						action.dueAt != null ->
							document.reminder?.copy(at = action.dueAt)
								?: ReminderConfig(action.dueAt, document.text)
						else -> document.reminder
					}
				// Removing the date from a plain note would silently drop it from the task list,
				// which is what the user confirmed.
				save(
					task.copy(
						title = action.title?.let(::title) ?: task.title,
						timestamp = now,
					),
					document.copy(
						reminder = reminder,
						reminderCompleted =
							if (action.dueAt != null || action.clearDue) false
							else document.reminderCompleted,
					),
				)
			}
			is AIAction.CompleteTask -> {
				val task = task(action.targetId, settings)
				allow(settings.allowTasks)
				if (task.document.reminderCompleted) action.targetId
				else save(task, task.document.completeReminder(now))
			}
			is AIAction.AddSubtasks -> {
				val note = editableNote(action.targetId, settings)
				val existing = note.document.checklist
				val known = existing.map { titleKey(it.text) }.toSet()
				val added = checkItems(action.steps.filter { titleKey(it) !in known })
				if (added.isEmpty()) action.targetId
				else
					save(
						note.copy(timestamp = now),
						note.document.copy(checklist = existing + added),
					)
			}
			is AIAction.MoveToFolder -> {
				editableNote(action.targetId, settings)
				repository.moveNote(action.targetId, action.folder?.let { folderId(it) })
				action.targetId
			}
			is AIAction.SetPinned -> {
				val note = editableNote(action.targetId, settings)
				save(note, note.document.copy(pinned = action.pinned))
			}
		}
	}

	private suspend fun save(note: Note, document: NoteDocument) =
		repository.saveNote(note.copy(content = document.encode()))

	private suspend fun existing(id: Int, settings: AISettings): Note {
		val note = repository.getNote(id) ?: reject("El elemento ya no existe.")
		allow(if (note.isReminder) settings.allowTasks else settings.allowNotes)
		return note
	}

	private suspend fun editableNote(id: Int, settings: AISettings) =
		existing(id, settings).also { if (it.isReminder) reject("El elemento ya no es una nota.") }

	private suspend fun task(id: Int, settings: AISettings) =
		existing(id, settings).also { if (!it.isTask) reject("El elemento ya no es una tarea.") }

	private suspend fun folderId(name: String): Int {
		val normalized =
			runCatching { normalizedFolderName(name) }
				.getOrElse { reject("El nombre de carpeta admite de 1 a 40 caracteres.") }
		val key = folderNameKey(normalized)
		return repository.observeFolders().first().firstOrNull { folderNameKey(it.name) == key }?.id
			?: repository.createFolder(normalized)
	}

	private fun title(value: String) =
		value.trim().take(200).ifEmpty { reject("El título no puede estar vacío.") }

	private fun checkItems(steps: List<String>) =
		steps
			.map { it.trim() }
			.filter { it.isNotEmpty() }
			.map { CheckItem(UUID.randomUUID().toString(), it) }

	private fun append(text: String, addition: String) =
		when {
			text.isBlank() -> text + addition
			text.endsWith("\n\n") -> text + addition
			text.endsWith("\n") -> "$text\n$addition"
			else -> "$text\n\n$addition"
		}

	private fun checkFuture(at: Long) {
		if (at <= clock.now()) reject("La fecha ya ha pasado. Edítala antes de confirmar.")
	}

	private fun allow(granted: Boolean) {
		if (!granted) reject("Falta el permiso en los ajustes de IA.")
	}

	private fun reject(message: String): Nothing = throw ActionException(message)
}
