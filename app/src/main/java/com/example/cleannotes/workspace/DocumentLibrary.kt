package com.example.cleannotes.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.cleannotes.sync.SyncEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A message ready to be shown. */
class DocumentException(message: String) : IOException(message)

/** How the library talks to the web, so tests can answer in its place. */
internal interface DocumentServer {
	suspend fun request(route: String, method: String, body: String?): String?
	suspend fun download(id: String, target: File): Boolean
}

private class LinkedServer(private val context: Context) : DocumentServer {
	override suspend fun request(route: String, method: String, body: String?) =
		SyncEngine.linkedRequest(context, "/api/sync/documents/$route", method, body)

	override suspend fun download(id: String, target: File) = SyncEngine.downloadDocument(context, id, target)
}

/**
 * The web's document library. Its files live there: the phone keeps the ones it has opened in its
 * cache, so those also open without connection.
 */
@Singleton
class DocumentLibrary internal constructor(
	private val context: Context,
	private val store: WorkspaceStore,
	private val server: DocumentServer,
) {
	@Inject
	constructor(@ApplicationContext context: Context, store: WorkspaceStore) : this(context, store, LinkedServer(context))

	private suspend fun <T> connected(action: suspend () -> T?): T = try {
		action() ?: throw DocumentException("Vincula el móvil con la web en Ajustes.")
	} catch (e: CancellationException) {
		throw e
	} catch (e: DocumentException) {
		throw e
	} catch (e: SyncEngine.SyncHttpException) {
		throw DocumentException(
			when (e.status) {
				403, 405 -> "Actualiza la web para gestionar archivos desde el móvil."
				404 -> e.reason ?: "El archivo ya no está en la biblioteca."
				else -> e.reason ?: "La web no pudo completar la operación (${e.status})."
			}
		)
	} catch (e: IllegalArgumentException) {
		throw DocumentException(e.message ?: "La web ha enviado una respuesta que la app no entiende.")
	} catch (_: IOException) {
		throw DocumentException("Sin conexión con la web. Vuelve a intentarlo.")
	}

	private suspend fun put(id: String, vararg values: Pair<String, kotlinx.serialization.json.JsonElement>) {
		val answer = connected { server.request(id, "PUT", JsonObject(mapOf(*values)).toString()) }
		store.replaceDocument(connected { WorkspaceJson.decodeFromString<DocumentItem>(answer) })
	}

	suspend fun setFavorite(id: String, favorite: Boolean) = put(id, "favorite" to JsonPrimitive(favorite))

	suspend fun edit(id: String, name: String, tags: List<String>) = put(
		id,
		"name" to JsonPrimitive(name.clip(240)),
		"tags" to WorkspaceJson.encodeToJsonElement(ListSerializer(String.serializer()), tags),
	)

	suspend fun setPageCount(id: String, count: Int) = put(id, "pageCount" to JsonPrimitive(count))

	suspend fun delete(id: String) {
		connected { server.request(id, "DELETE", null) }
		store.removeDocument(id)
		withContext(Dispatchers.IO) { 
			listOf(directory(), File(context.cacheDir, DocumentThumbnails.FOLDER)).forEach { folder ->
				folder.listFiles { file -> file.name.startsWith(id) }?.forEach { it.delete() }
			}
		}
	}

	suspend fun saveReading(id: String, reading: DocumentReading) {
		connected { server.request("$id/reading", "PUT", WorkspaceJson.encodeToString(reading)) }
		store.state.value?.documents?.firstOrNull { it.id == id }
			?.let { store.replaceDocument(it.copy(reading = reading, lastOpenedAt = isoNow())) }
	}

	private fun readAnnotations(answer: String) =
		WorkspaceJson.decodeFromString<List<DocumentAnnotation>>(answer).sortedBy { it.page }

	suspend fun annotations(id: String): List<DocumentAnnotation> =
		connected { server.request("$id/annotations", "GET", null)?.let(::readAnnotations) }

	suspend fun saveAnnotation(id: String, annotation: DocumentAnnotation): List<DocumentAnnotation> =
		connected {
			server.request("$id/annotations/${annotation.id}", "PUT", WorkspaceJson.encodeToString(annotation))
				?.let(::readAnnotations)
		}

	suspend fun deleteAnnotation(id: String, annotation: String): List<DocumentAnnotation> =
		connected { server.request("$id/annotations/$annotation", "DELETE", null)?.let(::readAnnotations) }

	private fun directory() = File(context.cacheDir, "documents").apply { mkdirs() }

	private fun target(document: DocumentItem): File {
		require(document.id.matches(Regex("[a-f0-9-]{36}")))
		return File(directory(), "${document.id}.${document.extension.filter { it.isLetterOrDigit() }.ifEmpty { "bin" }}")
	}

	/** The file if it is already on the phone. */
	fun cached(document: DocumentItem): File? = target(document).takeIf { it.length() > 0 }

	/** The contents never change under one id, so a file that is already here is good. */
	suspend fun file(document: DocumentItem): File = withContext(Dispatchers.IO) {
		cached(document)?.let { return@withContext it }
		val target = target(document)
		val temporary = File.createTempFile("download-", null, directory())
		try {
			connected { server.download(document.id, temporary).takeIf { it } }
			if (!temporary.renameTo(target)) throw DocumentException("No se pudo guardar el archivo en el móvil.")
			target
		} finally {
			temporary.delete()
		}
	}

	private fun type(document: DocumentItem) =
		if (document.kind != DocumentKind.OTHER) document.mimeType
		else MimeTypeMap.getSingleton().getMimeTypeFromExtension(document.extension) ?: "application/octet-stream"

	private suspend fun shareable(document: DocumentItem): Uri =
		FileProvider.getUriForFile(context, "${context.packageName}.images", file(document), document.name)

	suspend fun openIntent(document: DocumentItem): Intent =
		Intent(Intent.ACTION_VIEW)
			.setDataAndType(shareable(document), type(document))
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

	suspend fun shareIntent(document: DocumentItem): Intent {
		val uri = shareable(document)
		return Intent(Intent.ACTION_SEND).setType(type(document)).putExtra(Intent.EXTRA_STREAM, uri)
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			.apply { clipData = android.content.ClipData.newRawUri(document.name, uri) }
	}

	/** Several files at once; one alone goes as itself. */
	suspend fun shareIntent(documents: List<DocumentItem>): Intent {
		documents.singleOrNull()?.let { return shareIntent(it) }
		val uris = documents.map { shareable(it) }
		val types = documents.map(::type).distinct()
		return Intent(Intent.ACTION_SEND_MULTIPLE)
			.setType(types.singleOrNull() ?: "*/*")
			.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			.apply {
				clipData = android.content.ClipData.newRawUri(null, uris.first()).apply {
					uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
				}
			}
	}

	suspend fun copyTo(document: DocumentItem, target: Uri) {
		val file = file(document)
		withContext(Dispatchers.IO) {
			try {
				val out = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException()
				out.use { output -> file.inputStream().use { it.copyTo(output) } }
			} catch (_: IOException) {
				throw DocumentException("No se pudo guardar el archivo.")
			}
		}
	}
}
