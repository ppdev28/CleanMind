package com.example.cleannotes.workspace

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class WorkspaceChange(
	val kind: String,
	val id: String,
	val baseRevision: Long,
	val value: JsonElement? = null,
	val deleted: Boolean = false,
)

@Serializable
internal data class WorkspaceRequest(
	val etag: String? = null,
	val changes: List<WorkspaceChange>,
	val protocol: Int = 1,
)

@Serializable
internal data class RejectedChange(val kind: String, val id: String, val error: String = "")

@Serializable
internal data class RemoteProject(
	val id: String,
	val revision: Long,
	val createdAt: String,
	val updatedAt: String,
	val name: String,
	val description: String = "",
	val columns: List<BoardColumn>,
	val cards: List<BoardCard>,
) {
	fun tracked() = Project(name, description, columns, cards)
		.let { Tracked(id, it, it, revision, createdAt, updatedAt) }
}

@Serializable
internal data class RemoteSheet(
	val id: String,
	val revision: Long,
	val createdAt: String,
	val updatedAt: String,
	val name: String,
	val rows: Int,
	val headerRow: Boolean = true,
	val columns: List<SheetColumn>,
	val cells: Map<String, String> = emptyMap(),
) {
	fun tracked() = Sheet(name, rows, headerRow, columns, cells)
		.let { Tracked(id, it, it, revision, createdAt, updatedAt) }
}

@Serializable
internal data class WorkspaceResponse(
	val scope: String,
	val etag: String,
	val conflicts: Int = 0,
	val rejected: List<RejectedChange> = emptyList(),
	val unchanged: Boolean = false,
	val projects: List<RemoteProject> = emptyList(),
	val sheets: List<RemoteSheet> = emptyList(),
	val documents: List<DocumentItem> = emptyList(),
)

data class WorkspaceResult(val conflicts: Int = 0, val rejected: List<String> = emptyList())

/** Records from another library keep their contents and start over as new ones. */
private fun <T> List<Tracked<T>>.asNew() =
	filterNot { it.deleted }.map { it.copy(synced = null, revision = 0) }

/**
 * Brings [remote] into the records as they are now, given how they were when the request left.
 * What was edited meanwhile stays, with its base moved forward when the web took the sent version.
 */
internal fun <T> merge(
	sent: List<Tracked<T>>,
	now: List<Tracked<T>>,
	remote: List<Tracked<T>>,
	rejected: Set<String> = emptySet(),
): List<Tracked<T>> {
	val before = sent.associateBy { it.id }
	val local = now.associateBy { it.id }
	val remoteIds = remote.mapTo(HashSet()) { it.id }
	val kept = remote.map { incoming ->
		val mine = local[incoming.id] ?: return@map incoming
		val old = before[incoming.id]
		when {
			// Deleted here before the web ever answered that it had been created.
			mine.deleted && mine.revision == 0L -> mine.copy(revision = incoming.revision, synced = incoming.value)
			incoming.id in rejected -> mine
			mine == old -> if (mine.synced == incoming.value && mine.value == incoming.value && mine.revision == incoming.revision)
				mine else incoming
			// Our version was taken: later edits build on it.
			old != null && old.dirty && !old.deleted && incoming.value == old.value ->
				mine.copy(synced = incoming.value, revision = incoming.revision)
			else -> mine
		}
	}
	val onlyHere = now.filter { mine ->
		mine.id !in remoteIds && !mine.deleted &&
			(mine.revision == 0L || mine.id in rejected || mine != before[mine.id])
	}
	return kept + onlyHere
}

/** One round trip with `/api/sync/workspace`. The store keeps every edit until the web answers. */
internal suspend fun WorkspaceStore.exchange(request: (ByteArray) -> ByteArray): WorkspaceResult {
	fun send(etag: String?, changes: List<WorkspaceChange>) =
		WorkspaceJson.decodeFromString<WorkspaceResponse>(
			request(WorkspaceJson.encodeToString(WorkspaceRequest(etag, changes)).encodeToByteArray()).decodeToString()
		)

	if (ready().etag == null) {
		// Revisions only mean something in the library they came from.
		val scope = send(null, emptyList()).scope
		change {
			if (it.scope == scope) it
			else it.copy(scope = scope, projects = it.projects.asNew(), sheets = it.sheets.asNew())
		}
	}
	flush()
	val sent = ready()
	fun <T> changes(kind: String, records: List<Tracked<T>>, encode: (T) -> JsonElement) =
		records.filter { it.dirty && !(it.deleted && it.revision == 0L) }.map {
			WorkspaceChange(kind, it.id, it.revision, if (it.deleted) null else encode(it.value), it.deleted)
		}
	val changes =
		changes("project", sent.projects) { WorkspaceJson.encodeToJsonElement(Project.serializer(), it) } +
			changes("sheet", sent.sheets) { WorkspaceJson.encodeToJsonElement(Sheet.serializer(), it) }
	val answer = send(sent.etag, changes)
	check(answer.scope == sent.scope) { "La biblioteca de la web ha cambiado. Se reintentará después." }
	val rejected = answer.rejected.mapTo(HashSet()) { it.id }
	if (!answer.unchanged) {
		change { now ->
			now.copy(
				etag = answer.etag,
				projects = merge(sent.projects, now.projects, answer.projects.map { it.tracked() }, rejected),
				sheets = merge(sent.sheets, now.sheets, answer.sheets.map { it.tracked() }, rejected),
				documents = answer.documents,
			)
		}
		flush()
	}
	return WorkspaceResult(answer.conflicts, answer.rejected.map { it.error })
}
