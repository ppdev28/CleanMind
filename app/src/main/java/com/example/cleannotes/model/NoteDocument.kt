package com.example.cleannotes.model

import com.example.cleannotes.model.blocks.Block
import com.example.cleannotes.model.blocks.BlockContent
import com.example.cleannotes.model.blocks.BlockText
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.blocks.MarkKind
import com.example.cleannotes.model.blocks.textBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

/** A formatting range. [url] and [target] are only used by links and note references. */
@Serializable
data class TextMark(
	val start: Int,
	val end: Int,
	val kind: String,
	val value: Int = 0,
	val url: String = "",
	val target: Long = 0,
)

@Serializable
data class NoteDocument(
	val text: String = "",
	val marks: List<TextMark> = emptyList(),
	val images: List<String> = emptyList(),
	val lineSpacing: Float = 1.3f,
	val extraLineSpacing: Int = 8,
	val paragraphSpacing: Int = 0,
	val backgroundColor: Int = 0,
	val reminder: ReminderConfig? = null,
	val subtitle: String = "",
	val pinned: Boolean = false,
	val archived: Boolean = false,
	val reminderCompleted: Boolean = false,
	val checklist: List<CheckItem> = emptyList(),
	val createdAt: Long? = null,
	val markdown: Boolean = false,
	val textAlignment: Int = 0,
	val files: List<NoteFile> = emptyList(),
	/**
	 * The body of a note written with the block editor. When present it is the only source of the
	 * body: [text], [marks], [images], [checklist], [markdown] and [textAlignment] stay empty.
	 * Null identifies the older format, still used by reminders.
	 */
	val blocks: List<Block>? = null,
	val tags: List<String> = emptyList(),
) {
	fun completeReminder(now: Long): NoteDocument {
		val config = reminder ?: return copy(reminderCompleted = true)
		val next = config.nextAfter(maxOf(now, config.at))
		return copy(
			reminderCompleted = next == null,
			reminder = if (next == null) config else config.copy(at = next),
		)
	}

	/** Readable body, whatever the format of the note. */
	val bodyText: String
		get() =
			blocks?.let(BlockText::plain) ?: if (markdown) MarkdownText.plain(text) else text

	val imageNames: List<String>
		get() =
			images + blocks.orEmpty().mapNotNull { (it.content as? BlockContent.Image)?.file }

	val imageCount: Int
		get() = images.size + blocks.orEmpty().count { it.content is BlockContent.Image }

	val hasImages: Boolean
		get() = images.isNotEmpty() || blocks.orEmpty().any { it.content is BlockContent.Image }

	val checklistTexts: List<String>
		get() =
			checklist.map { it.text } +
				blocks.orEmpty().filter { it.type == BlockType.CHECKLIST }.map { it.text }

	/** The notes this one points to, for navigation and future backlinks. */
	val referencedNoteIds: Set<Int>
		get() =
			blocks.orEmpty().flatMapTo(mutableSetOf()) { block ->
				listOfNotNull((block.content as? BlockContent.NoteReference)?.noteId) +
					block.marks.filter { it.kind == MarkKind.REFERENCE }.map { it.value }
			}

	/** True when saving a new note would keep nothing the user wrote or attached. */
	val isEmpty: Boolean
		get() =
			text.isBlank() &&
				subtitle.isBlank() &&
				images.isEmpty() &&
				checklist.isEmpty() &&
				files.isEmpty() &&
				tags.isEmpty() &&
				blocks.orEmpty().all { it.isBlank }

	/** The name given to a note saved without a title. */
	fun fallbackTitle(): String {
		val firstBlock =
			blocks.orEmpty().firstNotNullOfOrNull { block ->
				when (val content = block.content) {
					is BlockContent.Text -> content.text
					is BlockContent.Link -> content.title.ifBlank { content.url }
					is BlockContent.NoteReference -> content.title
					else -> null
				}?.lineSequence()?.firstOrNull { it.isNotBlank() }
			}
		return listOf(
				subtitle,
				(if (markdown) MarkdownText.plain(text) else text)
					.lineSequence()
					.firstOrNull { it.isNotBlank() }
					.orEmpty(),
				firstBlock.orEmpty(),
				checklist.firstOrNull()?.text.orEmpty(),
				files.firstOrNull()?.displayName.orEmpty(),
			)
			.firstOrNull { it.isNotBlank() }
			?.take(80) ?: "Sin título"
	}

	/** Adds [addition] after the existing body without touching anything already written. */
	fun appendText(addition: String): NoteDocument {
		if (blocks != null)
			return copy(blocks = withoutTrailingBlank() + addition.split('\n').map { textBlock(it) })
		val joined =
			when {
				text.isBlank() || text.endsWith("\n\n") -> text + addition
				text.endsWith("\n") -> "$text\n$addition"
				else -> "$text\n\n$addition"
			}
		// Existing characters are untouched, so formatting offsets stay valid.
		return copy(text = joined)
	}

	fun appendChecklist(items: List<CheckItem>): NoteDocument =
		if (blocks == null) copy(checklist = checklist + items)
		else
			copy(
				blocks =
					withoutTrailingBlank() +
						items.map {
							textBlock(it.text, BlockType.CHECKLIST, checked = it.done, id = it.id)
						}
			)

	/** The empty line the editor leaves for writing is not a separator worth keeping. */
	private fun withoutTrailingBlank(): List<Block> {
		val all = blocks.orEmpty()
		val last = all.lastOrNull()
		return if (last != null && last.type == BlockType.PARAGRAPH && last.text.isEmpty())
			all.dropLast(1)
		else all
	}

	fun encode(): String =
		(if (blocks == null) PREFIX else BLOCK_PREFIX) + Json.encodeToString(this)

	fun plainText(): String =
		listOf(
				subtitle,
				bodyText,
				files.joinToString("\n") { it.displayName },
				checklist.joinToString("\n") { (if (it.done) "☑ " else "☐ ") + it.text },
				tags.joinToString(" ") { "#$it" },
			)
			.filter(String::isNotBlank)
			.joinToString("\n\n")

	companion object {
		private const val MARKER = "\u001eCleanMind:document:"
		private const val PREFIX = "${MARKER}1\n"
		private const val BLOCK_PREFIX = "${MARKER}2\n"
		private const val LEGACY_PREFIX = "\u001eCleanNotes:document:1\n"

		/** Null when [content] claims to be a document that this version cannot read. */
		private fun structured(content: String): Result<NoteDocument>? {
			val prefix = when {
				content.startsWith(PREFIX) -> PREFIX
				content.startsWith(BLOCK_PREFIX) -> BLOCK_PREFIX
				content.startsWith(LEGACY_PREFIX) -> LEGACY_PREFIX
				else -> null
			}
			if (prefix == null)
				return if (content.startsWith(MARKER))
					Result.failure(IllegalArgumentException("Unknown document version"))
				else null
			return runCatching {
				val fields = Json.parseToJsonElement(content.removePrefix(prefix)).jsonObject
				// Skip this retired field in old notes while still rejecting unknown fields.
				val document = if ("icon" in fields) JsonObject(fields - "icon") else fields
				Json.decodeFromJsonElement<NoteDocument>(document).also {
					require((it.blocks != null) == (prefix == BLOCK_PREFIX))
				}
			}
		}

		internal fun decodeWithStatus(content: String): DecodedNoteDocument {
			val result = structured(content)
				?: return DecodedNoteDocument(NoteDocument(text = content, extraLineSpacing = 0), false)
			return DecodedNoteDocument(result.getOrElse { NoteDocument(text = content) }, result.isFailure)
		}

		fun decode(content: String): NoteDocument = decodeWithStatus(content).document

		/** Damaged or newer documents must never be rewritten, or their content would be lost. */
		fun isUnreadable(content: String) = structured(content)?.isFailure == true

		fun plainText(content: String): String = decode(content).plainText()
	}
}

