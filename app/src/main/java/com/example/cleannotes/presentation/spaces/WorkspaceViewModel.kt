package com.example.cleannotes.presentation.spaces

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.Note
import com.example.cleannotes.study.StudyNotebook
import com.example.cleannotes.study.StudyRepository
import com.example.cleannotes.sync.SyncEngine
import com.example.cleannotes.workspace.DocumentException
import com.example.cleannotes.workspace.DocumentItem
import com.example.cleannotes.workspace.DocumentLibrary
import com.example.cleannotes.workspace.DocumentReading
import com.example.cleannotes.workspace.DocumentThumbnails
import com.example.cleannotes.workspace.Sheet
import com.example.cleannotes.workspace.Workspace
import com.example.cleannotes.workspace.WorkspaceStore
import com.example.cleannotes.workspace.importSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SpacesState(
	val workspace: Workspace = Workspace(),
	val notebooks: List<StudyNotebook> = emptyList(),
	/** Every note, including those kept in a study notebook. */
	val notes: List<Note> = emptyList(),
	/** The web's id of each note on this phone. */
	val noteIds: Map<Int, Int> = emptyMap(),
	val loading: Boolean = true,
) {
	private val localIds by lazy(LazyThreadSafetyMode.PUBLICATION) { noteIds.entries.associate { (local, web) -> web to local } }
	private val notesById by lazy(LazyThreadSafetyMode.PUBLICATION) { notes.associateBy { it.id } }

	/** The note on this phone behind the web's id, if it is here. */
	fun note(webId: Int?): Note? = webId?.let(localIds::get)?.let(notesById::get)
}

@HiltViewModel
class WorkspaceViewModel @Inject constructor(
	@param:ApplicationContext private val context: Context,
	val store: WorkspaceStore,
	val library: DocumentLibrary,
	val thumbnails: DocumentThumbnails,
	notes: NoteRepository,
	study: StudyRepository,
) : ViewModel() {
	private val messageQueue = Channel<String>(Channel.BUFFERED)

	/** What went wrong or was done, each shown once. */
	val messages = messageQueue.receiveAsFlow()

	val state: StateFlow<SpacesState> =
		combine(store.state, study.observeNotebooks(), notes.observeNotes(), SyncEngine.phase) { workspace, notebooks, all, _ ->
			SpacesState(workspace ?: Workspace(), notebooks, all, SyncEngine.noteIdentities(context), workspace == null)
		}
			.flowOn(Dispatchers.Default)
			.catch { emit(SpacesState(loading = false)) }
			.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpacesState())

	fun say(message: String) {
		messageQueue.trySend(message)
	}

	/** Runs [action] and tells the user when it fails. */
	fun attempt(action: suspend () -> Unit) {
		viewModelScope.launch {
			try {
				action()
			} catch (e: CancellationException) {
				throw e
			} catch (e: DocumentException) {
				say(e.message.orEmpty())
			} catch (e: IllegalArgumentException) {
				say(e.message ?: "No se pudo completar la operación.")
			} catch (_: IOException) {
				say("No se pudo leer o guardar el archivo.")
			}
		}
	}

	fun import(uri: Uri, onDone: (String) -> Unit) = attempt {
		val sheet = withContext(Dispatchers.IO) {
			val resolver = context.contentResolver
			val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
				?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
			val bytes = resolver.openInputStream(uri)?.use { input ->
				val out = java.io.ByteArrayOutputStream()
				val buffer = ByteArray(32 * 1024)
				while (true) {
					val count = input.read(buffer)
					if (count < 0) break
					require(out.size() + count <= 8 * 1024 * 1024) { "El archivo supera el límite de 8 MB." }
					out.write(buffer, 0, count)
				}
				out.toByteArray()
			} ?: throw IOException()
			importSheet(name.substringBeforeLast('.'), decodeText(bytes))
		}
		onDone(store.addSheet(sheet))
	}

	fun export(text: suspend () -> String, target: Uri) = attempt {
		withContext(Dispatchers.IO) {
			val bytes = text().encodeToByteArray()
			(context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()).use { it.write(bytes) }
		}
		say("Hoja exportada.")
	}

	fun launch(intent: Intent) {
		if (!context.open(intent)) say("No hay ninguna app para este archivo.")
	}

	private var readingJob: Job? = null

	/** Saves the page once the reader settles on it, even if the document is closed right after. */
	fun reading(document: DocumentItem, page: Int) {
		readingJob?.cancel()
		readingJob = viewModelScope.launch {
			delay(1_200)
			val reading = store.state.value?.documents?.firstOrNull { it.id == document.id }?.reading
			if (reading?.page == page) return@launch
			try {
				library.saveReading(document.id, (reading ?: DocumentReading()).copy(page = page, position = 0.0))
			} catch (_: DocumentException) {
				// Without connection the web simply keeps the page it had.
			}
		}
	}
}

/** UTF-8, or the Windows encoding spreadsheets in Spanish still export. */
internal fun decodeText(bytes: ByteArray): String = try {
	Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
} catch (_: java.nio.charset.CharacterCodingException) {
	bytes.toString(charset("windows-1252"))
}

/** A copy that keeps the original's contents under a name that says what it is. */
internal fun Sheet.duplicate() = copy(name = name.take(112) + " (copia)")
