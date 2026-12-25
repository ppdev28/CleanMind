package com.example.cleannotes.presentation.spaces

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.TextView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.cleannotes.data.pdf.LocalPdf
import com.example.cleannotes.data.pdf.readLocalPdf
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.ui.edit_note.PdfPages
import com.example.cleannotes.text.MarkdownRendering
import com.example.cleannotes.workspace.*
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the reader needs from the library, so it can be shown with files at hand. */
internal interface DocumentReader {
	suspend fun file(document: DocumentItem): File
	suspend fun annotations(id: String): List<DocumentAnnotation> = emptyList()
	suspend fun saveAnnotation(id: String, annotation: DocumentAnnotation): List<DocumentAnnotation> = listOf(annotation)
	suspend fun deleteAnnotation(id: String, annotation: String): List<DocumentAnnotation> = emptyList()
	fun openExternally(document: DocumentItem) {}
	fun onPage(document: DocumentItem, page: Int) {}
	fun onPageCount(document: DocumentItem, count: Int) {}
}

private sealed interface Loaded {
	data object Waiting : Loaded
	class Failed(val message: String) : Loaded
	class Ready(val file: File) : Loaded
}

@Composable
internal fun DocumentViewerScreen(document: DocumentItem, reader: DocumentReader, actions: SpaceActions, onBack: () -> Unit) {
	var retry by remember { mutableIntStateOf(0) }
	val loaded by produceState<Loaded>(Loaded.Waiting, document.id, retry) {
		value = Loaded.Waiting
		value = try {
			Loaded.Ready(reader.file(document))
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Loaded.Failed((e as? DocumentException)?.message ?: "No se pudo abrir el documento.")
		}
	}
	var annotations by remember { mutableStateOf<List<DocumentAnnotation>?>(null) }
	var notes by rememberSaveable { mutableStateOf(false) }
	var page by rememberSaveable { mutableIntStateOf(document.reading?.page ?: 1) }
	var goTo by remember { mutableStateOf<Int?>(null) }
	val isPdf = document.kind == DocumentKind.PDF
	LaunchedEffect(document.id, retry) {
		if (isPdf) annotations = try {
			reader.annotations(document.id)
		} catch (_: DocumentException) {
			null
		}
	}
	Scaffold(
		containerColor = MaterialTheme.colorScheme.surface,
		contentWindowInsets = WindowInsets.safeDrawing,
		topBar = {
			ScreenTopBar(document.name, onBack) {
				if (isPdf) DesignIconButton(MindIcons.Bookmark, "Marcadores y notas de lectura") { notes = true }
				DocumentMenu(document, actions, onDeleted = onBack) { close ->
					MenuItem(if (document.favorite) "Quitar de favoritos" else "Marcar como favorito",
						if (document.favorite) MindIcons.StarFilled else MindIcons.Star) { close(); actions.favorite(document) }
					MenuItem("Abrir con otra app", MindIcons.OpenInNew) { close(); reader.openExternally(document) }
				}
			}
		},
	) { padding ->
		Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
			when (val state = loaded) {
				Loaded.Waiting -> CircularProgressIndicator(Modifier.semantics { contentDescription = "Descargando ${document.name}" })
				is Loaded.Failed -> Notice(state.message, "Reintentar") { retry++ }
				is Loaded.Ready -> when (document.kind) {
					DocumentKind.PDF -> PdfDocument(
						state.file, page, goTo, { goTo = null },
						onPage = { page = it; reader.onPage(document, it) },
						onCount = { if (document.pageCount != it) reader.onPageCount(document, it) },
						annotations.orEmpty(),
					) { reader.openExternally(document) }
					DocumentKind.IMAGE -> ImageDocument(state.file, document.name) { reader.openExternally(document) }
					DocumentKind.TEXT -> TextDocument(state.file, document.mimeType == "text/markdown")
					DocumentKind.OTHER -> Notice("La app no puede mostrar este tipo de archivo.", "Abrir con otra app") { reader.openExternally(document) }
				}
			}
		}
	}
	if (notes) ReadingNotes(document, page, annotations, reader, { annotations = it }, { notes = false }) { notes = false; goTo = it }
}

