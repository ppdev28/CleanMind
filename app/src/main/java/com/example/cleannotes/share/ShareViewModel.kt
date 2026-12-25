package com.example.cleannotes.share

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.data.attachments.NoteImages
import com.example.cleannotes.data.repository.NoteRepository
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.NoteFile
import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.BlockOps
import com.example.cleannotes.model.blocks.imageBlock
import com.example.cleannotes.model.blocks.isOpenableUrl
import com.example.cleannotes.model.blocks.linkBlock
import com.example.cleannotes.model.blocks.textBlock
import com.example.cleannotes.model.blocks.toBlockDocument
import com.example.cleannotes.presentation.ui.edit_note.blocks.ClipboardBlocks
import com.example.cleannotes.sync.SyncEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SharedFile(val uri: Uri, val name: String, val isImage: Boolean)

data class ShareState(
	val subject: String = "",
	val text: String = "",
	val files: List<SharedFile> = emptyList(),
	/** Notes the content can be added to, latest first. */
	val notes: List<Note> = emptyList(),
	/** Whether the files can also go to Documentos on the web. */
	val linked: Boolean = false,
	/** What is being done, while the sheet waits. */
	val busy: String? = null,
	val error: String? = null,
)

/** Keeps what another app shared until the user decides where it goes. */
@HiltViewModel
class ShareViewModel @Inject constructor(
	@param:ApplicationContext private val context: Context,
	private val repository: NoteRepository,
) : ViewModel() {
	private val _state = MutableStateFlow<ShareState?>(null)
	/** Null while there is nothing to decide. */
	val state = _state.asStateFlow()
	private var content = SharedContent()
	private var job: Job? = null
	private var details: Job? = null

	fun receive(shared: SharedContent) {
		job?.cancel()
		content = shared
		_state.value = ShareState(shared.subject, shared.text.toString().trim(), linked = SyncEngine.configured(context))
		details?.cancel()
		details = viewModelScope.launch {
			val files = withContext(Dispatchers.IO) { shared.files.map(::describe) }
			_state.update { it?.copy(files = files) }
			val notes = repository.observeNotes().catch { emit(emptyList()) }.first()
			_state.update { state -> state?.copy(notes = notes.filter { it.id != null && !it.isReminder && !it.hasUnreadableDocument }) }
		}
	}

	fun dismiss() {
		job?.cancel()
		details?.cancel()
		content = SharedContent()
		_state.value = null
	}

	fun createNote(onSaved: (Int) -> Unit) = store(onSaved) { blocks, files ->
		val body = NoteDocument().toBlockDocument()
		val document = body.copy(blocks = BlockOps.normalize(blocks.ifEmpty { listOf(textBlock()) }), files = files)
		val images = document.imageCount
		val title = content.subject.take(200).ifBlank {
			val written = document.fallbackTitle()
			when {
				written != "Sin título" || images == 0 -> written
				images == 1 -> "Imagen compartida"
				else -> "$images imágenes compartidas"
			}
		}
		Note(null, title, document.encode(), System.currentTimeMillis())
	}

	fun addTo(noteId: Int, onSaved: (Int) -> Unit) = store(onSaved) { blocks, files ->
		// Read now, so nothing written since the list was shown is lost.
		val note = repository.getNote(noteId) ?: throw IllegalArgumentException("La nota ya no existe.")
		require(!NoteDocument.isUnreadable(note.content)) { "Esta versión de la app no puede cambiar esa nota." }
		val document = note.document.toBlockDocument()
		val before = document.blocks.orEmpty()
		val kept = if (before.lastOrNull()?.isBlank == true) before.dropLast(1) else before
		// In a note of its own the subject is the title; here it introduces what follows it.
		val subject = content.subject.takeIf { it.isNotBlank() && content.text.isNotBlank() && blocks.firstOrNull()?.text != it && link() == null }
		val added = listOfNotNull(subject?.let { textBlock(it) }) + blocks
		note.copy(
			content = document.copy(
				blocks = BlockOps.normalize((kept + added).ifEmpty { listOf(textBlock()) }),
				files = document.files + files,
			).encode(),
			timestamp = System.currentTimeMillis(),
		)
	}

	fun upload(onDone: (message: String) -> Unit) = work("Subiendo a Documentos…") {
		val result = SyncEngine.uploadDocuments(context, content.files)
		if (result.added + result.reused == 0) throw IllegalArgumentException(result.message)
		SyncEngine.request(context)
		dismiss()
		onDone(result.message)
	}

	private fun store(onSaved: (Int) -> Unit, build: suspend (List<Block>, List<NoteFile>) -> Note) = work("Guardando…") {
		val images = mutableListOf<String>()
		val files = mutableListOf<NoteFile>()
		var saved: Int? = null
		try {
			val blocks = textBlocks().toMutableList()
			for (uri in content.files) {
				val file = withContext(Dispatchers.IO) { describe(uri) }
				val image = if (!file.isImage) null else try {
					NoteImages.import(context, uri)
				} catch (e: CancellationException) {
					throw e
				} catch (_: Exception) {
					null
				}
				// A picture Android cannot decode is still worth keeping as a file.
				if (image != null) {
					images += image
					blocks += imageBlock(image)
				} else files += try {
					NoteFiles.import(context, uri)
				} catch (e: CancellationException) {
					throw e
				} catch (e: IllegalArgumentException) {
					throw IllegalArgumentException("«${file.name}»: ${e.message}")
				} catch (_: Exception) {
					throw IllegalArgumentException("No se pudo leer «${file.name}». Vuelve a compartirlo.")
				}
			}
			val note = build(blocks, files)
			saved = withContext(NonCancellable) { repository.saveNote(note).also { saved = it } }
		} finally {
			// Copies of a note that was never stored would stay forever.
			if (saved == null) withContext(NonCancellable + Dispatchers.IO) {
				images.forEach { NoteImages.file(context, it).delete() }
				files.forEach { NoteFiles.file(context, it.name).delete() }
			}
		}
		dismiss()
		saved?.let(onSaved)
	}

	private fun link() = content.text.toString().trim().takeIf(::isOpenableUrl)

	private fun textBlocks(): List<Block> {
		link()?.let { return listOf(linkBlock(it, content.subject)) }
		return if (content.text.isBlank()) emptyList() else ClipboardBlocks.fragment(content.text)
	}

	private fun work(label: String, action: suspend () -> Unit) {
		if (_state.value == null || _state.value?.busy != null) return
		job?.cancel()
		_state.update { it?.copy(busy = label, error = null) }
		job = viewModelScope.launch {
			try {
				action()
			} catch (e: CancellationException) {
				throw e
			} catch (e: IllegalArgumentException) {
				_state.update { it?.copy(busy = null, error = e.message) }
			} catch (_: Exception) {
				_state.update { it?.copy(busy = null, error = "No se pudo guardar. Vuelve a intentarlo.") }
			}
		}
	}

	private fun describe(uri: Uri): SharedFile {
		val resolver = context.contentResolver
		val name = runCatching {
			resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
				?.use { if (it.moveToFirst()) it.getString(0) else null }
		}.getOrNull()
		val type = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
		return SharedFile(uri, name?.takeIf { it.isNotBlank() } ?: "Archivo", type.startsWith("image/"))
	}
}
