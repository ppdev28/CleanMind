package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.ActionProposal
import com.example.cleannotes.ai.tools.Workspace
import com.example.cleannotes.ai.tools.titleKey
import com.example.cleannotes.model.isPendingTask
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Changes already applied while the app is running, to warn when a retry proposes them again. */
@Singleton
class AppliedActions @Inject constructor() {
	private val actions = LinkedHashSet<AIAction>()

	@Synchronized
	fun add(action: AIAction) {
		actions += action
		if (actions.size > 200) actions.remove(actions.first())
	}

	@Synchronized operator fun contains(action: AIAction) = action in actions
}

/** Turns a requested change into something to review. Likely duplicates start unselected. */
class ProposalFactory @Inject constructor(private val applied: AppliedActions) {
	fun create(action: AIAction, workspace: Workspace, selected: Boolean = true): ActionProposal {
		val warning =
			when {
				action in applied -> "Ya aplicaste este mismo cambio."
				action is AIAction.CreateNote &&
					workspace.notes.any {
						!it.isReminder && titleKey(it.title) == titleKey(action.title)
					} -> "Ya existe una nota con este título."
				action is AIAction.CreateTask &&
					workspace.notes.any {
						it.isPendingTask && titleKey(it.title) == titleKey(action.title)
					} -> "Ya hay una tarea pendiente con este título."
				else -> null
			}
		return ActionProposal(
			id = UUID.randomUUID().toString(),
			action = action,
			targetTitle = workspace.find(action.targetId)?.title,
			warning = warning,
			selected = selected && warning == null,
		)
	}
}
