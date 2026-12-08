package com.example.cleannotes.presentation.ui.edit_note.blocks

import android.graphics.Typeface
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.style.*
import android.view.View
import com.example.cleannotes.model.TextMark
import com.example.cleannotes.model.blocks.MarkKind
import com.example.cleannotes.model.blocks.Marks

/** Colors of inline formatting, taken from the theme. */
data class SpanColors(
	val highlight: Int,
	val code: Int,
	val link: Int,
	val reference: Int,
	val missing: Int,
)

/**
 * Formatting the editor owns. Only these spans are read back, so the underlines that keyboards add
 * while composing are never stored as formatting.
 */
internal interface MarkSpan {
	val mark: TextMark
}

private class Bold(override val mark: TextMark) : StyleSpan(Typeface.BOLD), MarkSpan

private class Italic(override val mark: TextMark) : StyleSpan(Typeface.ITALIC), MarkSpan

private class Underline(override val mark: TextMark) : UnderlineSpan(), MarkSpan

private class Strike(override val mark: TextMark) : StrikethroughSpan(), MarkSpan

private class Highlight(override val mark: TextMark, color: Int) :
	BackgroundColorSpan(color), MarkSpan

private class Size(override val mark: TextMark) : RelativeSizeSpan(mark.value / 100f), MarkSpan

private class InlineCode(override val mark: TextMark, private val color: Int) :
	TypefaceSpan("monospace"), MarkSpan {
	override fun updateDrawState(paint: TextPaint) {
		super.updateDrawState(paint)
		paint.bgColor = color
	}
}

private class Link(
	override val mark: TextMark,
	private val color: Int,
	private val open: (TextMark) -> Unit,
) : ClickableSpan(), MarkSpan {
	override fun onClick(widget: View) = open(mark)

	override fun updateDrawState(paint: TextPaint) {
		paint.color = color
		paint.isUnderlineText = true
	}
}

/** Clickable, so that screen readers can open the referenced note. */
internal class Reference(
	override val mark: TextMark,
	private val color: Int,
	private val background: Int,
	private val missing: Boolean,
	private val open: (TextMark) -> Unit,
) : ClickableSpan(), MarkSpan {
	override fun onClick(widget: View) = open(mark)

	override fun updateDrawState(paint: TextPaint) {
		paint.color = color
		if (missing) paint.isStrikeThruText = true else paint.bgColor = background
	}
}

object MarkSpans {
	fun apply(
		text: Spannable,
		marks: List<TextMark>,
		colors: SpanColors,
		missing: (TextMark) -> Boolean,
		open: (TextMark) -> Unit,
	) {
		clear(text)
		marks.forEach { mark ->
			if (mark.start < 0 || mark.end > text.length || mark.start >= mark.end) return@forEach
			val span: Any =
				when (mark.kind) {
					MarkKind.BOLD -> Bold(mark)
					MarkKind.ITALIC -> Italic(mark)
					MarkKind.UNDERLINE -> Underline(mark)
					MarkKind.STRIKE -> Strike(mark)
					MarkKind.HIGHLIGHT -> Highlight(mark, colors.highlight)
					MarkKind.CODE -> InlineCode(mark, colors.code)
					MarkKind.SIZE -> Size(mark)
					MarkKind.LINK -> Link(mark, colors.link, open)
					MarkKind.REFERENCE -> {
						val gone = missing(mark)
						Reference(
							mark,
							if (gone) colors.missing else colors.reference,
							colors.code,
							gone,
							open,
						)
					}
					else -> Unknown(mark)
				}
			// Typing at the end of a style continues it; links and references end where they end.
			val flags =
				if (mark.kind in MarkKind.styles || mark.kind == MarkKind.SIZE)
					Spanned.SPAN_EXCLUSIVE_INCLUSIVE
				else Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
			text.setSpan(span, mark.start, mark.end, flags)
		}
	}

	/** Formatting of an unknown kind travels with its characters untouched. */
	private class Unknown(override val mark: TextMark) : MarkSpan

	fun clear(text: Spannable) =
		text.getSpans(0, text.length, MarkSpan::class.java).forEach(text::removeSpan)

	/** The formatting currently carried by [text], where the characters are now. */
	fun read(text: Spanned): List<TextMark> =
		Marks.normalize(
			text.getSpans(0, text.length, MarkSpan::class.java).map {
				it.mark.copy(start = text.getSpanStart(it), end = text.getSpanEnd(it))
			},
			text.length,
		)

	/** Formatting of text copied from anywhere in Android, for pasting. */
	fun fromPlatform(text: Spanned): List<TextMark> =
		Marks.normalize(
			text.getSpans(0, text.length, Any::class.java).mapNotNull { span ->
				val start = text.getSpanStart(span)
				val end = text.getSpanEnd(span)
				fun mark(kind: String, url: String = "") = TextMark(start, end, kind, url = url)
				when (span) {
					is MarkSpan -> span.mark.copy(start = start, end = end)
					is StyleSpan ->
						when (span.style) {
							Typeface.BOLD,
							Typeface.BOLD_ITALIC -> mark(MarkKind.BOLD)
							Typeface.ITALIC -> mark(MarkKind.ITALIC)
							else -> null
						}
					// Keyboards underline the word being composed.
					is UnderlineSpan ->
						if (text.getSpanFlags(span) and Spanned.SPAN_COMPOSING == 0)
							mark(MarkKind.UNDERLINE)
						else null
					is StrikethroughSpan -> mark(MarkKind.STRIKE)
					is URLSpan -> mark(MarkKind.LINK, span.url)
					else -> null
				}
			},
			text.length,
		)
}
