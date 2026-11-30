package com.example.cleannotes.ai.domain

import com.example.cleannotes.model.blocks.BlockEdit

/**
 * A change the model asked for. It is only data: nothing is written until the user confirms it, and
 * [destructive] changes are confirmed twice.
 */
sealed interface AIAction {
	/** The existing item being changed, or null when something new is created. */
	val targetId: Int?
		get() = null

	/** Every note or task whose stored content this change touches. */
	val affected: Set<Int>
		get() = setOfNotNull(targetId)

	/** True when confirming it loses something the user wrote or organised. */
	val destructive: Boolean
		get() = false

	data class CreateNote(
		val title: String,
		val text: String = "",
		val folder: String? = null,
		val checklist: List<String> = emptyList(),
		val tags: List<String> = emptyList(),
	) : AIAction

	/** A task is the app's reminder: a title, optional details and an optional notification. */
	data class CreateTask(
		val title: String,
		val details: String = "",
		val dueAt: Long? = null,
		val repeat: String = "none",
	) : AIAction

	/**
	 * Null leaves a field as it is; an empty subtitle, icon or tag list clears it. Body text is only
	 * appended here: [EditContent] changes what is already written.
	 */
	data class UpdateNote(
		override val targetId: Int,
		val title: String? = null,
		val subtitle: String? = null,
		val appendText: String? = null,
		val tags: List<String>? = null,
		val icon: String? = null,
	) : AIAction

	/** Rewrites, adds, moves or removes blocks of a note. */
	data class EditContent(override val targetId: Int, val edits: List<BlockEdit>) : AIAction {
		override val destructive
			get() = edits.any { it.op == BlockEdit.Op.DELETE }
	}

	/** Removes a note or task for good, only while it is still as [fingerprint] describes it. */
	data class DeleteItem(override val targetId: Int, val fingerprint: Int, val isTask: Boolean) :
		AIAction {
		override val destructive
			get() = true
	}

	/** A date on a plain note gives it a reminder. [details] belongs to reminders only. */
	data class UpdateTask(
		override val targetId: Int,
		val title: String? = null,
		val dueAt: Long? = null,
		val clearDue: Boolean = false,
		val details: String? = null,
		val repeat: String? = null,
	) : AIAction

	/** [reopen] makes a completed task pending again. */
	data class CompleteTask(override val targetId: Int, val reopen: Boolean = false) : AIAction

	data class AddSubtasks(override val targetId: Int, val steps: List<String>) : AIAction

	/** A null folder takes the note out of its folder; an unknown name creates the folder. */
	data class MoveToFolder(override val targetId: Int, val folder: String?) : AIAction

	data class SetPinned(override val targetId: Int, val pinned: Boolean) : AIAction

	data class CreateFolder(val name: String) : AIAction

	data class RenameFolder(val folder: String, val newName: String) : AIAction

	/** The notes of the folder are kept, without a folder. */
	data class DeleteFolder(val folder: String, val notes: Int) : AIAction {
		override val destructive
			get() = true
	}

	/** Renames a tag in the notes that carry it; a null [newName] removes it from them. */
	data class RenameTag(val tag: String, val newName: String?, val noteIds: List<Int>) : AIAction {
		override val affected
			get() = noteIds.toSet()

		override val destructive
			get() = newName == null
	}
}

enum class ProposalStatus {
	PENDING,
	EXECUTING,
	DONE,
	FAILED,
}

data class ActionProposal(
	/** Identifies this proposal so that it can be applied at most once. */
	val id: String,
	val action: AIAction,
	val targetTitle: String? = null,
	val warning: String? = null,
	val selected: Boolean = true,
	val status: ProposalStatus = ProposalStatus.PENDING,
	val error: String? = null,
	val resultNoteId: Int? = null,
) {
	val open
		get() = status == ProposalStatus.PENDING || status == ProposalStatus.FAILED
}
