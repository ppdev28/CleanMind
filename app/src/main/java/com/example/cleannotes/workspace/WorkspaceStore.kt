package com.example.cleannotes.workspace

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal val WorkspaceJson = Json {
	ignoreUnknownKeys = true
	encodeDefaults = true
	explicitNulls = false
	coerceInputValues = true
}

/**
 * Boards, sheets and the document index, in memory and in one file. Edits show at once and are
 * written in the background; everything but the documents themselves works without connection.
 */
@Singleton
class WorkspaceStore internal constructor(private val file: File, private val scope: CoroutineScope) {
	@Inject
	constructor(@ApplicationContext context: Context) :
		this(File(context.filesDir, "workspace.json"), CoroutineScope(SupervisorJob() + Dispatchers.IO))

	private val current = MutableStateFlow<Workspace?>(null)
	private val pending = Channel<Unit>(Channel.CONFLATED)
	private val writing = Mutex()
	/** What the file holds, only read and set while [writing]. */
	private var written: Workspace? = null
	private val localEdits = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

	/** Null while the file is being read. */
	val state: StateFlow<Workspace?> = current.asStateFlow()

	/** Changes made on this device, which are worth sending soon. */
	val edits: Flow<Unit> = localEdits

	private val _writeFailed = MutableStateFlow(false)
	val writeFailed: StateFlow<Boolean> = _writeFailed.asStateFlow()

	init {
		scope.launch {
			current.value = load()
			for (request in pending) runCatching { save() }.also { _writeFailed.value = it.isFailure }
		}
	}

	suspend fun ready(): Workspace = current.filterNotNull().first()

	private fun load(): Workspace {
		val text = try {
			AtomicFile(file).openRead().use { it.readBytes().decodeToString() }
		} catch (_: FileNotFoundException) {
			return Workspace()
		}
		return runCatching { WorkspaceJson.decodeFromString<Workspace>(text) }.getOrElse {
			// Never overwrite what could not be read: it may be all there is of an unsent board.
			file.copyTo(File(file.parentFile, "workspace-${System.currentTimeMillis()}.damaged"), overwrite = true)
			Workspace()
		}
	}

	private suspend fun save() = withContext(Dispatchers.IO) {
		writing.withLock {
			val workspace = current.value ?: return@withLock
			if (workspace === written) return@withLock
			val bytes = WorkspaceJson.encodeToString(workspace).encodeToByteArray()
			val target = AtomicFile(file)
			val out = target.startWrite()
			try {
				out.write(bytes)
				target.finishWrite(out)
				written = workspace
			} catch (e: Exception) {
				target.failWrite(out)
				throw e
			}
		}
	}

	/** Writes what is in memory now, so sync never relies on a revision that is not on disk. */
	suspend fun flush() = save()

	internal fun change(transform: (Workspace) -> Workspace): Boolean {
		while (true) {
			val before = current.value ?: return false
			val after = transform(before)
			if (after == before) return false
			if (current.compareAndSet(before, after)) break
		}
		pending.trySend(Unit)
		return true
	}

	private fun edit(transform: (Workspace) -> Workspace) {
		if (change(transform)) localEdits.tryEmit(Unit)
	}

	private fun <T> List<Tracked<T>>.edited(id: String, transform: (T) -> T): List<Tracked<T>> = map {
		if (it.id != id || it.deleted) it
		else transform(it.value).let { value -> if (value == it.value) it else it.copy(value = value, updatedAt = isoNow()) }
	}

	private fun <T> List<Tracked<T>>.removed(id: String): List<Tracked<T>> =
		map { if (it.id == id) it.copy(deleted = true) else it }

	private fun <T> created(id: String, value: T) = isoNow().let { Tracked(id, value, createdAt = it, updatedAt = it) }

	fun addProject(project: Project): String = newId().also { id -> edit { it.copy(projects = it.projects + created(id, project)) } }

	fun updateProject(id: String, transform: (Project) -> Project) = edit { it.copy(projects = it.projects.edited(id, transform)) }

	fun deleteProject(id: String) = edit { it.copy(projects = it.projects.removed(id)) }

	fun addSheet(sheet: Sheet): String = newId().also { id -> edit { it.copy(sheets = it.sheets + created(id, sheet)) } }

	fun updateSheet(id: String, transform: (Sheet) -> Sheet) = edit { it.copy(sheets = it.sheets.edited(id, transform)) }

	fun deleteSheet(id: String) = edit { it.copy(sheets = it.sheets.removed(id)) }

	/** Undoes a deletion the web has not heard of yet. */
	fun restore(id: String) = edit { state ->
		state.copy(
			projects = state.projects.map { if (it.id == id) it.copy(deleted = false) else it },
			sheets = state.sheets.map { if (it.id == id) it.copy(deleted = false) else it },
		)
	}

	fun replaceDocument(document: DocumentItem) {
		change { state -> state.copy(documents = state.documents.map { if (it.id == document.id) document else it }) }
	}

	fun removeDocument(id: String) {
		change { state -> state.copy(documents = state.documents.filterNot { it.id == id }) }
	}

	/** After pairing or unpairing: boards and sheets stay, the web's documents are no longer ours to list. */
	suspend fun serverChanged() {
		ready()
		change { it.copy(etag = null, documents = emptyList()) }
	}
}
