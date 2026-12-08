package com.example.cleannotes.presentation.ui.edit_note

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.data.attachments.NoteFiles
import com.example.cleannotes.data.links.LinkPreviews
import com.example.cleannotes.model.NoteFile
import com.example.cleannotes.model.WebPdfReference
import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.blocks.MarkKind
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
	onOpenPdf: (NoteFile) -> Unit,
	onRemove: (NoteFile) -> Unit,
) {
	val context = LocalContext.current
	val openError = stringResource(R.string.attachment_open_error)
	files.forEach { attachment ->
		key(attachment.name) {
			Surface(
				onClick = {
					if (attachment.isPdf) {
						onOpenPdf(attachment)
					} else if (!openAttachmentExternally(context, attachment)) {
						onError(openError)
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

internal fun openAttachmentExternally(context: Context, attachment: NoteFile): Boolean = try {
	val uri = NoteFiles.uri(context, attachment)
	val intent = Intent(Intent.ACTION_VIEW)
		.setDataAndType(uri, if (attachment.isPdf) "application/pdf" else attachment.mimeType)
		.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		.apply { clipData = ClipData.newRawUri(attachment.displayName, uri) }
	context.startActivity(Intent.createChooser(intent, context.getString(R.string.attachment_open)))
	true
} catch (_: Exception) {
	false
}

/** Only bare addresses need a preview. Links with their own UI already open in place. */
internal fun noteLinkPreviewUrls(title: String, subtitle: String, blocks: List<Block>): List<String> {
	val presented = mutableSetOf<String>()
	val text = buildString {
		appendLine(title)
		appendLine(subtitle)
		for (block in blocks) {
			(block.content as? BlockContent.Link)?.let { presented.add(it.url) }
			if (block.type == BlockType.CODE) continue

			var cursor = 0
			val links = block.marks.filter { it.kind == MarkKind.LINK }.sortedBy { it.start }
			for (link in links) {
				if (link.start < 0 || link.end > block.text.length || link.start >= link.end) continue
				presented.add(link.url)
				if (cursor < link.start) appendLine(block.text.substring(cursor, link.start))
				cursor = maxOf(cursor, link.end)
			}
			appendLine(block.text.substring(cursor))
		}
	}
	return LinkPreviews.urls(text, excluding = presented)
}

@Composable
internal fun NoteLinkPreviews(urls: List<String>, onError: (String) -> Unit) {
	urls.forEach { url -> key(url) { LinkCard(url, onError = onError) } }
}

@Composable
fun LinkCard(
	url: String,
	modifier: Modifier = Modifier,
	label: String = "",
	onError: (String) -> Unit,
	onClick: (() -> Unit)? = null,
) {
	val context = LocalContext.current
	val uriHandler = LocalUriHandler.current
	val linkedDocument = remember(url) { WebPdfReference.parse(url) != null }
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
				.clickable { onClick?.invoke() ?: open() }
				.padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(if (linkedDocument && label.endsWith(".pdf", ignoreCase = true)) MindIcons.PictureAsPdf else MindIcons.Link, null)
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				val title = if (linkedDocument && label.isBlank()) stringResource(R.string.web_pdf_link)
				else label.ifBlank { preview.title }.ifBlank { url }
				Text(
					title,
					style = MaterialTheme.typography.titleSmall,
					maxLines = 2,
				)
				if (preview.description.isNotBlank())
					Text(
						preview.description,
						style = MaterialTheme.typography.bodySmall,
						maxLines = 3,
					)
				val host = if (linkedDocument) stringResource(R.string.web_pdf_link) else preview.host.ifBlank { url }
				if (title != host)
					Text(host, style = MaterialTheme.typography.labelSmall, maxLines = 1)
			}
			if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
		}
	}
}
