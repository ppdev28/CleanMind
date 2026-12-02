package com.example.cleannotes.model.blocks

import com.example.cleannotes.model.TextMark
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [textual] types hold characters and keep them when converted into each other. */
@Serializable
enum class BlockType(val textual: Boolean = true) {
	PARAGRAPH,
	HEADING1,
	HEADING2,
	HEADING3,
	BULLET,
	NUMBERED,
	CHECKLIST,
	TOGGLE,
	QUOTE,
	CALLOUT,
	CODE,
	DIVIDER(false),
	IMAGE(false),
	LINK(false),
	NOTE_REFERENCE(false);

	val heading
		get() = this == HEADING1 || this == HEADING2 || this == HEADING3

	/** Types that continue on Enter and leave the list when an empty item is entered. */
	val listItem
		get() = this == BULLET || this == NUMBERED || this == CHECKLIST || this == TOGGLE
}

@Serializable
sealed interface BlockContent {
	@Serializable
	@SerialName("text")
	data class Text(val text: String = "", val marks: List<TextMark> = emptyList()) : BlockContent

	@Serializable @SerialName("divider") data object Divider : BlockContent

	/** [file] is a name inside the app's private image folder, never a path or external address. */
	@Serializable @SerialName("image") data class Image(val file: String) : BlockContent

	@Serializable
	@SerialName("link")
	data class Link(val url: String, val title: String = "") : BlockContent

	/**
	 * [noteId] with [noteCreatedAt] identifies the target: SQLite may reuse the id of a deleted
	 * note. [title] is only the last known name, shown when the target is missing.
	 */
	@Serializable
	@SerialName("note")
	data class NoteReference(val noteId: Int, val noteCreatedAt: Long = 0, val title: String = "") :
		BlockContent
}

@Serializable
data class BlockProperties(
	/** Nesting level. The children of a block are the deeper blocks that follow it. */
	val depth: Int = 0,
	val checked: Boolean = false,
	val collapsed: Boolean = false,
	/** 0 start, 1 end, 2 center, matching the alignment of older documents. */
	val align: Int = 0,
	/** First number of a numbered run that does not start at one. */
	val start: Int? = null,
)

/** One ordered piece of a note. [id] never changes while the block exists. */
@Serializable
data class Block(
	val id: String,
	val type: BlockType = BlockType.PARAGRAPH,
	val content: BlockContent = BlockContent.Text(),
	val properties: BlockProperties = BlockProperties(),
) {
	val text
		get() = (content as? BlockContent.Text)?.text.orEmpty()

	val marks
		get() = (content as? BlockContent.Text)?.marks.orEmpty()

	val depth
		get() = properties.depth

	val checked
		get() = properties.checked

	val collapsed
		get() = type == BlockType.TOGGLE && properties.collapsed

	/** A text block with nothing written in it. */
	val isBlank
		get() = type.textual && text.isBlank()

	fun withText(text: String, marks: List<TextMark> = this.marks) =
		copy(content = BlockContent.Text(text, Marks.normalize(marks, text.length)))

	fun withDepth(depth: Int) =
		if (depth == this.depth) this else copy(properties = properties.copy(depth = depth))
}

fun newBlockId() = UUID.randomUUID().toString()

fun textBlock(
	text: String = "",
	type: BlockType = BlockType.PARAGRAPH,
	marks: List<TextMark> = emptyList(),
	depth: Int = 0,
	checked: Boolean = false,
	id: String = newBlockId(),
) =
	Block(
		id,
		type,
		BlockContent.Text(text, Marks.normalize(marks, text.length)),
		BlockProperties(depth = depth, checked = checked),
	)

fun dividerBlock(depth: Int = 0, id: String = newBlockId()) =
	Block(id, BlockType.DIVIDER, BlockContent.Divider, BlockProperties(depth = depth))

fun imageBlock(file: String, id: String = newBlockId()) =
	Block(id, BlockType.IMAGE, BlockContent.Image(file))

fun linkBlock(url: String, title: String = "", id: String = newBlockId()) =
	Block(id, BlockType.LINK, BlockContent.Link(url, title))

fun referenceBlock(noteId: Int, createdAt: Long, title: String, id: String = newBlockId()) =
	Block(id, BlockType.NOTE_REFERENCE, BlockContent.NoteReference(noteId, createdAt, title))
