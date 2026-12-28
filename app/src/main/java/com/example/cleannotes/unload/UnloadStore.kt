package com.example.cleannotes.unload

import android.content.Context
import android.util.AtomicFile
import com.example.cleannotes.workspace.isoNow
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Atomic JSON store for Mind Unload sessions, thoughts, and analyses.
 * Stored in `noBackupFilesDir/unload.json` so Room schema v6 stays untouched.
 */
@Singleton
class UnloadStore internal constructor(
	private val file: File,
	private val scope: CoroutineScope,
) {
	@Inject
	constructor(@ApplicationContext context: Context) : this(
		File(context.noBackupFilesDir, "unload.json"),
		CoroutineScope(SupervisorJob() + Dispatchers.IO),
	)

	private val current = MutableStateFlow<UnloadSnapshot?>(null)
	private val _pendingCount = MutableStateFlow(0)
	private val pendingWrites = Channel<Unit>(Channel.CONFLATED)
	private val writing = Mutex()
	private var written: UnloadSnapshot? = null
	private val localEdits = MutableSharedFlow<Unit>(
		extraBufferCapacity = 1,
		onBufferOverflow = BufferOverflow.DROP_OLDEST,
	)

	val state: StateFlow<UnloadSnapshot> = MutableStateFlow(UnloadSnapshot()).also { flow ->
		scope.launch {
			current.filterNotNull().collect { snapshot ->
				flow.value = snapshot
				_pendingCount.value = snapshot.pendingCount
			}
		}
	}.asStateFlow()

	val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

	val edits: Flow<Unit> = localEdits

	private val _writeFailed = MutableStateFlow(false)
	val writeFailed: StateFlow<Boolean> = _writeFailed.asStateFlow()

	init {
		scope.launch {
			val loaded = load()
			current.value = loaded
			_pendingCount.value = loaded.pendingCount
			for (request in pendingWrites) {
				runCatching { save() }.also { _writeFailed.value = it.isFailure }
			}
		}
	}

	suspend fun ready(): UnloadSnapshot = current.filterNotNull().first()

	private fun load(): UnloadSnapshot {
		val text = try {
			AtomicFile(file).openRead().use { it.readBytes().decodeToString() }
		} catch (_: FileNotFoundException) {
			return UnloadSnapshot()
		}
		return runCatching {
			val decoded = UnloadJson.decodeFromString<UnloadSnapshot>(text)
			recomputeDerived(decoded)
		}.getOrElse {
			runCatching {
				file.copyTo(
					File(file.parentFile, "unload-${System.currentTimeMillis()}.damaged"),
					overwrite = true,
				)
			}
			UnloadSnapshot()
		}
	}

	private suspend fun save() = withContext(Dispatchers.IO) {
		writing.withLock {
			val snapshot = current.value ?: return@withLock
			if (snapshot === written) return@withLock
			file.parentFile?.mkdirs()
			val bytes = UnloadJson.encodeToString(snapshot).encodeToByteArray()
			val target = AtomicFile(file)
			val out = target.startWrite()
			try {
				out.write(bytes)
				target.finishWrite(out)
				written = snapshot
			} catch (e: Exception) {
				target.failWrite(out)
				throw e
			}
		}
	}

	suspend fun flush() {
		ready()
		save()
	}

	private fun mutate(
		emitEdit: Boolean = true,
		transform: (UnloadSnapshot) -> UnloadSnapshot,
	): UnloadSnapshot {
		while (true) {
			val before = current.value ?: UnloadSnapshot()
			val after = recomputeDerived(transform(before))
			if (after == before) return before
			if (current.compareAndSet(before, after)) {
				_pendingCount.value = after.pendingCount
				pendingWrites.trySend(Unit)
				if (emitEdit) localEdits.tryEmit(Unit)
				return after
			}
			if (current.value == null) {
				current.compareAndSet(null, after)
				_pendingCount.value = after.pendingCount
				pendingWrites.trySend(Unit)
				if (emitEdit) localEdits.tryEmit(Unit)
				return after
			}
		}
	}

	private fun recomputeDerived(snapshot: UnloadSnapshot): UnloadSnapshot {
		val openSessionIds = snapshot.sessions
			.filter { !it.deleted && it.status != "archived" }
			.map { it.id }
			.toSet()
		val count = snapshot.thoughts.count { t ->
			!t.deleted &&
				t.status == "captured" &&
				(openSessionIds.isEmpty() || t.sessionId in openSessionIds)
		}
		val duplicates = detectDeterministicDuplicates(snapshot.thoughts)
		val activeId = snapshot.activeSessionId
			?.takeIf { id -> snapshot.sessions.any { it.id == id && !it.deleted } }
			?: snapshot.sessions
				.filter { !it.deleted && it.status != "archived" }
				.maxByOrNull { it.updatedAt }
				?.id
		return snapshot.copy(
			pendingCount = count,
			duplicates = duplicates,
			activeSessionId = activeId,
		)
	}

	suspend fun createSession(title: String = "", source: String = "android"): UnloadSession {
		ready()
		val now = isoNow()
		val created = UnloadSession(
			id = UUID.randomUUID().toString(),
			title = title.trim().take(120),
			status = "open",
			source = source,
			createdAt = now,
			updatedAt = now,
			revision = 1,
			deleted = false,
		)
		mutate { snapshot ->
			snapshot.copy(
				sessions = listOf(created) + snapshot.sessions,
				activeSessionId = created.id,
				dirtySessionIds = snapshot.dirtySessionIds + created.id,
				revision = snapshot.revision + 1,
			)
		}
		return created
	}

	suspend fun selectSession(sessionId: String) {
		ready()
		mutate(emitEdit = false) { snapshot ->
			if (snapshot.sessions.any { it.id == sessionId && !it.deleted }) {
				snapshot.copy(activeSessionId = sessionId)
			} else {
				snapshot
			}
		}
	}

	suspend fun addThought(
		text: String,
		inputMode: String = "text",
		sourceDevice: String = "android",
		operationId: String = UUID.randomUUID().toString(),
		sessionId: String? = null,
	): AddThoughtResult {
		ready()
		val cleanText = text.replace("\r\n", "\n").trim().take(8000)
		require(cleanText.isNotEmpty()) { "Escribe un pensamiento antes de guardarlo." }
		val normalizedMode = if (inputMode in setOf("text", "voice", "watch")) inputMode else "text"

		var result: AddThoughtResult? = null
		mutate { snapshot ->
			val existing = snapshot.thoughts.firstOrNull { it.operationId == operationId }
			if (existing != null) {
				val existingSession = snapshot.sessions.firstOrNull { it.id == existing.sessionId }
					?: UnloadSession(id = existing.sessionId)
				result = AddThoughtResult(
					thought = existing,
					session = existingSession,
					duplicate = false,
					replayed = true,
					pendingCount = snapshot.pendingCount,
				)
				return@mutate snapshot
			}

			val now = isoNow()
			var nextSessions = snapshot.sessions
			var nextDirtySessions = snapshot.dirtySessionIds
			val targetSession = sessionId
				?.let { id -> snapshot.sessions.firstOrNull { it.id == id && !it.deleted } }
				?: snapshot.activeSessionId
					?.let { id -> snapshot.sessions.firstOrNull { it.id == id && !it.deleted && it.status == "open" } }
				?: snapshot.sessions
					.filter { !it.deleted && it.status == "open" }
					.maxByOrNull { it.updatedAt }
				?: run {
					val created = UnloadSession(
						id = UUID.randomUUID().toString(),
						title = "",
						status = "open",
						source = when (normalizedMode) {
							"watch" -> "watch"
							"voice" -> "voice"
							else -> "android"
						},
						createdAt = now,
						updatedAt = now,
						revision = 1,
						deleted = false,
					)
					nextSessions = listOf(created) + nextSessions
					nextDirtySessions = nextDirtySessions + created.id
					created
				}

			val hash = contentHashOf(cleanText)
			val duplicate = snapshot.thoughts.any {
				!it.deleted &&
					it.status != "dismissed" &&
					it.sessionId == targetSession.id &&
					(it.contentHash.ifBlank { contentHashOf(it.text) }) == hash
			}

			val thought = UnloadThought(
				id = UUID.randomUUID().toString(),
				sessionId = targetSession.id,
				operationId = operationId,
				text = cleanText,
				originalText = cleanText,
				inputMode = normalizedMode,
				sourceDevice = sourceDevice.trim().take(80).ifBlank { "android" },
				contentHash = hash,
				status = "captured",
				createdAt = now,
				updatedAt = now,
				revision = 1,
				deleted = false,
			)

			val updatedSession = targetSession.copy(
				status = if (targetSession.status == "developed" || targetSession.status == "organized") "open" else targetSession.status,
				updatedAt = now,
				revision = targetSession.revision,
			)
			nextSessions = nextSessions.map { if (it.id == updatedSession.id) updatedSession else it }
			if (updatedSession.status != targetSession.status) {
				nextDirtySessions = nextDirtySessions + updatedSession.id
			}

			val updated = snapshot.copy(
				sessions = nextSessions,
				thoughts = listOf(thought) + snapshot.thoughts,
				activeSessionId = targetSession.id,
				dirtySessionIds = nextDirtySessions,
				dirtyThoughtIds = snapshot.dirtyThoughtIds + thought.id,
				revision = snapshot.revision + 1,
			)
			val openCount = recomputeDerived(updated).pendingCount
			result = AddThoughtResult(
				thought = thought,
				session = updatedSession,
				duplicate = duplicate,
				replayed = false,
				pendingCount = openCount,
			)
			updated
		}
		return result!!
	}

	suspend fun editThought(id: String, newText: String): Boolean {
		ready()
		val cleanText = newText.replace("\r\n", "\n").trim().take(8000)
		if (cleanText.isEmpty()) return false
		var changed = false
		mutate { snapshot ->
			val now = isoNow()
			val nextThoughts = snapshot.thoughts.map { t ->
				if (t.id == id && !t.deleted) {
					changed = true
					t.copy(
						text = cleanText,
						originalText = t.originalText.ifBlank { t.text },
						contentHash = contentHashOf(cleanText),
						updatedAt = now,
						baseRevision = t.baseRevision ?: t.revision,
					)
				} else t
			}
			if (!changed) snapshot
			else snapshot.copy(
				thoughts = nextThoughts,
				dirtyThoughtIds = snapshot.dirtyThoughtIds + id,
				revision = snapshot.revision + 1,
			)
		}
		return changed
	}

	suspend fun archiveThought(id: String): Boolean {
		ready()
		var changed = false
		mutate { snapshot ->
			val now = isoNow()
			val nextThoughts = snapshot.thoughts.map { t ->
				if (t.id == id && !t.deleted) {
					changed = true
					t.copy(
						status = "archived",
						originalText = t.originalText.ifBlank { t.text },
						updatedAt = now,
						baseRevision = t.baseRevision ?: t.revision,
					)
				} else t
			}
			if (!changed) snapshot
			else snapshot.copy(
				thoughts = nextThoughts,
				dirtyThoughtIds = snapshot.dirtyThoughtIds + id,
				revision = snapshot.revision + 1,
			)
		}
		return changed
	}

	suspend fun deleteThought(id: String): Boolean {
		ready()
		var changed = false
		mutate { snapshot ->
			val now = isoNow()
			val nextThoughts = snapshot.thoughts.map { t ->
				if (t.id == id && !t.deleted) {
					changed = true
					t.copy(
						deleted = true,
						originalText = t.originalText.ifBlank { t.text },
						updatedAt = now,
						baseRevision = t.baseRevision ?: t.revision,
					)
				} else t
			}
			if (!changed) snapshot
			else snapshot.copy(
				thoughts = nextThoughts,
				dirtyThoughtIds = snapshot.dirtyThoughtIds + id,
				revision = snapshot.revision + 1,
			)
		}
		return changed
	}

	suspend fun pendingChanges(): UnloadSyncRequest {
		val snapshot = ready()
		val dirtySessions = snapshot.sessions.filter { it.id in snapshot.dirtySessionIds }
		val dirtyThoughts = snapshot.thoughts.filter { it.id in snapshot.dirtyThoughtIds }
		return UnloadSyncRequest(
			protocol = UNLOAD_PROTOCOL,
			sessions = dirtySessions,
			thoughts = dirtyThoughts,
		)
	}

	suspend fun applyRemoteSync(
		response: UnloadSyncResponse,
		sentSessionIds: Set<String>,
		sentThoughtIds: Set<String>,
	) {
		ready()
		val conflictedSessionIds = response.conflicts.filter { it.type == "session" }.map { it.id }.toSet()
		val conflictedThoughtIds = response.conflicts.filter { it.type == "thought" }.map { it.id }.toSet()
		mutate(emitEdit = false) { now ->
			val remoteSessionMap = response.sessions.associateBy { it.id }
			val localOnlySessions = now.sessions.filter { it.id !in remoteSessionMap && it.id in now.dirtySessionIds }
			val mergedSessions = (response.sessions.map { remote ->
				val local = now.sessions.firstOrNull { it.id == remote.id }
				if (local != null && local.id in now.dirtySessionIds && local.id !in sentSessionIds) {
					local
				} else {
					remote.copy(baseRevision = null)
				}
			} + localOnlySessions).sortedByDescending { it.updatedAt }

			val remoteThoughtMap = response.thoughts.associateBy { it.id }
			val localOnlyThoughts = now.thoughts.filter { it.id !in remoteThoughtMap && it.id in now.dirtyThoughtIds }
			val mergedThoughts = (response.thoughts.map { remote ->
				val local = now.thoughts.firstOrNull { it.id == remote.id }
				if (local != null && local.id in now.dirtyThoughtIds && local.id !in sentThoughtIds) {
					local
				} else {
					remote.copy(
						originalText = remote.originalText.ifBlank { local?.originalText ?: remote.text },
						baseRevision = null,
					)
				}
			} + localOnlyThoughts).sortedByDescending { it.createdAt }

			val remainingDirtySessions = (now.dirtySessionIds - sentSessionIds) + conflictedSessionIds
			val remainingDirtyThoughts = (now.dirtyThoughtIds - sentThoughtIds) + conflictedThoughtIds

			now.copy(
				revision = response.revision,
				sessions = mergedSessions,
				thoughts = mergedThoughts,
				analyses = response.analyses,
				ai = response.ai,
				dirtySessionIds = remainingDirtySessions,
				dirtyThoughtIds = remainingDirtyThoughts,
				lastSyncedAt = isoNow(),
			)
		}
		save()
	}

	suspend fun applyRemoteCapture(response: UnloadCaptureResponse) {
		ready()
		mutate(emitEdit = false) { now ->
			val nextSessions = if (now.sessions.any { it.id == response.session.id }) {
				now.sessions.map { if (it.id == response.session.id) response.session else it }
			} else {
				listOf(response.session) + now.sessions
			}
			val nextThoughts = if (now.thoughts.any { it.id == response.thought.id }) {
				now.thoughts.map { if (it.id == response.thought.id) response.thought else it }
			} else {
				listOf(response.thought) + now.thoughts
			}
			now.copy(
				sessions = nextSessions,
				thoughts = nextThoughts,
				dirtySessionIds = now.dirtySessionIds - response.session.id,
				dirtyThoughtIds = now.dirtyThoughtIds - response.thought.id,
				activeSessionId = response.session.id,
			)
		}
		save()
	}

	suspend fun applyRemoteAnalysis(analysis: UnloadAnalysis, session: UnloadSession?) {
		ready()
		mutate(emitEdit = false) { now ->
			val nextAnalyses = (listOf(analysis) + now.analyses.filterNot { it.id == analysis.id })
				.sortedByDescending { it.createdAt }
			val nextSessions = if (session != null) {
				now.sessions.map { if (it.id == session.id) session else it }
			} else {
				now.sessions
			}
			val groupedIds = (
				analysis.clusters.flatMap { it.thoughtIds } +
					analysis.proposals.flatMap { it.thoughtIds }
				).toSet()
			val nextThoughts = now.thoughts.map { t ->
				if (!t.deleted && t.sessionId == analysis.sessionId && t.status == "captured" &&
					(groupedIds.isEmpty() || t.id in groupedIds)
				) {
					t.copy(status = "grouped")
				} else t
			}
			now.copy(
				analyses = nextAnalyses,
				sessions = nextSessions,
				thoughts = nextThoughts,
			)
		}
		save()
	}

	suspend fun applyRemoteProposal(proposal: UnloadProposal) {
		ready()
		mutate(emitEdit = false) { now ->
			val nextAnalyses = now.analyses.map { analysis ->
				if (analysis.proposals.any { it.id == proposal.id }) {
					analysis.copy(
						proposals = analysis.proposals.map { if (it.id == proposal.id) proposal else it }
					)
				} else analysis
			}
			val nextThoughtStatus = when {
				proposal.status == "rejected" -> null
				proposal.kind == "archive" -> "archived"
				else -> "developed"
			}
			val linkedIds = proposal.thoughtIds.toSet()
			val nextThoughts = if (nextThoughtStatus != null && linkedIds.isNotEmpty()) {
				now.thoughts.map { t ->
					if (!t.deleted && t.id in linkedIds) t.copy(status = nextThoughtStatus) else t
				}
			} else now.thoughts
			now.copy(analyses = nextAnalyses, thoughts = nextThoughts)
		}
		save()
	}

	companion object {
		fun detectDeterministicDuplicates(thoughts: List<UnloadThought>): List<UnloadDuplicate> {
			val groups = linkedMapOf<String, MutableList<String>>()
			for (t in thoughts) {
				if (t.deleted || t.status == "dismissed") continue
				val h = t.contentHash.ifBlank { contentHashOf(t.text) }
				groups.getOrPut(h) { mutableListOf() }.add(t.id)
			}
			return groups.entries
				.filter { it.value.size > 1 }
				.map { (h, ids) ->
					UnloadDuplicate(
						id = "dup-${h.take(12)}",
						hash = h,
						thoughtIds = ids,
						reason = "Pensamientos idénticos o casi idénticos.",
					)
				}
		}
	}
}
