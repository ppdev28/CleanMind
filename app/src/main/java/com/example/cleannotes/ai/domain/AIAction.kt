package com.example.cleannotes.ai.domain

/**
 * A change the model asked for. It is only data: nothing is written until the user confirms it. There
 * is deliberately no delete action.
 */
sealed interface AIAction {
	/** The existing item being changed, or null when something new is created. */
	val targetId: Int?
		get() = null

	data class CreateNote(
		val title: String,
		val text: String = "",
		val folder: String? = null,
		val checklist: List<String> = emptyList(),
	) : AIAction

	/** A task is the app's reminder: a title, optional details and an optional notification. */
	data class CreateTask(
		val title: String,
		val details: String = "",
		val dueAt: Long? = null,
		val repeat: String = "none",
	) : AIAction

	/** Body text is only ever appended, so existing formatting and content are never replaced. */
	data class UpdateNote(
		override val targetId: Int,
		val title: String? = null,
		val subtitle: String? = null,
		val appendText: String? = null,
	) : AIAction

	data class UpdateTask(
		override val targetId: Int,
		val title: String? = null,
		val dueAt: Long? = null,
		val clearDue: Boolean = false,
	) : AIAction

	data class CompleteTask(override val targetId: Int) : AIAction

	data class AddSubtasks(override val targetId: Int, val steps: List<String>) : AIAction

	/** A null folder takes the note out of its folder; an unknown name creates the folder. */
	data class MoveToFolder(override val targetId: Int, val folder: String?) : AIAction

	data class SetPinned(override val targetId: Int, val pinned: Boolean) : AIAction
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
