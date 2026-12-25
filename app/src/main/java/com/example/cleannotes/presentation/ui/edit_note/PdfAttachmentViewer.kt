package com.example.cleannotes.presentation.ui.edit_note

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass.Initial
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.cleannotes.R
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.data.pdf.LocalPdf
import com.example.cleannotes.data.pdf.readLocalPdf
import com.example.cleannotes.data.pdf.readWebPdf
import com.example.cleannotes.model.NoteFile
import com.example.cleannotes.model.WebPdfReference
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.sync.WebPdfDownloadException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PdfAttachmentViewer(attachment: NoteFile, onClose: () -> Unit) {
	val context = LocalContext.current
	PdfViewer(
		key = attachment.name,
		title = attachment.displayName,
		onClose = onClose,
		openExternally = { openAttachmentExternally(context, attachment) },
	) { onOpen ->
		val file = withContext(Dispatchers.IO) { NoteFiles.file(context, attachment.name) }
		readLocalPdf(context.applicationContext, file, onOpen)
	}
}

@Composable
internal fun WebPdfViewer(reference: WebPdfReference, title: String, onClose: () -> Unit) {
	val context = LocalContext.current.applicationContext
	PdfViewer(
		key = reference.id to reference.page,
		title = title.ifBlank { stringResource(R.string.web_pdf_title) },
		onClose = onClose,
		initialPage = reference.page ?: 1,
	) { onOpen -> readWebPdf(context, reference, onOpen) }
}

@Composable
private fun PdfViewer(
	key: Any,
	title: String,
	onClose: () -> Unit,
	initialPage: Int = 1,
	openExternally: (() -> Boolean)? = null,
	readPdf: suspend ((LocalPdf) -> Unit) -> Unit,
) {
	var retry by remember(key) { mutableIntStateOf(0) }
	var pdf by remember(key, retry) { mutableStateOf<LocalPdf?>(null) }
	var errorMessage by remember(key, retry) { mutableStateOf<Int?>(null) }
	var externalError by remember(key) { mutableStateOf(false) }
	LaunchedEffect(key, retry) {
		try {
			readPdf { pdf = it }
		} catch (error: CancellationException) {
			throw error
		} catch (error: WebPdfDownloadException) {
			errorMessage = when (error.reason) {
				WebPdfDownloadException.Reason.NOT_LINKED -> R.string.web_pdf_not_linked
				WebPdfDownloadException.Reason.UNAVAILABLE -> R.string.web_pdf_unavailable
				WebPdfDownloadException.Reason.CONNECTION -> R.string.web_pdf_connection_error
			}
		} catch (_: Exception) {
			pdf = null
			errorMessage = R.string.pdf_open_error
		}
	}
	Dialog(
		onDismissRequest = onClose,
		properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
	) {
		Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
			Column(Modifier.fillMaxSize().safeDrawingPadding()) {
				ScreenTopBar(title, onClose) {
					if (openExternally != null) {
						IconButton(onClick = { externalError = !openExternally() }) {
							Icon(MindIcons.OpenInNew, stringResource(R.string.pdf_open_externally))
						}
					}
				}
				if (externalError) {
					Text(
						stringResource(R.string.attachment_open_error),
						Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
						color = MaterialTheme.colorScheme.error,
					)
				}
				val document = pdf
				val error = errorMessage
				when {
					document != null -> PdfPages(document, initialPage)
					error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
						Column(horizontalAlignment = Alignment.CenterHorizontally) {
							Text(stringResource(error), textAlign = TextAlign.Center)
							if (openExternally == null) {
								TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
							}
						}
					}
					else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
						val label = stringResource(R.string.pdf_loading)
						CircularProgressIndicator(Modifier.semantics { contentDescription = label })
					}
				}
			}
		}
	}
}

