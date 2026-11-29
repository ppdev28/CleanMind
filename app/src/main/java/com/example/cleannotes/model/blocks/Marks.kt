package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark

object MarkKind {
	const val BOLD = "bold"
	const val ITALIC = "italic"
	const val UNDERLINE = "underline"
	const val STRIKE = "strike"
	const val HIGHLIGHT = "highlight"
	const val CODE = "code"

	/** Web address in [TextMark.url]. */
	const val LINK = "link"

	/** Note id in [TextMark.value] and its creation time in [TextMark.target]. */
	const val REFERENCE = "ref"

	/** Relative text size in percent, kept from older documents. */
	const val SIZE = "size"

	val styles = listOf(BOLD, ITALIC, UNDERLINE, STRIKE, HIGHLIGHT, CODE)
}

/** Pure range arithmetic for inline formatting. */
object Marks {
	/** A reference stands for one note: editing part of it turns the whole of it into text. */
	private val TextMark.atomic
		get() = kind == MarkKind.REFERENCE

	/** Valid ranges only, in a stable order, with touching ranges of one style joined. */
	fun normalize(marks: List<TextMark>, length: Int): List<TextMark> {
		if (marks.isEmpty()) return marks
		val result = mutableListOf<TextMark>()
		marks
			.map { it.copy(start = it.start.coerceIn(0, length), end = it.end.coerceIn(0, length)) }
			.filter { it.start < it.end }
			.groupBy { it.copy(start = 0, end = 0) }
			.forEach { (_, group) ->
				var current: TextMark? = null
				group.sortedBy { it.start }.forEach { mark ->
					val open = current
					current =
						when {
							open == null -> mark
							// Two references written side by side remain two references.
							mark.start < open.end || mark.start == open.end && !mark.atomic ->
								open.copy(end = maxOf(open.end, mark.end))
							else -> {
								result += open
								mark
							}
						}
				}
				current?.let(result::add)
			}
		return result.sortedWith(
			compareBy({ it.start }, { it.end }, { it.kind }, { it.value }, { it.url })
		)
	}

	/** The marks of the characters in [from]..<[to], moved to start at zero. */
	fun slice(marks: List<TextMark>, from: Int, to: Int): List<TextMark> =
		marks.mapNotNull { mark ->
			val start = maxOf(mark.start, from)
			val end = minOf(mark.end, to)
			if (start >= end || mark.atomic && (mark.start < from || mark.end > to)) null
			else mark.copy(start = start - from, end = end - from)
		}

	fun shift(marks: List<TextMark>, by: Int) =
		marks.map { it.copy(start = it.start + by, end = it.end + by) }

	/** Adjusts ranges after [start]..<[end] was replaced by [inserted] characters. */
	fun replace(marks: List<TextMark>, start: Int, end: Int, inserted: Int): List<TextMark> {
		val delta = inserted - (end - start)
		return marks.mapNotNull { mark ->
			when {
				mark.end <= start -> mark
				mark.start >= end -> mark.copy(start = mark.start + delta, end = mark.end + delta)
				mark.atomic -> null
				mark.start <= start && mark.end >= end -> mark.copy(end = mark.end + delta)
				mark.start < start -> mark.copy(end = start)
				mark.end > end -> mark.copy(start = start + inserted, end = mark.end + delta)
				else -> null
			}?.takeIf { it.start < it.end }
		}
	}

	/** True when one range of [kind] covers the whole selection, or contains the cursor. */
	fun covers(marks: List<TextMark>, start: Int, end: Int, kind: String) =
		marks.any { it.kind == kind && it.start <= start && it.end >= end && it.start < it.end }

	fun at(marks: List<TextMark>, offset: Int, kind: String) =
		marks.firstOrNull { it.kind == kind && offset >= it.start && offset < it.end }

	/** Clears the chosen kinds inside the range, keeping what lies outside it. */
	fun remove(
		marks: List<TextMark>,
		start: Int,
		end: Int,
		kinds: (String) -> Boolean,
	): List<TextMark> =
		marks.flatMap { mark ->
			if (!kinds(mark.kind) || mark.start >= end || mark.end <= start) listOf(mark)
			else if (mark.atomic) emptyList()
			else
				buildList {
					if (mark.start < start) add(mark.copy(end = start))
					if (mark.end > end) add(mark.copy(start = end))
				}
		}

	/** Applies [mark], or removes that style when the whole range already carries it. */
	fun toggle(marks: List<TextMark>, mark: TextMark, length: Int): List<TextMark> {
		val applied =
			marks.any {
				it.kind == mark.kind &&
					it.value == mark.value &&
					it.url == mark.url &&
					it.start <= mark.start &&
					it.end >= mark.end
			}
		val cleared = remove(marks, mark.start, mark.end) { it == mark.kind }
		return normalize(if (applied) cleared else cleared + mark, length)
	}
}
