package com.example.cleannotes.presentation.ui.edit_note

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.example.cleannotes.data.attachments.NoteImages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Image imports in progress and their problems. UI only: the document keeps the file names. */
@Stable
class EditorMedia {
	var importing by mutableStateOf(false)
	var error by mutableStateOf<String?>(null)
	var chooseImage: () -> Unit = {}
	var takePhoto: () -> Unit = {}
	var importImage: (Uri) -> Unit = {}

	/** Imports every image on the clipboard. False when there is none. */
	fun pasteImages(context: Context, clip: ClipData? = null): Boolean {
		val content =
			clip
				?: context.getSystemService(ClipboardManager::class.java)?.primaryClip
				?: return false
		var consumed = false
		for (index in 0 until content.itemCount) {
			val uri = content.getItemAt(index).uri ?: continue
			if (
				runCatching { context.contentResolver.getType(uri)?.startsWith("image/") == true }
					.getOrDefault(false)
			) {
				importImage(uri)
				consumed = true
			}
		}
		return consumed
	}
}

@Composable
fun rememberEditorMedia(onImage: (String) -> Unit): EditorMedia {
	val media = remember { EditorMedia() }
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val currentImage by rememberUpdatedState(onImage)
	var cameraName by rememberSaveable { mutableStateOf<String?>(null) }
	val add: (Uri) -> Unit = { uri ->
		scope.launch {
			media.importing = true
			try {
				currentImage(NoteImages.import(context, uri))
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				media.error = "No se pudo añadir la imagen. Prueba con otra foto."
			} finally {
				media.importing = false
			}
		}
	}
	val gallery =
		rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
			uri?.let(add)
		}
	val camera =
		rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
			cameraName?.let { name ->
				if (success) {
					scope.launch {
						media.importing = true
						try {
							val uri =
								androidx.core.content.FileProvider.getUriForFile(
									context,
									"${context.packageName}.images",
									NoteImages.file(context, name),
								)
							currentImage(NoteImages.import(context, uri))
						} catch (e: CancellationException) {
							throw e
						} catch (_: Exception) {
							media.error = "No se pudo procesar la foto."
						} finally {
							NoteImages.file(context, name).delete()
							media.importing = false
						}
					}
				} else NoteImages.file(context, name).delete()
			}
			cameraName = null
		}
	SideEffect {
		media.importImage = add
		media.chooseImage = { gallery.launch("image/*") }
		media.takePhoto = {
			try {
				val (name, uri) = NoteImages.cameraFile(context)
				cameraName = name
				camera.launch(uri)
			} catch (_: Exception) {
				cameraName?.let { NoteImages.file(context, it).delete() }
				cameraName = null
				media.error = "No hay una cámara disponible."
			}
		}
	}
	return media
}
