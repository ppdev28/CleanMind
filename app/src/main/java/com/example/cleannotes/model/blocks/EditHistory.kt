package com.example.cleannotes.model.blocks

/**
 * Undo and redo for the current editing session only: it lives in memory and is never stored.
 * Consecutive changes sharing a key within [window] milliseconds form a single step.
 */
class EditHistory<T>(private val limit: Int = 100, private val window: Long = 1_200) {
	private val undo = ArrayDeque<T>()
	private val redo = ArrayDeque<T>()
	private var lastKey: String? = null
	private var lastAt = 0L

	val canUndo
		get() = undo.isNotEmpty()

	val canRedo
		get() = redo.isNotEmpty()

	/** Call with the state that exists before a change. */
	fun record(before: T, key: String? = null, now: Long = 0) {
		redo.clear()
		val joins = key != null && key == lastKey && now - lastAt in 0 until window
		lastKey = key
		lastAt = now
		if (joins) return
		undo.addLast(before)
		if (undo.size > limit) undo.removeFirst()
	}

	/** The next change starts a new step. */
	fun seal() {
		lastKey = null
	}

	fun undo(current: T): T? {
		val previous = undo.removeLastOrNull() ?: return null
		redo.addLast(current)
		seal()
		return previous
	}

	fun redo(current: T): T? {
		val next = redo.removeLastOrNull() ?: return null
		undo.addLast(current)
		seal()
		return next
	}
}
