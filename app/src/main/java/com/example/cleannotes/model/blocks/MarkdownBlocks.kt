package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.MarkdownText
import com.example.cleannotes.model.TextMark
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.node.*

/**
 * Markdown to blocks, for notes written by the former Markdown editor and for pasted text. Raw HTML
 * stays literal text and images stay offline as links.
 */
object MarkdownBlocks {
	private val blockSyntax = Regex("(?m)^\\s*(#{1,6} |[-*+] |\\d{1,9}[.)] |> |```|\\[[ xX]?] |---\\s*$)")
	private val inlineSyntax = Regex("\\*\\*[^*\\n]+\\*\\*|\\[[^]\\n]+]\\([^)\\s]+\\)|`[^`\\n]+`|~~[^~\\n]+~~")
	private val styleTags =
		mapOf(
			"strong" to MarkKind.BOLD,
			"b" to MarkKind.BOLD,
			"em" to MarkKind.ITALIC,
			"i" to MarkKind.ITALIC,
			"u" to MarkKind.UNDERLINE,
			"s" to MarkKind.STRIKE,
			"del" to MarkKind.STRIKE,
		)

	/** Conservative, so that ordinary multi-line text is pasted exactly as written. */
	fun looksLikeMarkdown(text: String) =
		blockSyntax.containsMatchIn(text) || inlineSyntax.containsMatchIn(text)

	fun parse(source: String, newId: () -> String = ::newBlockId): List<Block> {
		val result = mutableListOf<Block>()

		fun add(
			type: BlockType,
			inline: Inline,
			depth: Int,
			checked: Boolean = false,
			start: Int? = null,
		) {
			val block = textBlock(inline.text.toString(), type, inline.marks, depth, checked, newId())
			result +=
				if (start == null) block
				else block.copy(properties = block.properties.copy(start = start))
		}

		fun visit(node: Node, depth: Int, quoted: Boolean) {
			when (node) {
				is Heading -> {
					val inline = inline(node)
					when (node.level) {
						1 -> add(BlockType.HEADING1, inline, depth)
						2 -> add(BlockType.HEADING2, inline, depth)
						3 -> add(BlockType.HEADING3, inline, depth)
						else -> {
							val length = inline.text.length
							inline.marks += TextMark(0, length, MarkKind.BOLD)
							inline.marks +=
								TextMark(0, length, MarkKind.SIZE, listOf(120, 110, 100)[node.level - 4])
							add(BlockType.PARAGRAPH, inline, depth)
						}
					}
				}
				is Paragraph ->
					inline(node).lines().forEach {
						add(if (quoted) BlockType.QUOTE else BlockType.PARAGRAPH, it, depth)
					}
				is BulletList,
				is OrderedList ->
					children(node).forEachIndexed { index, item ->
						val task = children(item).filterIsInstance<TaskListItemMarker>().firstOrNull()
						val content = children(item).filterNot { it is TaskListItemMarker }
						val first = content.firstOrNull() as? Paragraph
						val type =
							when {
								task != null -> BlockType.CHECKLIST
								node is OrderedList -> BlockType.NUMBERED
								else -> BlockType.BULLET
							}
						val number =
							(node as? OrderedList)?.markerStartNumber?.takeIf {
								index == 0 && it != 1 && type == BlockType.NUMBERED
							}
						add(
							type,
							first?.let(::inline) ?: Inline(),
							depth,
							task?.isChecked == true,
							number,
						)
						content.drop(if (first != null) 1 else 0).forEach {
							visit(it, depth + 1, quoted)
						}
					}
				is BlockQuote -> children(node).forEach { visit(it, depth, true) }
				is FencedCodeBlock ->
					add(BlockType.CODE, Inline(node.literal.removeSuffix("\n")), depth)
				is IndentedCodeBlock ->
					add(BlockType.CODE, Inline(node.literal.removeSuffix("\n")), depth)
				is ThematicBreak -> result += dividerBlock(depth, newId())
				is HtmlBlock ->
					add(BlockType.PARAGRAPH, Inline(node.literal.trimEnd('\n')), depth)
				is TableBlock -> add(BlockType.CODE, Inline(table(node)), depth)
				is LinkReferenceDefinition -> Unit
				else -> children(node).forEach { visit(it, depth, quoted) }
			}
		}

		visit(MarkdownText.parse(source), 0, false)
		return if (result.isEmpty()) result else BlockOps.normalize(result)
	}

