package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIUsage
import com.example.cleannotes.ai.domain.ActionProposal

/**
 * [ASK] converses with tools; the others are one focused request. [EDIT] transforms content chosen
 * in the editor.
 */
enum class AIMode {
	ASK,
	BRAIN_DUMP,
	BREAKDOWN,
	PLAN_DAY,
	PRIORITIZE,
	SUMMARIZE,
	EDIT,
	STUDY_OUTLINE,
}

data class AICommand(
	val prompt: String,
	val screen: AIScreenContext = AIScreenContext(),
	val mode: AIMode = AIMode.ASK,
	/** Longest step the user wants when breaking something down. */
	val stepMinutes: Int = 15,
	/** The content of an [AIMode.EDIT] request. */
	val edit: EditorRequest? = null,
	val studyNotebook: com.example.cleannotes.study.StudyNotebook? = null,
) {
	override fun toString() = "AICommand(mode=$mode, prompt=[REDACTED])"
}

/** An existing item found while answering, which the user can open. */
data class AIReference(val noteId: Int, val title: String, val isTask: Boolean)

data class AIOutcome(
	val text: String = "",
	val proposals: List<ActionProposal> = emptyList(),
	val references: List<AIReference> = emptyList(),
	val usage: AIUsage = AIUsage(),
	val notice: String? = null,
	val draft: EditorDraft? = null,
	val studyDraft: com.example.cleannotes.study.StudyOutline? = null,
)

sealed interface AIUpdate {
	/** The whole answer received so far. */
	data class Text(val text: String) : AIUpdate

	data class Activity(val label: String) : AIUpdate

	data class Finished(val outcome: AIOutcome) : AIUpdate

	/** [partial] keeps what was already received; its proposals still need confirmation. */
	data class Failed(val kind: AIErrorKind, val partial: AIOutcome) : AIUpdate
}
