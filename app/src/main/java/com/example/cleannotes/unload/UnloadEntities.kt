package com.example.cleannotes.unload

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

@Entity(tableName = "unload_meta")
data class UnloadMetaEntity(
	@PrimaryKey val id: Int = 1,
	val revision: Int = 1,
	val activeSessionId: String? = null,
	val aiConfigured: Boolean = false,
	val aiEnabled: Boolean = false,
	val aiModel: String? = null,
	val aiProvider: String? = null,
	val lastSyncedAt: String? = null,
	val migratedFromJson: Boolean = false,
) {
	fun toAiInfo() = UnloadAiInfo(
		configured = aiConfigured,
		enabled = aiEnabled,
		model = aiModel,
		provider = aiProvider,
	)
}

@Entity(
	tableName = "unload_session",
	indices = [Index(value = ["deleted", "status", "updatedAt"])],
)
data class UnloadSessionEntity(
	@PrimaryKey val id: String,
	val title: String = "",
	val status: String = "open",
	val source: String = "android",
	val createdAt: String = "",
	val updatedAt: String = "",
	val revision: Int = 1,
	val deleted: Boolean = false,
	val baseRevision: Int? = null,
	val dirty: Boolean = false,
) {
	fun toModel() = UnloadSession(
		id = id,
		title = title,
		status = status,
		source = source,
		createdAt = createdAt,
		updatedAt = updatedAt,
		revision = revision,
		deleted = deleted,
		baseRevision = baseRevision,
	)
}

fun UnloadSession.toEntity(dirty: Boolean) = UnloadSessionEntity(
	id = id,
	title = title,
	status = status,
	source = source,
	createdAt = createdAt,
	updatedAt = updatedAt,
	revision = revision,
	deleted = deleted,
	baseRevision = baseRevision,
	dirty = dirty,
)

@Entity(
	tableName = "unload_thought",
	indices = [
		Index(value = ["sessionId", "deleted"]),
		Index(value = ["operationId"], unique = true),
		Index(value = ["contentHash"]),
		Index(value = ["deleted", "status"]),
	],
)
data class UnloadThoughtEntity(
	@PrimaryKey val id: String,
	val sessionId: String,
	val operationId: String,
	val text: String,
	val originalText: String,
	val inputMode: String = "text",
	val sourceDevice: String = "android",
	val contentHash: String,
	val status: String = "captured",
	val createdAt: String = "",
	val updatedAt: String = "",
	val revision: Int = 1,
	val deleted: Boolean = false,
	val baseRevision: Int? = null,
	val dirty: Boolean = false,
) {
	fun toModel() = UnloadThought(
		id = id,
		sessionId = sessionId,
		operationId = operationId,
		text = text,
		originalText = originalText,
		inputMode = inputMode,
		sourceDevice = sourceDevice,
		contentHash = contentHash,
		status = status,
		createdAt = createdAt,
		updatedAt = updatedAt,
		revision = revision,
		deleted = deleted,
		baseRevision = baseRevision,
	)
}

fun UnloadThought.toEntity(dirty: Boolean) = UnloadThoughtEntity(
	id = id,
	sessionId = sessionId,
	operationId = operationId.ifBlank { id },
	text = text,
	originalText = originalText.ifBlank { text },
	inputMode = inputMode,
	sourceDevice = sourceDevice,
	contentHash = contentHash.ifBlank { contentHashOf(text) },
	status = status,
	createdAt = createdAt,
	updatedAt = updatedAt,
	revision = revision,
	deleted = deleted,
	baseRevision = baseRevision,
	dirty = dirty,
)

