package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIUsage
import com.example.cleannotes.ai.domain.ActionProposal

data class AICommand(
	val prompt: String,
	val screen: AIScreenContext = AIScreenContext(),
) {
	override fun toString() = "AICommand(screen=${screen.screen}, prompt=[REDACTED])"
}

/** An existing item found while answering, which the user can open. */
data class AIReference(val noteId: Int, val title: String, val isTask: Boolean)

data class AIOutcome(
	val text: String = "",
	val proposals: List<ActionProposal> = emptyList(),
	val references: List<AIReference> = emptyList(),
	val usage: AIUsage = AIUsage(),
	val notice: String? = null,
)

sealed interface AIUpdate {
	/** The whole answer received so far. */
	data class Text(val text: String) : AIUpdate

	data class Activity(val label: String) : AIUpdate

	data class Finished(val outcome: AIOutcome) : AIUpdate

	/** [partial] keeps what was already received; its proposals still need confirmation. */
	data class Failed(val kind: AIErrorKind, val partial: AIOutcome) : AIUpdate
}
