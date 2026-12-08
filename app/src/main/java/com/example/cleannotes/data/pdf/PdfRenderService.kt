package com.example.cleannotes.data.pdf

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Untrusted PDFs are parsed here. The service receives only a read-only file descriptor. */
class PdfRenderService : Service() {
	private val binder = object : IPdfRenderService.Stub() {
		override fun open(file: ParcelFileDescriptor): IPdfDocument? {
			val renderer = try {
				PdfRenderer(file)
			} catch (_: Exception) {
				file.close()
				return null
			}
			return PdfDocument(renderer)
		}
	}

	override fun onBind(intent: Intent) = binder
}

private class PdfDocument(private val renderer: PdfRenderer) : IPdfDocument.Stub() {
	private val count = renderer.pageCount
	private var closed = false

	override fun getPageCount(): Int = count

	@Synchronized
	override fun renderPage(index: Int, preferredWidth: Int): Bitmap? {
		if (closed || index !in 0 until count || preferredWidth <= 0) return null
		return try {
			renderer.openPage(index).use { page ->
				val width = page.width.coerceAtLeast(1)
				val height = page.height.coerceAtLeast(1)
				val pixelScale = sqrt(2_500_000.0 / (width.toDouble() * height))
				val scale = min(
					min(preferredWidth.toDouble() / width, 2560.0 / maxOf(width, height)),
					pixelScale,
				)
				val bitmap = createBitmap(
					(width * scale).roundToInt().coerceAtLeast(1),
					(height * scale).roundToInt().coerceAtLeast(1),
					Bitmap.Config.ARGB_8888,
				)
				bitmap.eraseColor(Color.WHITE)
				val matrix = Matrix().apply { setScale(scale.toFloat(), scale.toFloat()) }
				page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
				bitmap
			}
		} catch (_: Exception) {
			null
		}
	}

	@Synchronized
	override fun close() {
		if (closed) return
		closed = true
		renderer.close()
	}
}
