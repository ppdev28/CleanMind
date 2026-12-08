package com.example.cleannotes.data.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import com.example.cleannotes.data.attachments.NoteFiles
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class LocalPdf(private val document: IPdfDocument, val pageCount: Int) {
	private val renderLock = Mutex()

	suspend fun renderPage(index: Int, width: Int): Bitmap? = renderLock.withLock {
		withContext(Dispatchers.IO) { document.renderPage(index, width) }
	}
}

/** Keeps the service bound only while the reader is open, including its page renders. */
internal suspend fun readLocalPdf(context: Context, name: String, onOpen: (LocalPdf) -> Unit) {
	val connected = CompletableDeferred<IPdfRenderService?>()
	val disconnected = CompletableDeferred<Unit>()
	val connection = object : ServiceConnection {
		override fun onServiceConnected(name: ComponentName, binder: IBinder) {
			connected.complete(IPdfRenderService.Stub.asInterface(binder))
		}

		override fun onServiceDisconnected(name: ComponentName) {
			connected.complete(null)
			disconnected.complete(Unit)
		}

		override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
		override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
	}
	var document: IPdfDocument? = null
	var bindingRequested = false
	try {
		val bound = context.bindService(
			Intent(context, PdfRenderService::class.java), connection, Context.BIND_AUTO_CREATE,
		)
		bindingRequested = true
		if (!bound) throw IOException("Cannot bind PDF service")
		val service = withTimeoutOrNull(10_000) { connected.await() }
			?: throw IOException("PDF service unavailable")
		val pdf = withContext(Dispatchers.IO) {
			val file = NoteFiles.file(context, name)
			val opened = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use(service::open)
				?: throw IOException("Invalid PDF")
			document = opened
			val count = opened.pageCount
			if (count < 1) throw IOException("Empty PDF")
			LocalPdf(opened, count)
		}
		onOpen(pdf)
		disconnected.await()
		throw IOException("PDF service disconnected")
	} finally {
		try {
			withContext(Dispatchers.IO + NonCancellable) { document?.close() }
		} catch (_: RemoteException) {
			// Its process already released the document.
		} finally {
			if (bindingRequested) context.unbindService(connection)
		}
	}
}