	private class Inline(value: String = "") {
		val text = StringBuilder(value)
		val marks = mutableListOf<TextMark>()

		/** One part per line, each keeping its own formatting. */
		fun lines(): List<Inline> {
			var from = 0
			return text.split('\n').map { line ->
				Inline(line).also {
					it.marks += Marks.slice(marks, from, from + line.length)
					from += line.length + 1
				}
			}
		}
	}

	private fun children(node: Node): List<Node> =
		generateSequence(node.firstChild) { it.next }.toList()

	private fun inline(block: Node): Inline {
		val out = Inline()
		val html = ArrayDeque<Pair<String, Int>>()
		fun mark(kind: String, from: Int, url: String = "") {
			if (from < out.text.length)
				out.marks += TextMark(from, out.text.length, kind, url = url)
		}
		fun visit(node: Node) {
			val from = out.text.length
			when (node) {
				is Text -> out.text.append(node.literal)
				is Code -> {
					out.text.append(node.literal)
					mark(MarkKind.CODE, from)
				}
				is SoftLineBreak,
				is HardLineBreak -> out.text.append('\n')
				is HtmlInline -> {
					val tag = node.literal.lowercase().trim()
					val name = tag.removePrefix("</").removePrefix("<").removeSuffix(">")
					when {
						tag in listOf("<br>", "<br/>", "<br />") -> out.text.append('\n')
						name !in styleTags && name != "big" -> out.text.append(node.literal)
						!tag.startsWith("</") -> html.addLast(name to out.text.length)
						html.lastOrNull()?.first == name -> {
							val start = html.removeLast().second
							if (name == "big")
								out.marks += TextMark(start, out.text.length, MarkKind.SIZE, 135)
							else mark(styleTags.getValue(name), start)
						}
					}
				}
				is Image -> {
					children(node).forEach(::visit)
					if (out.text.length == from) out.text.append("Imagen")
					link(out, from, node.destination)
				}
				else -> {
					children(node).forEach(::visit)
					when (node) {
						is StrongEmphasis -> mark(MarkKind.BOLD, from)
						is Emphasis -> mark(MarkKind.ITALIC, from)
						is Strikethrough -> mark(MarkKind.STRIKE, from)
						is Link -> link(out, from, node.destination)
					}
				}
			}
		}
		children(block).forEach(::visit)
		return out
	}

	/** Only web and mail addresses become links; any other destination stays visible text. */
	private fun link(out: Inline, from: Int, destination: String) {
		if (isOpenableUrl(destination)) {
			if (out.text.length == from) out.text.append(destination)
			out.marks += TextMark(from, out.text.length, MarkKind.LINK, url = destination)
		} else if (destination.isNotBlank()) out.text.append(" ($destination)")
	}

	private fun table(node: TableBlock): String {
		val rows =
			children(node)
				.flatMap(::children)
				.map { row -> children(row).map { inline(it).text.toString() } }
		val columns = rows.maxOfOrNull { it.size } ?: 0
		val widths =
			List(columns) { column ->
				rows.maxOf { it.getOrElse(column) { "" }.length }.coerceAtMost(30)
			}
		return buildList {
				rows.forEachIndexed { index, row ->
					add(
						row.mapIndexed { column, cell -> cell.padEnd(widths[column]) }
							.joinToString(" | ")
					)
					if (index == 0) add(widths.joinToString("-+-") { "─".repeat(it) })
				}
			}
			.joinToString("\n")
	}
}

/** The only addresses the editor turns into links or opens. */
private val openableUrlPattern = Regex("(?i)^(https?://[^\\s]+|mailto:[^\\s]+)$")
private val urlSchemePattern = Regex("(?i)^[a-z][a-z0-9+.-]*:")

fun isOpenableUrl(url: String) = openableUrlPattern.matches(url)

/** Completes a typed address, or returns null when it cannot be opened safely. */
fun normalizedUrl(value: String): String? {
	val url = value.trim()
	if (url.isEmpty() || url.any { it.isWhitespace() }) return null
	val complete =
		when {
			urlSchemePattern.containsMatchIn(url) -> url
			'@' in url && '/' !in url -> "mailto:$url"
			'.' in url -> "https://$url"
			else -> return null
		}
	return complete.takeIf(::isOpenableUrl)
}
