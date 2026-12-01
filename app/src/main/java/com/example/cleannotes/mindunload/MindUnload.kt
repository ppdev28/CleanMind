package com.example.cleannotes.mindunload

import com.example.cleannotes.ai.domain.SecureStore
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class UnloadType(val wireName: String, val label: String) {
	TASK("task", "Tareas"),
	PROJECT("project", "Proyectos"),
	IDEA("idea", "Ideas"),
	REMINDER("reminder", "Recordatorios"),
	OPEN_LOOP("open_loop", "Asuntos pendientes"),
	THOUGHT("thought", "Reflexiones"),
	REFERENCE("reference", "Referencias");

	val isTask: Boolean get() = this == TASK || this == REMINDER
}

@Serializable
enum class UnloadPriority(val wireName: String, val label: String) {
	LOW("low", "Baja"),
	NORMAL("normal", "Media"),
	HIGH("high", "Alta"),
}

@Serializable
enum class UnloadDisposition { CREATE, LINK, APPEND }

@Serializable
data class UnloadRelation(
	val id: Int,
	val title: String,
	val createdAt: Long,
	val isTask: Boolean,
	val possibleDuplicate: Boolean = false,
)

@Serializable
data class UnloadItem(
	val id: String,
	val type: UnloadType,
	val title: String,
	val description: String = "",
	val sourceExcerpt: String,
	val tags: List<String> = emptyList(),
	val subtasks: List<String> = emptyList(),
	val priority: UnloadPriority? = null,
	val durationMinutes: Int? = null,
	/** ISO day or local ISO day and time. Only the latter can schedule a reminder. */
	val dueDate: String? = null,
	val dateEvidence: String? = null,
	val dependency: String? = null,
	val requiresClarification: Boolean = false,
	val relations: List<UnloadRelation> = emptyList(),
	val selected: Boolean = true,
	val disposition: UnloadDisposition = UnloadDisposition.CREATE,
	val targetId: Int? = null,
) {
	val target: UnloadRelation? get() = relations.firstOrNull { it.id == targetId }
}

@Serializable
data class UnloadFirstStep(val action: String, val reason: String)

@Serializable
data class UnloadReview(
	val id: String,
	val summary: String? = null,
	val items: List<UnloadItem>,
	val firstStep: UnloadFirstStep? = null,
	val suggestedTags: List<String> = emptyList(),
)

@Serializable
enum class UnloadSaveMode { ORIGINAL, INDIVIDUAL, GROUPED }

@Serializable
data class UnloadBatch(
	val mode: UnloadSaveMode,
	val itemIds: List<String> = emptyList(),
	val includeOriginal: Boolean = false,
)

@Serializable
data class UnloadDraft(
	val id: String = UUID.randomUUID().toString(),
	val text: String = "",
	val review: UnloadReview? = null,
	val pending: UnloadBatch? = null,
) {
	override fun toString() = "UnloadDraft([REDACTED])"
}

@Singleton
class MindUnloadDraftStore @Inject constructor(private val store: SecureStore) {
	suspend fun load(): UnloadDraft =
		store.read(NAME)?.let { Json.decodeFromString<UnloadDraft>(it) } ?: UnloadDraft()

	suspend fun save(draft: UnloadDraft) {
		if (draft.text.isEmpty() && draft.review == null && draft.pending == null) store.delete(NAME)
		else store.write(NAME, Json.encodeToString(draft))
	}

	private companion object {
		const val NAME = "mind_unload_draft_v1"
	}
}