@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit) {
	Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
		Text(text, textAlign = TextAlign.Center)
		FilledTonalButton(onAction) { Text(action) }
	}
}

@Composable
private fun Opening() = CircularProgressIndicator(Modifier.semantics { contentDescription = "Abriendo el documento" })

@Composable
private fun PdfDocument(
	file: File, initialPage: Int, goTo: Int?, onWent: () -> Unit, onPage: (Int) -> Unit, onCount: (Int) -> Unit,
	annotations: List<DocumentAnnotation>, onExternal: () -> Unit,
) {
	val context = LocalContext.current.applicationContext
	var pdf by remember(file) { mutableStateOf<LocalPdf?>(null) }
	var failed by remember(file) { mutableStateOf(false) }
	val first = remember(file) { initialPage }
	LaunchedEffect(file) {
		try {
			readLocalPdf(context, file) { pdf = it; onCount(it.pageCount) }
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			pdf = null
			failed = true
		}
	}
	val byPage = remember(annotations) { annotations.groupBy { it.page } }
	val opened = pdf
	when {
		opened != null -> PdfPages(opened, first, goTo, onWent, onPage) { page ->
			byPage[page]?.let { marks ->
				Canvas(Modifier.matchParentSize()) {
					for (mark in marks) for (area in mark.rectangles) drawRect(
						mark.tint(), Offset((area.x * size.width).toFloat(), (area.y * size.height).toFloat()),
						Size((area.width * size.width).toFloat(), (area.height * size.height).toFloat()),
					)
				}
			}
		}
		failed -> Notice("No se pudo abrir este PDF. Puede estar dañado o protegido con contraseña.", "Abrir con otra app", onExternal)
		else -> Opening()
	}
}

/** The same translucent inks as the web's reader. */
private fun DocumentAnnotation.tint() = when (color) {
	"blue" -> Color(0x8080B3DB)
	"green" -> Color(0x808BC7A0)
	"rose" -> Color(0x80E5A0B4)
	else -> Color(0x80E9C34E)
}

@Composable
private fun ImageDocument(file: File, name: String, onExternal: () -> Unit) {
	var failed by remember(file) { mutableStateOf(false) }
	val bitmap by produceState<Bitmap?>(null, file) {
		value = withContext(Dispatchers.IO) {
			runCatching {
				val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
				BitmapFactory.decodeFile(file.path, bounds)
				var sample = 1
				while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3000) sample *= 2
				BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
			}.getOrNull()
		}
		failed = value == null
	}
	var zoom by remember { mutableFloatStateOf(1f) }
	var pan by remember { mutableStateOf(Offset.Zero) }
	val gestures = rememberTransformableState { change, move, _ ->
		zoom = (zoom * change).coerceIn(1f, 6f)
		pan = if (zoom == 1f) Offset.Zero else pan + move
	}
	val image = bitmap
	if (failed) Notice("No se pudo mostrar esta imagen.", "Abrir con otra app", onExternal)
	else if (image == null) Opening()
	else Box(Modifier.fillMaxSize().clipToBounds().transformable(gestures)) {
		Image(remember(image) { image.asImageBitmap() }, name, Modifier.fillMaxSize().graphicsLayer {
			val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
			pan = Offset(pan.x.coerceIn(-limit.x, limit.x), pan.y.coerceIn(-limit.y, limit.y))
			scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
		})
	}
}

private const val TextLimit = 400_000

@Composable
private fun TextDocument(file: File, markdown: Boolean) {
	val color = MaterialTheme.colorScheme.onSurface.toArgb()
	val text by produceState<CharSequence?>(null, file) {
		value = withContext(Dispatchers.IO) {
			val source = decodeText(file.readBytes())
			val shown = source.take(TextLimit)
			val body = if (markdown) runCatching { MarkdownRendering.render(shown, 12) }.getOrDefault(shown) else shown
			if (source.length <= TextLimit) body
			else android.text.SpannableStringBuilder(body).append("\n\n… El archivo sigue. Ábrelo con otra app para verlo entero.")
		}
	}
	val shown = text
	if (shown == null) Opening()
	else Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
		AndroidView({ TextView(it).apply { setTextIsSelectable(true); textSize = 16f; setLineSpacing(0f, 1.35f) } }, Modifier.fillMaxWidth()) {
			it.setTextColor(color)
			if (it.text.toString() != shown.toString()) it.text = shown
		}
	}
}

