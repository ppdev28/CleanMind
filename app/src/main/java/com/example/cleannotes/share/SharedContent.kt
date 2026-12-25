package com.example.cleannotes.share

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.IntentCompat
import com.example.cleannotes.MainActivity

/** What another app sent, before anything is stored. */
data class SharedContent(val subject: String = "", val text: CharSequence = "", val files: List<Uri> = emptyList()) {
	val isEmpty get() = subject.isBlank() && text.isBlank() && files.isEmpty()

	/** An intent for the app's own window, the same one its launcher icon opens. */
	fun forward(context: Context): Intent =
		Intent(Intent.ACTION_MAIN)
			.addCategory(Intent.CATEGORY_LAUNCHER)
			.setClass(context, MainActivity::class.java)
			.addFlags(
				Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
					Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION
			)
			.putExtra(SUBJECT, subject)
			.putExtra(TEXT, text)
			.putParcelableArrayListExtra(FILES, ArrayList(files))
			.apply {
				// The permission to read the files travels with the clip.
				if (files.isNotEmpty())
					clipData = ClipData.newRawUri(null, files.first()).apply {
						files.drop(1).forEach { addItem(ClipData.Item(it)) }
					}
			}

	companion object {
		private const val SUBJECT = "shared.subject"
		private const val TEXT = "shared.text"
		private const val FILES = "shared.files"

		/** From a share sheet or from the menu of a text selection. */
		fun received(intent: Intent): SharedContent? {
			val content = when (intent.action) {
				Intent.ACTION_PROCESS_TEXT ->
					SharedContent(text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: "")
				Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
					val streams =
						if (intent.action == Intent.ACTION_SEND)
							listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
						else IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
					SharedContent(
						(intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TITLE))
							?.toString().orEmpty().replace(Regex("\\s+"), " ").trim(),
						intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
							?: intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)?.joinToString("\n") ?: "",
						// A path could point anywhere, also inside this app: only providers hand over files.
						streams.filterNotNull().filter { it.scheme == "content" }.distinct(),
					)
				}
				else -> return null
			}
			return content.takeUnless { it.isEmpty }
		}

		fun forwarded(intent: Intent): SharedContent? =
			if (!intent.hasExtra(TEXT)) null
			else SharedContent(
				intent.getStringExtra(SUBJECT).orEmpty(),
				intent.getCharSequenceExtra(TEXT) ?: "",
				IntentCompat.getParcelableArrayListExtra(intent, FILES, Uri::class.java).orEmpty(),
			).takeUnless { it.isEmpty }
	}
}

/**
 * Where other apps deliver. It only passes the content on, so that it opens in the app's own window
 * and behind its lock, instead of in a second copy inside the app that shared it.
 */
class ShareActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val content = SharedContent.received(intent)
		if (content == null) Toast.makeText(this, "No hay nada que guardar en Clean Mind.", Toast.LENGTH_LONG).show()
		else startActivity(content.forward(this))
		finish()
	}
}
