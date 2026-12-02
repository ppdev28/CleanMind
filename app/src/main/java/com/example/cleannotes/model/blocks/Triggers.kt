package com.example.cleannotes.model.blocks

/** An open "/" or "@" menu: the symbol at [start] and what has been typed after it. */
data class Trigger(val symbol: Char, val blockId: String, val start: Int, val query: String = "") {
	/** First index after the text the menu will replace. */
	val end
		get() = start + 1 + query.length
}

/** [remove] characters of typed markup become a block of [type]. */
data class Shortcut(
	val type: BlockType,
	val remove: Int,
	val checked: Boolean = false,
	val start: Int? = null,
)

/**
 * What typing means. Both Markdown shortcuts and menus react only to what is being written, never to
 * text that was already there or was pasted.
 */
object Triggers {
	const val SLASH = '/'
	const val MENTION = '@'

	/** Call after a space was typed just before [cursor] in a paragraph. */
	fun shortcut(text: String, cursor: Int): Shortcut? {
		if (cursor !in 1..text.length || text[cursor - 1] != ' ') return null
		return when (val prefix = text.substring(0, cursor - 1)) {
			"#" -> Shortcut(BlockType.HEADING1, cursor)
			"##" -> Shortcut(BlockType.HEADING2, cursor)
			"###" -> Shortcut(BlockType.HEADING3, cursor)
			"-",
			"*",
			"+" -> Shortcut(BlockType.BULLET, cursor)
			"[]",
			"[ ]" -> Shortcut(BlockType.CHECKLIST, cursor)
			"[x]" -> Shortcut(BlockType.CHECKLIST, cursor, checked = true)
			">" -> Shortcut(BlockType.QUOTE, cursor)
			else -> {
				val number =
					Regex("(\\d{1,3})\\.").matchEntire(prefix)?.groupValues?.get(1)?.toInt()
				number?.let {
					Shortcut(BlockType.NUMBERED, cursor, start = it.takeIf { value -> value != 1 })
				}
			}
		}
	}

	/** Markup that needs no space: a separator and a code fence. */
	fun instantShortcut(text: String, cursor: Int): BlockType? =
		when {
			cursor != text.length -> null
			text == "---" -> BlockType.DIVIDER
			text == "```" -> BlockType.CODE
			else -> null
		}

	/**
	 * True when the symbol just typed before [cursor] starts a word. Addresses, paths and mail
	 * addresses, where it follows other characters, open nothing.
	 */
	fun opens(text: String, cursor: Int, symbol: Char): Boolean {
		if (cursor !in 1..text.length || text[cursor - 1] != symbol) return false
		val before = text.getOrNull(cursor - 2) ?: return true
		return before.isWhitespace() || symbol == MENTION && before in "([{¿¡\""
	}

	/** The query so far, or null when what is written no longer asks for the menu. */
	fun query(text: String, trigger: Trigger, cursor: Int): String? {
		if (text.getOrNull(trigger.start) != trigger.symbol) return null
		if (cursor <= trigger.start || cursor > text.length) return null
		val query = text.substring(trigger.start + 1, cursor)
		val limit = if (trigger.symbol == SLASH) 24 else 48
		return query.takeIf {
			it.length <= limit &&
				'\n' !in it &&
				!it.startsWith(' ') &&
				"  " !in it &&
				trigger.symbol !in it
		}
	}
}
