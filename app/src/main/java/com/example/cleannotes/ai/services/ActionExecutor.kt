package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.tools.fingerprint
import com.example.cleannotes.ai.tools.titleKey
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.*
import com.example.cleannotes.model.blocks.applyEdits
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
	private val results = mutableMapOf<String, Int?>()

	/**
	 * Returns the id of the note or task that can now be opened, or null when there is none, as after
	 * a deletion. Throws [ActionException] with a message for the user.
	 */
	suspend fun execute(proposal: ActionProposal): Int? =
		mutex.withLock {
			if (proposal.id in results) return@withLock results[proposal.id]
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

	private suspend fun apply(action: AIAction): Int? {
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
						tags = normalizedTags(action.tags),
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
				val renamed =
					document.copy(
						subtitle = action.subtitle?.trim() ?: document.subtitle,
						tags = action.tags?.let(::normalizedTags) ?: document.tags,
						icon = action.icon?.trim() ?: document.icon,
					)
				save(
					note.copy(
						title = action.title?.let(::title) ?: note.title,
						timestamp = now,
					),
					appended?.let(renamed::appendText) ?: renamed,
				)
			}
			is AIAction.UpdateTask -> {
				val item = existing(action.targetId, settings)
				allow(settings.allowTasks)
				if (!item.isTask && action.dueAt == null) reject("El elemento ya no es una tarea.")
				if (action.details != null && !item.isReminder)
					reject("El elemento ya no es un recordatorio.")
				val document = item.document
				action.dueAt?.let { checkFuture(it) }
				val details = action.details?.trim()
				var reminder =
					when {
						action.clearDue -> null
						action.dueAt != null ->
							document.reminder?.copy(at = action.dueAt)
								?: ReminderConfig(action.dueAt, document.bodyText)
						else -> document.reminder
					}
				if (action.repeat != null)
					reminder =
						reminder?.copy(repeatUnit = action.repeat, interval = 1)
							?: reject("La repetición necesita una fecha.")
				if (details != null) reminder = reminder?.copy(message = details)
				// Removing the date from a plain note would silently drop it from the task list,
				// which is what the user confirmed.
				save(
					item.copy(
						title = action.title?.let(::title) ?: item.title,
						timestamp = now,
					),
					document.copy(
						text = details ?: document.text,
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
				when {
					task.document.reminderCompleted != action.reopen -> action.targetId
					action.reopen -> save(task, task.document.copy(reminderCompleted = false))
					else -> save(task, task.document.completeReminder(now))
				}
			}
			is AIAction.AddSubtasks -> {
				val note = editableNote(action.targetId, settings)
				val known = note.document.checklistTexts.map { titleKey(it) }.toSet()
				val added = checkItems(action.steps.filter { titleKey(it) !in known })
				if (added.isEmpty()) action.targetId
				else save(note.copy(timestamp = now), note.document.appendChecklist(added))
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
			is AIAction.EditContent -> {
				val note = editableNote(action.targetId, settings)
				readable(note)
				val edited =
					note.document.applyEdits(action.edits)
						?: reject("La nota ha cambiado desde la propuesta. Vuelve a pedirlo.")
				save(note.copy(timestamp = now), edited)
			}
			is AIAction.DeleteItem -> {
				val item = existing(action.targetId, settings)
				if (item.fingerprint() != action.fingerprint)
					reject("Ha cambiado desde la propuesta. Revísalo y vuelve a pedirlo.")
				repository.deleteNotes(setOf(action.targetId))
				null
			}
			is AIAction.CreateFolder -> {
				allow(settings.allowNotes)
				folderId(action.name)
				null
			}
			is AIAction.RenameFolder -> {
				allow(settings.allowNotes)
				val folder = folder(action.folder)
				val name = folderName(action.newName)
				val taken =
					repository.observeFolders().first().any {
						it.id != folder.id && folderNameKey(it.name) == folderNameKey(name)
					}
				if (taken) reject("Ya existe una carpeta con ese nombre.")
				repository.renameFolder(folder.id, name)
				null
			}
			is AIAction.DeleteFolder -> {
				allow(settings.allowNotes)
				repository.deleteFolder(folder(action.folder).id)
				null
			}
			is AIAction.RenameTag -> {
				allow(settings.allowNotes)
				action.noteIds.forEach { id ->
					val note = repository.getNote(id)?.takeUnless { it.isReminder } ?: return@forEach
					val tags = note.document.tags
					val changed =
						normalizedTags(
							tags.mapNotNull {
								if (it.equals(action.tag, ignoreCase = true)) action.newName else it
							}
						)
					if (changed != tags) save(note, note.document.copy(tags = changed))
				}
				null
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

	/** A document this version cannot read is never rewritten. */
	private fun readable(note: Note) {
		if (NoteDocument.isUnreadable(note.content)) reject("Esta nota no se puede modificar.")
	}

	private suspend fun folder(name: String): NoteFolder {
		val key = folderNameKey(folderName(name))
		return repository.observeFolders().first().firstOrNull { folderNameKey(it.name) == key }
			?: reject("La carpeta ya no existe.")
	}

	private fun folderName(name: String) =
		runCatching { normalizedFolderName(name) }
			.getOrElse { reject("El nombre de carpeta admite de 1 a 40 caracteres.") }

	private suspend fun folderId(name: String): Int {
		val normalized = folderName(name)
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

	private fun checkFuture(at: Long) {
		if (at <= clock.now()) reject("La fecha ya ha pasado. Edítala antes de confirmar.")
	}

	private fun allow(granted: Boolean) {
		if (!granted) reject("Falta el permiso en los ajustes de IA.")
	}

	private fun reject(message: String): Nothing = throw ActionException(message)
}
