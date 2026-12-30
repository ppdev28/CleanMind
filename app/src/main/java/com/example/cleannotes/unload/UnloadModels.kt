package com.example.cleannotes.unload

import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

internal const val UNLOAD_PROTOCOL = 1

internal val UnloadJson = Json {
	ignoreUnknownKeys = true
	encodeDefaults = true
	explicitNulls = false
	coerceInputValues = true
}

fun normalizeThoughtText(text: String): String =
	Normalizer.normalize(text, Normalizer.Form.NFC)
		.trim()
		.replace(Regex("\\s+"), " ")
		.lowercase()

fun contentHashOf(text: String): String {
	val digest = MessageDigest.getInstance("SHA-256")
		.digest(normalizeThoughtText(text).toByteArray(Charsets.UTF_8))
	return digest.joinToString("") { "%02x".format(it) }
}

@Serializable
data class UnloadSession(
	val id: String,
	val title: String = "",
	val status: String = "open",
	val source: String = "android",
	val createdAt: String = "",
	val updatedAt: String = "",
	val revision: Int = 1,
	val deleted: Boolean = false,
	val baseRevision: Int? = null,
)

@Serializable
data class UnloadThought(
	val id: String,
	val sessionId: String,
	val operationId: String = id,
	val text: String,
	val originalText: String = text,
	val inputMode: String = "text",
	val sourceDevice: String = "android",
	val contentHash: String = contentHashOf(text),
	val status: String = "captured",
	val createdAt: String = "",
	val updatedAt: String = "",
	val revision: Int = 1,
	val deleted: Boolean = false,
	val baseRevision: Int? = null,
)

@Serializable
data class UnloadCluster(
	val id: String = "",
	val label: String = "",
	val theme: String = "",
	val thoughtIds: List<String> = emptyList(),
	val kind: String = "note",
)

@Serializable
data class UnloadConnection(
	val id: String = "",
	val fromThoughtId: String = "",
	val toThoughtId: String = "",
	val reason: String = "",
)

@Serializable
data class UnloadDuplicate(
	val id: String = "",
	val hash: String = "",
	val thoughtIds: List<String> = emptyList(),
	val reason: String = "",
)

/** Accepts both JSON strings (UUIDs) and JSON numbers (integer note IDs) as a string ID. */
internal object FlexibleIdSerializer : KSerializer<String> {
	override val descriptor: SerialDescriptor =
		PrimitiveSerialDescriptor("FlexibleId", PrimitiveKind.STRING)

	override fun deserialize(decoder: Decoder): String =
		if (decoder is JsonDecoder) {
			val element = decoder.decodeJsonElement()
			(element as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content.orEmpty()
		} else {
			decoder.decodeString()
		}

	override fun serialize(encoder: Encoder, value: String) {
		encoder.encodeString(value)
	}
}

@Serializable
data class UnloadTargetRef(
	val type: String = "",
	@Serializable(with = FlexibleIdSerializer::class) val id: String = "",
	val projectId: String? = null,
	val title: String = "",
)

@Serializable
data class UnloadProposal(
	val id: String = "",
	val kind: String = "note",
	val title: String = "",
	val body: String = "",
	val thoughtIds: List<String> = emptyList(),
	val folderName: String = "",
	val due: String = "",
	val status: String = "pending",
	val targetRef: UnloadTargetRef? = null,
)

@Serializable
data class UnloadAnalysis(
	val id: String = "",
	val sessionId: String = "",
	val provider: String = "",
	val model: String = "",
	val status: String = "ready",
	val summary: String = "",
	val clusters: List<UnloadCluster> = emptyList(),
	val connections: List<UnloadConnection> = emptyList(),
	val duplicates: List<UnloadDuplicate> = emptyList(),
	val proposals: List<UnloadProposal> = emptyList(),
	val clarifications: List<String> = emptyList(),
	val baseThoughtsHash: String = "",
	val createdAt: String = "",
)

@Serializable
data class UnloadAiInfo(
	val configured: Boolean = false,
	val enabled: Boolean = false,
	val model: String? = null,
	val provider: String? = null,
)

@Serializable
data class UnloadConflict(
	val type: String = "",
	val id: String = "",
	val serverRevision: Int = 0,
)

@Serializable
data class UnloadSyncRequest(
	val protocol: Int = UNLOAD_PROTOCOL,
	val sessions: List<UnloadSession> = emptyList(),
	val thoughts: List<UnloadThought> = emptyList(),
)

@Serializable
data class UnloadSyncResponse(
	val protocol: Int = UNLOAD_PROTOCOL,
	val revision: Int = 1,
	val pendingCount: Int = 0,
	val sessions: List<UnloadSession> = emptyList(),
	val thoughts: List<UnloadThought> = emptyList(),
	val analyses: List<UnloadAnalysis> = emptyList(),
	val duplicates: List<UnloadDuplicate> = emptyList(),
	val conflicts: List<UnloadConflict> = emptyList(),
	val ai: UnloadAiInfo = UnloadAiInfo(),
)

@Serializable
data class UnloadCaptureRequest(
	val operationId: String,
	val text: String,
	val inputMode: String = "text",
	val sourceDevice: String = "android",
	val sessionId: String? = null,
	val createdAt: String? = null,
)

@Serializable
data class UnloadCaptureResponse(
	val thought: UnloadThought,
	val session: UnloadSession,
	val duplicate: Boolean = false,
	val replayed: Boolean = false,
	val pendingCount: Int = 0,
)

@Serializable
data class UnloadOrganizeRequest(
	val prompt: String? = null,
)

@Serializable
data class UnloadOrganizeResponse(
	val analysis: UnloadAnalysis,
	val session: UnloadSession? = null,
	val pendingCount: Int? = null,
)

@Serializable
data class UnloadApplyProposalRequest(
	val action: String,
	val kind: String? = null,
	val title: String? = null,
	val body: String? = null,
	val folderName: String? = null,
	val due: String? = null,
	val projectId: String? = null,
)

@Serializable
data class UnloadApplyProposalResponse(
	val proposal: UnloadProposal,
	val targetRef: UnloadTargetRef? = null,
	val alreadyApplied: Boolean = false,
	val pendingCount: Int? = null,
)

@Serializable
data class UnloadSnapshot(
	val revision: Int = 1,
	val pendingCount: Int = 0,
	val sessions: List<UnloadSession> = emptyList(),
	val thoughts: List<UnloadThought> = emptyList(),
	val analyses: List<UnloadAnalysis> = emptyList(),
	val duplicates: List<UnloadDuplicate> = emptyList(),
	val ai: UnloadAiInfo = UnloadAiInfo(),
	val activeSessionId: String? = null,
	val dirtySessionIds: Set<String> = emptySet(),
	val dirtyThoughtIds: Set<String> = emptySet(),
	val lastSyncedAt: String? = null,
)

data class AddThoughtResult(
	val thought: UnloadThought,
	val session: UnloadSession,
	val duplicate: Boolean,
	val replayed: Boolean,
	val pendingCount: Int,
)
