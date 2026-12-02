package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark

/** Readable and portable projections of blocks, for search, sharing and the clipboard. */
object BlockText {
	const val DIVIDER = "———"

	/** Text with the list markers people expect, without any formatting markup. */
	fun plain(blocks: List<Block>): String {
		val numbers = BlockOps.numbers(blocks)
		return blocks
			.mapNotNull { block ->
				val indent = "  ".repeat(block.depth)
				when (val content = block.content) {
					is BlockContent.Text ->
						indent +
							when (block.type) {
								BlockType.BULLET -> "• "
								BlockType.NUMBERED -> "${numbers[block.id]}. "
								BlockType.CHECKLIST -> if (block.checked) "☑ " else "☐ "
								BlockType.TOGGLE -> "▸ "
								else -> ""
							} +
							content.text
					BlockContent.Divider -> indent + DIVIDER
					is BlockContent.Image -> null
					is BlockContent.Link ->
						indent +
							listOf(content.title, content.url)
								.filter { it.isNotBlank() }
								.distinct()
								.joinToString(" ")
					is BlockContent.NoteReference -> indent + "@" + content.title
				}
			}
			.joinToString("\n")
			.trim('\n')
	}

	/** Only the characters, for pasting into a code block. */
	fun raw(blocks: List<Block>) =
		blocks.joinToString("\n") { if (it.type.textual) it.text else plain(listOf(it)) }

	fun markdown(blocks: List<Block>): String {
		val numbers = BlockOps.numbers(blocks)
		val base = blocks.minOfOrNull { it.depth } ?: 0
		return blocks
			.mapNotNull { block ->
				val indent = "  ".repeat(block.depth - base)
				when (val content = block.content) {
					is BlockContent.Text -> {
						val text = markdownInline(content)
						indent +
							when (block.type) {
								BlockType.HEADING1 -> "# $text"
								BlockType.HEADING2 -> "## $text"
								BlockType.HEADING3 -> "### $text"
								BlockType.BULLET,
								BlockType.TOGGLE -> "- $text"
								BlockType.NUMBERED -> "${numbers[block.id]}. $text"
								BlockType.CHECKLIST ->
									"- [${if (block.checked) "x" else " "}] $text"
								BlockType.QUOTE,
								BlockType.CALLOUT -> "> " + text.replace("\n", "\n> ")
								BlockType.CODE -> "```\n${content.text}\n```"
								else -> text
							}
					}
					BlockContent.Divider -> "$indent---"
					is BlockContent.Image -> null
					is BlockContent.Link ->
						indent + "[${content.title.ifBlank { content.url }}](${content.url})"
					is BlockContent.NoteReference -> indent + "@" + content.title
				}
			}
			.joinToString("\n")
	}

	fun html(blocks: List<Block>): String = buildString {
		val base = blocks.minOfOrNull { it.depth } ?: 0
		blocks.forEach { block ->
			// Nested list items are wrapped once per level.
			fun list(tag: String, item: String) {
				val level = block.depth - base
				append("<ul>".repeat(level))
				append("<$tag><li>$item</li></$tag>")
				append("</ul>".repeat(level))
			}
			when (val content = block.content) {
				is BlockContent.Text -> {
					val text = htmlInline(content)
					when (block.type) {
						BlockType.HEADING1 -> append("<h1>$text</h1>")
						BlockType.HEADING2 -> append("<h2>$text</h2>")
						BlockType.HEADING3 -> append("<h3>$text</h3>")
						BlockType.BULLET,
						BlockType.TOGGLE -> list("ul", text)
						BlockType.NUMBERED -> list("ol", text)
						BlockType.CHECKLIST ->
							list(
								"ul",
								"<input type=\"checkbox\"" +
									(if (block.checked) " checked" else "") +
									">$text",
							)
						BlockType.QUOTE,
						BlockType.CALLOUT -> append("<blockquote>$text</blockquote>")
						BlockType.CODE ->
							append("<pre><code>${escape(content.text)}</code></pre>")
						else -> append("<p>$text</p>")
					}
				}
				BlockContent.Divider -> append("<hr>")
				is BlockContent.Image -> Unit
				is BlockContent.Link ->
					append(
						"<p><a href=\"${escape(content.url)}\">" +
							escape(content.title.ifBlank { content.url }) +
							"</a></p>"
					)
				is BlockContent.NoteReference -> append("<p>@${escape(content.title)}</p>")
			}
		}
	}

	private fun markdownInline(content: BlockContent.Text) =
		wrap(content, { it }) { mark ->
			when (mark.kind) {
				MarkKind.BOLD -> "**" to "**"
				MarkKind.ITALIC -> "_" to "_"
				MarkKind.STRIKE -> "~~" to "~~"
				MarkKind.CODE -> "`" to "`"
				MarkKind.UNDERLINE -> "<u>" to "</u>"
				MarkKind.LINK -> "[" to "](${mark.url})"
				else -> null
			}
		}

	private fun htmlInline(content: BlockContent.Text) =
		wrap(content, { escape(it).replace("\n", "<br>") }) { mark ->
			when (mark.kind) {
				MarkKind.BOLD -> "<b>" to "</b>"
				MarkKind.ITALIC -> "<i>" to "</i>"
				MarkKind.STRIKE -> "<s>" to "</s>"
				MarkKind.CODE -> "<code>" to "</code>"
				MarkKind.UNDERLINE -> "<u>" to "</u>"
				MarkKind.HIGHLIGHT -> "<mark>" to "</mark>"
				MarkKind.LINK -> "<a href=\"${escape(mark.url)}\">" to "</a>"
				else -> null
			}
		}

	/** Surrounds ranges with tags, closing and reopening them so they always nest properly. */
	private fun wrap(
		content: BlockContent.Text,
		escape: (String) -> String,
		tags: (TextMark) -> Pair<String, String>?,
	): String {
		val marks = content.marks.filter { tags(it) != null }
		if (marks.isEmpty()) return escape(content.text)
		val edges =
			(marks.flatMap { listOf(it.start, it.end) } + listOf(0, content.text.length))
				.distinct()
				.sorted()
		return buildString {
			var open = emptyList<TextMark>()
			edges.zipWithNext().forEach { (from, to) ->
				val active =
					marks
						.filter { it.start <= from && it.end >= to }
						.sortedWith(compareBy({ it.start }, { -it.end }, { it.kind }))
				val shared = open.zip(active).takeWhile { (a, b) -> a == b }.size
				open.drop(shared).asReversed().forEach { append(tags(it)!!.second) }
				active.drop(shared).forEach { append(tags(it)!!.first) }
				open = active
				append(escape(content.text.substring(from, to)))
			}
			open.asReversed().forEach { append(tags(it)!!.second) }
		}
	}

	private fun escape(value: String) =
		value
			.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;")
			.replace("\"", "&quot;")
}
