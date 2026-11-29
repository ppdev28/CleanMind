package com.example.cleannotes.presentation.ui.edit_note.blocks

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Spanned
import com.example.cleannotes.model.blocks.*

/** Blocks travel through the system clipboard as Markdown text with an HTML alternative. */
object ClipboardBlocks {
	/** Null when the clipboard holds no text to turn into blocks. */
	fun read(clip: ClipData, plain: Boolean): List<Block>? {
		if (clip.itemCount == 0) return null
		val item = clip.getItemAt(0)
		if (!plain)
			item.htmlText?.let { html ->
				HtmlBlocks.parse(html).takeIf { it.isNotEmpty() }?.let { return it }
			}
		val text = item.text ?: return null
		return if (plain) lines(text.toString()) else fragment(text)
	}

	/** Formatting copied inside Android wins; otherwise recognised Markdown, otherwise lines. */
	fun fragment(text: CharSequence): List<Block> {
		val value = text.toString()
		if (text is Spanned) {
			val marks = MarkSpans.fromPlatform(text)
			if (marks.isNotEmpty()) return lines(value, marks)
		}
		if (MarkdownBlocks.looksLikeMarkdown(value))
			MarkdownBlocks.parse(value).takeIf { it.isNotEmpty() }?.let { return it }
		return lines(value)
	}

	/** One paragraph per line, with the characters exactly as written. */
	private fun lines(
		value: String,
		marks: List<com.example.cleannotes.model.TextMark> = emptyList(),
	): List<Block> {
		var from = 0
		return value.removeSuffix("\n").split('\n').map { line ->
			val clean = line.removeSuffix("\r")
			textBlock(clean, marks = Marks.slice(marks, from, from + clean.length)).also {
				from += line.length + 1
			}
		}
	}

	fun write(context: Context, blocks: List<Block>) {
		context
			.getSystemService(ClipboardManager::class.java)
			?.setPrimaryClip(
				ClipData.newHtmlText(
					"Clean Mind",
					BlockText.markdown(blocks),
					BlockText.html(blocks),
				)
			)
	}
}