/** [onPage] hears the page in view; [overlay] draws over each page, in its own size. */
@Composable
internal fun PdfPages(
	pdf: LocalPdf,
	initialPage: Int,
	goTo: Int? = null,
	onWent: () -> Unit = {},
	onPage: (Int) -> Unit = {},
	overlay: @Composable BoxScope.(Int) -> Unit = {},
) {
	val pages = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(1, pdf.pageCount) - 1)
	val currentPage by remember {
		derivedStateOf {
			val layout = pages.layoutInfo
			val visible = layout.visibleItemsInfo.maxByOrNull { page ->
				minOf(page.offset + page.size, layout.viewportEndOffset) -
					maxOf(page.offset, layout.viewportStartOffset)
			}
			(visible?.index ?: pages.firstVisibleItemIndex) + 1
		}
	}
	val latestOnPage by rememberUpdatedState(onPage)
	LaunchedEffect(currentPage) { latestOnPage(currentPage) }
	LaunchedEffect(goTo) {
		if (goTo != null) {
			pages.scrollToItem(goTo.coerceIn(1, pdf.pageCount) - 1)
			onWent()
		}
	}
	val horizontal = rememberScrollState()
	val scope = rememberCoroutineScope()
	var zoom by rememberSaveable { mutableFloatStateOf(1f) }
	var jump by rememberSaveable { mutableStateOf(false) }
	Column {
		BoxWithConstraints(
			modifier = Modifier.weight(1f).fillMaxWidth()
				.background(MaterialTheme.colorScheme.surfaceContainerLow)
				.pointerInput(Unit) {
					awaitEachGesture {
						awaitFirstDown(requireUnconsumed = false, pass = Initial)
						var pinching = false
						do {
							// Claim two-finger zoom before the horizontal and vertical scroll handlers.
							val event = awaitPointerEvent(Initial)
							if (event.changes.count { it.pressed } > 1) {
								val scale = event.calculateZoom()
								zoom = (zoom * scale).coerceIn(1f, 3f)
								pinching = true
							}
							if (pinching) {
								event.changes.forEach { if (it.positionChanged()) it.consume() }
							}
						} while (event.changes.any { it.pressed })
					}
				},
			contentAlignment = Alignment.TopCenter,
		) {
			val fitWidth = (maxWidth - 16.dp).coerceIn(1.dp, 840.dp)
			val pageWidth = fitWidth * zoom
			val preferredPixels = with(LocalDensity.current) { (fitWidth * 2.5f).roundToPx() }
			val pageHeightLimit = maxOf(maxHeight, fitWidth) * 8f
			Box(Modifier.horizontalScroll(horizontal)) {
				LazyColumn(
					modifier = Modifier.padding(horizontal = 8.dp).width(pageWidth).fillMaxHeight(),
					state = pages,
					contentPadding = PaddingValues(vertical = 8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					items(pdf.pageCount) { index ->
						PdfPage(pdf, index, preferredPixels, pageWidth, pageHeightLimit, overlay)
					}
				}
			}
		}
		HorizontalDivider()
		Row(
			Modifier.fillMaxWidth().padding(horizontal = 8.dp),
			horizontalArrangement = Arrangement.SpaceBetween,
			verticalAlignment = Alignment.CenterVertically,
		) {
			TextButton(onClick = { jump = true }, modifier = Modifier.weight(1f, fill = false)) {
				Text(stringResource(R.string.pdf_page_count, currentPage, pdf.pageCount))
			}
			val percent = (zoom * 100).roundToInt()
			PdfZoomButton("−", stringResource(R.string.pdf_zoom_out), zoom > 1f) {
				zoom = (zoom / 1.25f).coerceAtLeast(1f)
			}
			PdfZoomButton(
				stringResource(R.string.pdf_zoom_level, percent),
				stringResource(R.string.pdf_reset_zoom, percent),
				enabled = zoom > 1f,
			) { zoom = 1f }
			PdfZoomButton("+", stringResource(R.string.pdf_zoom_in), zoom < 3f) {
				zoom = (zoom * 1.25f).coerceAtMost(3f)
			}
		}
	}
	if (jump) {
		PdfPagePicker(currentPage, pdf.pageCount, onClose = { jump = false }) { page ->
			jump = false
			scope.launch { pages.scrollToItem(page - 1) }
		}
	}
}

@Composable
private fun PdfPage(pdf: LocalPdf, index: Int, pixels: Int, width: Dp, heightLimit: Dp, overlay: @Composable BoxScope.(Int) -> Unit) {
	var bitmap by remember(pdf, index, pixels) { mutableStateOf<Bitmap?>(null) }
	var failed by remember(pdf, index, pixels) { mutableStateOf(false) }
	LaunchedEffect(pdf, index, pixels) {
		try {
			bitmap = pdf.renderPage(index, pixels)
			failed = bitmap == null
		} catch (error: CancellationException) {
			throw error
		} catch (_: Exception) {
			failed = true
		}
	}
	val image = bitmap
	val ratio = image?.let { it.width.toFloat() / it.height } ?: (1f / 1.414f)
	Box(
		Modifier.fillMaxWidth().height((width / ratio).coerceIn(64.dp, heightLimit.coerceAtLeast(64.dp))),
		contentAlignment = Alignment.Center,
	) {
		when {
			image != null -> {
				Image(
					bitmap = remember(image) { image.asImageBitmap() },
					contentDescription = stringResource(R.string.pdf_page_count, index + 1, pdf.pageCount),
					modifier = Modifier.fillMaxSize().background(Color.White),
				)
				overlay(index + 1)
			}
			failed -> Text(stringResource(R.string.pdf_page_error), Modifier.padding(12.dp))
			else -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
		}
	}
}

@Composable
private fun PdfZoomButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
	TextButton(
		modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
		onClick = onClick,
		enabled = enabled,
		contentPadding = PaddingValues(horizontal = 8.dp),
	) { Text(label) }
}

@Composable
private fun PdfPagePicker(current: Int, total: Int, onClose: () -> Unit, onConfirm: (Int) -> Unit) {
	var input by rememberSaveable { mutableStateOf(current.toString()) }
	val target = input.toIntOrNull()?.takeIf { it in 1..total }
	AlertDialog(
		onDismissRequest = onClose,
		title = { Text(stringResource(R.string.pdf_go_to_page)) },
		text = {
			OutlinedTextField(
				value = input,
				onValueChange = { input = it },
				label = { Text(stringResource(R.string.pdf_go_to_page_hint, total)) },
				keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
				singleLine = true,
			)
		},
		confirmButton = {
			TextButton(onClick = { target?.let(onConfirm) }, enabled = target != null) {
				Text(stringResource(R.string.pdf_go))
			}
		},
		dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
	)
}