private val typeLabels = mapOf(
	"text" to "Comentario", "highlight" to "Resaltado", "page" to "Nota de página", "note" to "Nota vinculada", "bookmark" to "Marcador",
)

/** Bookmarks, page notes and what was highlighted on the web, in page order. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadingNotes(
	document: DocumentItem, page: Int, annotations: List<DocumentAnnotation>?, reader: DocumentReader,
	onChange: (List<DocumentAnnotation>) -> Unit, onDismiss: () -> Unit, onGo: (Int) -> Unit,
) {
	val scope = rememberCoroutineScope()
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	var writing by remember { mutableStateOf<DocumentAnnotation?>(null) }
	fun run(action: suspend () -> List<DocumentAnnotation>) {
		busy = true
		error = null
		scope.launch {
			try {
				onChange(action())
				writing = null
			} catch (e: DocumentException) {
				error = e.message
			} finally {
				busy = false
			}
		}
	}
	val all = annotations.orEmpty()
	val bookmark = all.firstOrNull { it.type == "bookmark" && it.page == page }
	AppBottomSheet(onDismiss) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("Notas de lectura", style = MaterialTheme.typography.titleLarge)
			val draft = writing
			if (draft != null) {
				OutlinedTextField(draft.comment, { writing = draft.copy(comment = it.clip(12_000)) }, Modifier.fillMaxWidth(),
					label = { Text("Nota en la página ${draft.page}") }, minLines = 3, maxLines = 10, enabled = !busy,
					keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
				ActionRow {
					PillAction("Guardar", MindIcons.Check, { run { reader.saveAnnotation(document.id, draft) } },
						enabled = !busy && (draft.comment.isNotBlank() || draft.rectangles.isNotEmpty()), primary = true, busy = busy)
					PillAction("Cancelar", MindIcons.Close, { writing = null }, enabled = !busy)
				}
			}
			else ActionRow {
				PillAction("Nota en pág. $page", MindIcons.EditNote, { writing = DocumentAnnotation(newId(), "page", page) },
					enabled = !busy && annotations != null, primary = true)
				PillAction(
					if (bookmark == null) "Marcar" else "Desmarcar", MindIcons.Bookmark,
					{
						run {
							if (bookmark == null) reader.saveAnnotation(document.id, DocumentAnnotation(newId(), "bookmark", page))
							else reader.deleteAnnotation(document.id, bookmark.id)
						}
					},
					enabled = !busy && annotations != null,
					description = if (bookmark == null) "Poner un marcador en la página $page" else "Quitar el marcador de la página $page",
				)
			}
			error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
			DesignGroup {
				if (all.isEmpty()) GroupEmpty(if (annotations == null) "Sin conexión con la web no se pueden ver ni añadir notas." else "Aún no hay marcadores ni notas.")
				all.forEachIndexed { index, item ->
					if (index > 0) GroupDivider()
					SpaceRow(
						item.comment.ifBlank { item.selectedText }.ifBlank { typeLabels[item.type] ?: "Nota" }.replace(Regex("\\s+"), " "),
						"${typeLabels[item.type] ?: "Nota"} · pág. ${item.page}",
						onClick = { onGo(item.page) },
						leading = {
							SpaceIcon(Space.DOCUMENTS, icon = when (item.type) {
								"bookmark" -> MindIcons.Bookmark
								"highlight" -> MindIcons.Highlight
								else -> MindIcons.EditNote
							})
						},
						trailing = {
							SpaceMenu("Acciones de la nota de la página ${item.page}", !busy) { close ->
								MenuItem("Editar comentario", MindIcons.EditNote) { close(); writing = item }
								MenuItem("Eliminar", MindIcons.Delete) { close(); run { reader.deleteAnnotation(document.id, item.id) } }
							}
						},
					)
				}
			}
		}
	}
}