@Entity(
	tableName = "unload_analysis",
	indices = [Index(value = ["sessionId", "createdAt"])],
)
data class UnloadAnalysisEntity(
	@PrimaryKey val id: String,
	val sessionId: String,
	val provider: String = "",
	val model: String = "",
	val status: String = "ready",
	val summary: String = "",
	val clustersJson: String = "[]",
	val connectionsJson: String = "[]",
	val duplicatesJson: String = "[]",
	val clarificationsJson: String = "[]",
	val baseThoughtsHash: String = "",
	val createdAt: String = "",
) {
	fun toModel(proposals: List<UnloadProposalEntity>): UnloadAnalysis = UnloadAnalysis(
		id = id,
		sessionId = sessionId,
		provider = provider,
		model = model,
		status = status,
		summary = summary,
		clusters = runCatching {
			UnloadJson.decodeFromString(ListSerializer(UnloadCluster.serializer()), clustersJson)
		}.getOrDefault(emptyList()),
		connections = runCatching {
			UnloadJson.decodeFromString(ListSerializer(UnloadConnection.serializer()), connectionsJson)
		}.getOrDefault(emptyList()),
		duplicates = runCatching {
			UnloadJson.decodeFromString(ListSerializer(UnloadDuplicate.serializer()), duplicatesJson)
		}.getOrDefault(emptyList()),
		proposals = proposals.sortedBy { it.position }.map { it.toModel() },
		clarifications = runCatching {
			UnloadJson.decodeFromString(ListSerializer(String.serializer()), clarificationsJson)
		}.getOrDefault(emptyList()),
		baseThoughtsHash = baseThoughtsHash,
		createdAt = createdAt,
	)
}

fun UnloadAnalysis.toEntity() = UnloadAnalysisEntity(
	id = id,
	sessionId = sessionId,
	provider = provider,
	model = model,
	status = status,
	summary = summary,
	clustersJson = UnloadJson.encodeToString(ListSerializer(UnloadCluster.serializer()), clusters),
	connectionsJson = UnloadJson.encodeToString(ListSerializer(UnloadConnection.serializer()), connections),
	duplicatesJson = UnloadJson.encodeToString(ListSerializer(UnloadDuplicate.serializer()), duplicates),
	clarificationsJson = UnloadJson.encodeToString(ListSerializer(String.serializer()), clarifications),
	baseThoughtsHash = baseThoughtsHash,
	createdAt = createdAt,
)

@Entity(
	tableName = "unload_proposal",
	foreignKeys = [
		ForeignKey(
			entity = UnloadAnalysisEntity::class,
			parentColumns = ["id"],
			childColumns = ["analysisId"],
			onDelete = ForeignKey.CASCADE,
		)
	],
	indices = [Index(value = ["analysisId", "position"])],
)
data class UnloadProposalEntity(
	@PrimaryKey val id: String,
	val analysisId: String,
	val position: Int,
	val kind: String = "note",
	val title: String = "",
	val body: String = "",
	val thoughtIdsJson: String = "[]",
	val folderName: String = "",
	val due: String = "",
	val status: String = "pending",
	val targetRefJson: String? = null,
) {
	fun toModel() = UnloadProposal(
		id = id,
		kind = kind,
		title = title,
		body = body,
		thoughtIds = runCatching {
			UnloadJson.decodeFromString(ListSerializer(String.serializer()), thoughtIdsJson)
		}.getOrDefault(emptyList()),
		folderName = folderName,
		due = due,
		status = status,
		targetRef = targetRefJson?.let { raw ->
			runCatching { UnloadJson.decodeFromString<UnloadTargetRef>(raw) }.getOrNull()
		},
	)
}

fun UnloadProposal.toEntity(analysisId: String, position: Int) = UnloadProposalEntity(
	id = id,
	analysisId = analysisId,
	position = position,
	kind = kind,
	title = title,
	body = body,
	thoughtIdsJson = UnloadJson.encodeToString(ListSerializer(String.serializer()), thoughtIds),
	folderName = folderName,
	due = due,
	status = status,
	targetRefJson = targetRef?.let { UnloadJson.encodeToString(UnloadTargetRef.serializer(), it) },
)
