package com.example.cleannotes.presentation.ui.edit_note

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.data.links.LinkPreviews
import com.example.cleannotes.model.NoteFile
import com.example.cleannotes.presentation.ui.design.MindIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun rememberFileAttachments(media: EditorMedia, onFiles: (List<NoteFile>) -> Unit): () -> Unit {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val add by rememberUpdatedState(onFiles)
	val launcher =
		rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
			if (uris.isNotEmpty())
				scope.launch {
					media.importing = true
					try {
						add(uris.map { NoteFiles.import(context, it) })
					} catch (error: CancellationException) {
						throw error
					} catch (error: Exception) {
						media.error = error.message ?: "No se pudo adjuntar el archivo."
					} finally {
						media.importing = false
					}
				}
		}
	return { launcher.launch(arrayOf("*/*")) }
}

@Composable
fun NoteFileList(
	files: List<NoteFile>,
	enabled: Boolean,
	onError: (String) -> Unit,
	onRemove: (NoteFile) -> Unit,
) {
	val context = LocalContext.current
	files.forEach { attachment ->
		key(attachment.name) {
			Surface(
				onClick = {
					try {
						val uri = NoteFiles.uri(context, attachment)
						val intent =
							Intent(Intent.ACTION_VIEW)
								.setDataAndType(uri, attachment.mimeType)
								.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
								.apply {
									clipData =
										android.content.ClipData.newRawUri(
											attachment.displayName,
											uri,
										)
								}
						context.startActivity(Intent.createChooser(intent, "Abrir archivo"))
					} catch (_: Exception) {
						onError("No se pudo abrir el archivo. Instala una aplicación compatible.")
					}
				},
				shape = MaterialTheme.shapes.medium,
				color = MaterialTheme.colorScheme.surfaceContainer,
			) {
				Row(
					Modifier.fillMaxWidth().padding(start = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Icon(MindIcons.AttachFile, null)
					Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
						Text(attachment.displayName, style = MaterialTheme.typography.bodyMedium)
						Text(
							android.text.format.Formatter.formatShortFileSize(
								context,
								attachment.size,
							),
							style = MaterialTheme.typography.bodySmall,
						)
					}
					IconButton(enabled = enabled, onClick = { onRemove(attachment) }) {
						Icon(MindIcons.Close, "Quitar archivo ${attachment.displayName}")
					}
				}
			}
		}
	}
}

/** Previews of the addresses written in the note. Link blocks show their own card. */
@Composable
fun NoteLinkPreviews(source: String, onError: (String) -> Unit) {
	val urls = remember(source) { LinkPreviews.urls(source) }
	urls.forEach { url -> key(url) { LinkCard(url, onError = onError) } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LinkCard(
	url: String,
	modifier: Modifier = Modifier,
	label: String = "",
	onError: (String) -> Unit,
	onLongClick: (() -> Unit)? = null,
	onClick: (() -> Unit)? = null,
) {
	val context = LocalContext.current
	val uriHandler = LocalUriHandler.current
	var preview by remember(url) { mutableStateOf(LinkPreviews.fallback(url)) }
	var loading by remember(url) { mutableStateOf(url.startsWith("http", ignoreCase = true)) }
	LaunchedEffect(url) {
		if (loading) {
			delay(700)
			preview = LinkPreviews.load(context, url)
			loading = false
		}
	}
	fun open() {
		try {
			uriHandler.openUri(url)
		} catch (_: Exception) {
			onError("No hay una aplicación disponible para abrir el enlace.")
		}
	}
	Surface(
		modifier = modifier,
		shape = MaterialTheme.shapes.medium,
		color = MaterialTheme.colorScheme.surfaceContainer,
	) {
		Row(
			Modifier.fillMaxWidth()
				.combinedClickable(
					onClick = { onClick?.invoke() ?: open() },
					onLongClick = onLongClick,
					onLongClickLabel = "Acciones del bloque",
				)
				.padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(MindIcons.Link, null)
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text(
					label.ifBlank { preview.title }.ifBlank { url },
					style = MaterialTheme.typography.titleSmall,
					maxLines = 2,
				)
				if (preview.description.isNotBlank())
					Text(
						preview.description,
						style = MaterialTheme.typography.bodySmall,
						maxLines = 3,
					)
				val host = preview.host.ifBlank { url }
				if (label.ifBlank { preview.title } != host)
					Text(host, style = MaterialTheme.typography.labelSmall, maxLines = 1)
			}
			if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
		}
	}
}
