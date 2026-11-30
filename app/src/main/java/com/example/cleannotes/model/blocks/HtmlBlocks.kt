package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** Rich clipboard content to blocks. Only text and known formatting are read; nothing is loaded. */
object HtmlBlocks {
	private val ignored = setOf("script", "style", "head", "title", "meta", "noscript", "template")
	private val containers =
		setOf("p", "div", "section", "article", "header", "footer", "main", "aside", "table", "tr")
	private val textWhitespace = Regex("[ \\t\\r\\n\\f]+")
	private val boldStyle = Regex("font-weight:(bold|[6-9]00)")
	private val underlineStyle = Regex("text-decoration[a-z-]*:[^;]*underline")
	private val strikeStyle = Regex("text-decoration[a-z-]*:[^;]*line-through")

	private data class Context(
		val type: BlockType = BlockType.PARAGRAPH,
		val list: BlockType? = null,
		val depth: Int = 0,
		val marks: List<Pair<String, String>> = emptyList(),
	)

	fun parse(html: String, newId: () -> String = ::newBlockId): List<Block> {
		val result = mutableListOf<Block>()
		val text = StringBuilder()
		val marks = mutableListOf<TextMark>()
		var type = BlockType.PARAGRAPH
		var depth = 0
		var checked = false

		fun flush(keepEmpty: Boolean = false) {
			var end = text.length
			while (end > 0 && text[end - 1].isWhitespace()) end--
			if (end > 0 || keepEmpty)
				result +=
					textBlock(text.substring(0, end), type, marks.toList(), depth, checked, newId())
			text.clear()
			marks.clear()
			checked = false
		}

		fun start(context: Context) {
			flush()
			type = context.type
			depth = context.depth
		}

		fun append(value: String, context: Context) {
			val from = text.length
			text.append(value)
			if (text.length == from) return
			context.marks.forEach { (kind, url) ->
				marks += TextMark(from, text.length, kind, url = url)
			}
		}

		fun visit(node: Node, context: Context) {
			if (node is TextNode) {
				var value = node.wholeText.replace(textWhitespace, " ")
				if (text.isEmpty() || text.last().isWhitespace()) value = value.trimStart(' ')
				// A line that starts here belongs to the surrounding element.
				if (value.isNotEmpty() && text.isEmpty()) {
					type = context.type
					depth = context.depth
				}
				append(value, context)
				return
			}
			val element = node as? Element ?: return
			val tag = element.normalName()
			if (tag in ignored) return
			fun children(next: Context = context) = element.childNodes().forEach { visit(it, next) }
			fun styled(vararg added: Pair<String, String>) =
				children(context.copy(marks = context.marks + added))
			fun block(next: Context) {
				start(next)
				children(next)
				flush()
				type = context.type
				depth = context.depth
			}
			when (tag) {
				"br" -> {
					flush(keepEmpty = text.isEmpty() && result.isNotEmpty())
					type = context.type
					depth = context.depth
				}
				"h1" -> block(context.copy(type = BlockType.HEADING1))
				"h2" -> block(context.copy(type = BlockType.HEADING2))
				"h3" -> block(context.copy(type = BlockType.HEADING3))
				"h4",
				"h5",
				"h6" ->
					block(
						context.copy(
							type = BlockType.PARAGRAPH,
							marks = context.marks + (MarkKind.BOLD to ""),
						)
					)
				"ul",
				"ol" -> {
					flush()
					children(
						context.copy(
							list = if (tag == "ol") BlockType.NUMBERED else BlockType.BULLET,
							depth = if (context.list == null) context.depth else context.depth + 1,
						)
					)
					flush()
				}
				"li" -> {
					val box =
						element.children().firstOrNull {
							it.normalName() == "input" && it.attr("type") == "checkbox"
						}
					val kind =
						if (box != null) BlockType.CHECKLIST else context.list ?: BlockType.BULLET
					val next = context.copy(type = kind)
					start(next)
					checked = box?.hasAttr("checked") == true
					element.childNodes().forEach { child ->
						// A paragraph inside an item is the item's own text.
						if (child is Element && child.normalName() == "p" && text.isEmpty())
							child.childNodes().forEach { visit(it, next) }
						else visit(child, next)
					}
					flush()
				}
				"blockquote" -> block(context.copy(type = BlockType.QUOTE))
				"pre" -> {
					flush()
					val code = element.wholeText().trim('\n')
					if (code.isNotEmpty())
						result +=
							textBlock(code, BlockType.CODE, depth = context.depth, id = newId())
				}
				"hr" -> {
					flush()
					result += dividerBlock(context.depth, newId())
				}
				"b",
				"strong" -> styled(MarkKind.BOLD to "")
				"i",
				"em" -> styled(MarkKind.ITALIC to "")
				"u",
				"ins" -> styled(MarkKind.UNDERLINE to "")
				"s",
				"del",
				"strike" -> styled(MarkKind.STRIKE to "")
				"mark" -> styled(MarkKind.HIGHLIGHT to "")
				"code",
				"tt" -> styled(MarkKind.CODE to "")
				"a" -> {
					val url = element.attr("href")
					if (isOpenableUrl(url)) styled(MarkKind.LINK to url) else children()
				}
				"span",
				"font" -> {
					val css = element.attr("style").lowercase().replace(" ", "")
					styled(
						*listOfNotNull(
								(MarkKind.BOLD to "").takeIf {
									boldStyle.containsMatchIn(css)
								},
								(MarkKind.ITALIC to "").takeIf { "font-style:italic" in css },
								(MarkKind.UNDERLINE to "").takeIf {
									underlineStyle.containsMatchIn(css)
								},
								(MarkKind.STRIKE to "").takeIf {
									strikeStyle.containsMatchIn(css)
								},
							)
							.toTypedArray()
					)
				}
				"td",
				"th" -> {
					if (text.isNotEmpty()) text.append(" | ")
					children()
				}
				"img" -> append(element.attr("alt"), context)
				"input" -> Unit
				else ->
					if (tag in containers) {
						flush()
						children()
						flush()
					} else children()
			}
		}

		Jsoup.parseBodyFragment(html).body().childNodes().forEach { visit(it, Context()) }
		flush()
		return if (result.isEmpty()) result else BlockOps.normalize(result)
	}
}
