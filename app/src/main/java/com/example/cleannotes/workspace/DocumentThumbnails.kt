package com.example.cleannotes.workspace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.example.cleannotes.data.attachments.decodeUpright
import com.example.cleannotes.data.pdf.renderFirstPage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Small pictures of the files: the image itself or the first page of a PDF. The contents never
 * change under one id, so each is made once and kept in the cache of the phone.
 */
@Singleton
class DocumentThumbnails internal constructor(
	private val context: Context,
	private val library: DocumentLibrary,
	private val pdfPage: suspend (File) -> Bitmap?,
) {
	@Inject
	constructor(@ApplicationContext context: Context, library: DocumentLibrary) :
		this(context, library, { renderFirstPage(context, it, SIDE) })

	private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
		override fun sizeOf(key: String, value: Bitmap) = value.byteCount
	}
	/** Files that opened but have nothing to show, so they are not tried on every scroll. */
	private val blank: MutableSet<String> = ConcurrentHashMap.newKeySet()
	private val permits = Semaphore(2)
	@Volatile private var offlineUntil = 0L

	/** The one at hand, without waiting. */
	fun loaded(document: DocumentItem): Bitmap? = memory.get(document.id)

	/** Null when the file has no picture, is too large to fetch only for this, or cannot be reached now. */
	suspend fun load(document: DocumentItem): Bitmap? {
		loaded(document)?.let { return it }
		if (document.kind != DocumentKind.PDF && document.kind != DocumentKind.IMAGE || document.id in blank) return null
		return permits.withPermit { loaded(document) ?: withContext(Dispatchers.IO) { make(document) } }
			?.also { memory.put(document.id, it) }
	}

	private suspend fun make(document: DocumentItem): Bitmap? {
		val target = File(File(context.cacheDir, FOLDER).apply { mkdirs() }, "${document.id}.jpg")
		if (target.exists()) BitmapFactory.decodeFile(target.path)?.let { return it }
		val file = library.cached(document) ?: run {
			if (document.size > MAX_DOWNLOAD || System.currentTimeMillis() < offlineUntil) return null
			try {
				library.file(document)
			} catch (_: DocumentException) {
				// Without connection every file would wait for its own time-out.
				offlineUntil = System.currentTimeMillis() + PAUSE
				return null
			}
		}
		val picture = try {
			if (document.kind == DocumentKind.PDF) pdfPage(file) else decodeUpright(file, SIDE * 2)
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			null
		}
		if (picture == null) {
			blank += document.id
			return null
		}
		val small = picture.reduced()
		val temporary = File.createTempFile("thumbnail-", null, target.parentFile)
		try {
			temporary.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 82, it) }
			temporary.renameTo(target)
		} catch (_: java.io.IOException) {
			// A full phone only means making it again next time.
		} finally {
			temporary.delete()
		}
		return small
	}

	private fun Bitmap.reduced(): Bitmap {
		val scale = SIDE.toFloat() / max(width, height)
		return if (scale >= 1f) this
		else Bitmap.createScaledBitmap(this, (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1), true)
	}

	companion object {
		internal const val FOLDER = "thumbnails"
		private const val SIDE = 480
		private const val MAX_DOWNLOAD = 8L * 1024 * 1024
		private const val PAUSE = 30_000L
	}
}