internal data class DecodedNoteDocument(val document: NoteDocument, val unreadable: Boolean)

const val MAX_TAGS = 20
const val MAX_TAG_CHARS = 30
private val tagWhitespace = Regex("\\s+")

/** Tags as stored: no leading "#", no surrounding space and no repeats. */
fun normalizedTags(values: List<String>): List<String> =
	values.asSequence()
		.map { it.trim().trimStart('#').trim().replace(tagWhitespace, " ").take(MAX_TAG_CHARS) }
		.filter { it.isNotEmpty() }
		.distinctBy { it.lowercase() }
		.take(MAX_TAGS)
		.toList()

@Serializable
data class CheckItem(val id: String, val text: String = "", val done: Boolean = false)

@Serializable
data class ReminderConfig(
	val at: Long,
	val message: String = "",
	val repeatUnit: String = "none",
	val interval: Int = 1,
	val sound: Boolean = true,
	val vibrate: Boolean = true,
	val highPriority: Boolean = true,
	val snoozeMinutes: Int = 10,
) {
	fun nextAfter(now: Long): Long? {
		if (repeatUnit == "none") return null
		if (at > now) return at
		if (repeatUnit == "minute" || repeatUnit == "hour") {
			val step =
				(if (repeatUnit == "minute") 60_000L else 3_600_000L) * interval.coerceIn(1, 365)
			return at + ((now - at) / step + 1) * step
		}
		val field =
			when (repeatUnit) {
				"minute" -> java.util.Calendar.MINUTE
				"hour" -> java.util.Calendar.HOUR_OF_DAY
				"day" -> java.util.Calendar.DAY_OF_YEAR
				"week" -> java.util.Calendar.WEEK_OF_YEAR
				"month" -> java.util.Calendar.MONTH
				else -> return null
			}
		val anchor = java.util.Calendar.getInstance().apply { timeInMillis = at }
		var count = interval.coerceIn(1, 365)
		var calendar = anchor.clone() as java.util.Calendar
		while (calendar.timeInMillis <= now) {
			calendar = (anchor.clone() as java.util.Calendar).apply { add(field, count) }
			count += interval.coerceIn(1, 365)
		}
		return calendar.timeInMillis
	}
}

@Serializable
data class NoteFile(val name: String, val displayName: String, val mimeType: String, val size: Long) {
	val isPdf: Boolean
		get() = mimeType.substringBefore(';').trim().equals("application/pdf", ignoreCase = true) ||
			displayName.endsWith(".pdf", ignoreCase = true)
}
