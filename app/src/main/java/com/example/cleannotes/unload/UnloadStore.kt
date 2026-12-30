package com.example.cleannotes.unload

import android.content.Context
import androidx.room.withTransaction
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.sync.SyncEngine
import com.example.cleannotes.sync.SyncOutboxEntity
import com.example.cleannotes.sync.SyncOutboxStatus
import com.example.cleannotes.sync.SyncOutboxSubsystem
import com.example.cleannotes.workspace.isoNow
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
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

internal data class PreparedUnloadSync(
	val request: UnloadSyncRequest,
	val sentSessionIds: Set<String>,
	val sentThoughtIds: Set<String>,
	val operationIds: List<String>,
)

/**
 * Room-backed store for Mind Unload sessions, thoughts, analyses, proposals and outbox entries.
 * Automatically migrates legacy `noBackupFilesDir/unload.json` on first run without data loss.
 */
@Singleton
class UnloadStore internal constructor(
	private val database: NoteDatabase,
	private val legacyFile: File,
	private val scope: CoroutineScope,
	private val context: Context? = null,
) {
	@Inject
	constructor(
		@ApplicationContext context: Context,
		database: NoteDatabase,
	) : this(
		database = database,
		legacyFile = File(context.noBackupFilesDir, "unload.json"),
		scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
		context = context.applicationContext,
	)

	private val unloadDao get() = database.unloadDao
	private val outboxDao get() = database.syncOutboxDao

	private val current = MutableStateFlow<UnloadSnapshot?>(null)
	private val _state = MutableStateFlow(UnloadSnapshot())
	private val _pendingCount = MutableStateFlow(0)
	private val writing = Mutex()
	private val localEdits = MutableSharedFlow<Unit>(
		extraBufferCapacity = 1,
		onBufferOverflow = BufferOverflow.DROP_OLDEST,
	)

	val state: StateFlow<UnloadSnapshot> = _state.asStateFlow()
	val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()
	val edits: Flow<Unit> = localEdits

	private val _writeFailed = MutableStateFlow(false)
	val writeFailed: StateFlow<Boolean> = _writeFailed.asStateFlow()

	init {
		scope.launch {
			val loaded = runCatching {
				UnloadJsonMigrator.migrateIfNeeded(database, legacyFile)
				outboxDao.resetStaleInFlight(System.currentTimeMillis())
				UnloadJsonMigrator.readSnapshotFromRoom(database)
			}.getOrElse {
				_writeFailed.value = true
				UnloadSnapshot()
			}
			publish(loaded)
		}
	}

	private fun publish(snapshot: UnloadSnapshot) {
		current.value = snapshot
		_state.value = snapshot
		_pendingCount.value = snapshot.pendingCount
	}

	suspend fun ready(): UnloadSnapshot = current.filterNotNull().first()

	suspend fun flush() {
		ready()
		writing.withLock {
			// Room transactions are committed synchronously; flush waits for any in-flight mutation.
		}
	}

	suspend fun exportSnapshotForRollback(targetFile: File): UnloadSnapshot {
		ready()
		return writing.withLock {
			UnloadJsonMigrator.exportSnapshotForRollback(database, targetFile)
		}
	}

	private suspend fun <T> commitTransaction(
		emitEdit: Boolean = true,
		scheduleOutbox: Boolean = false,
		block: suspend () -> T,
	): T {
		ready()
		val result = writing.withLock {
			try {
				val value = database.withTransaction { block() }
				val snapshot = UnloadJsonMigrator.readSnapshotFromRoom(database)
				publish(snapshot)
				_writeFailed.value = false
				value
			} catch (e: Exception) {
				_writeFailed.value = true
				throw e
			}
		}
		if (emitEdit) localEdits.tryEmit(Unit)
		if (scheduleOutbox) context?.let { SyncEngine.enqueuePendingSync(it) }
		return result
	}

	private suspend fun ensureMeta(): UnloadMetaEntity =
		unloadDao.getMeta() ?: UnloadMetaEntity().also { unloadDao.upsertMeta(it) }

	private suspend fun enqueueSessionOutbox(session: UnloadSessionEntity, action: String, nowMs: Long) {
		outboxDao.upsert(
			SyncOutboxEntity(
				operationId = UnloadJsonMigrator.sessionOutboxOperationId(session.id),
				subsystem = SyncOutboxSubsystem.UNLOAD_SESSION,
				entityId = session.id,
				action = action,
				baseRevision = session.baseRevision?.toLong(),
				payloadJson = UnloadJson.encodeToString(session.toModel()),
				status = SyncOutboxStatus.PENDING,
				attempts = 0,
				lastError = null,
				createdAt = nowMs,
				updatedAt = nowMs,
				nextRetryAt = 0L,
			)
		)
	}

	private suspend fun enqueueThoughtOutbox(thought: UnloadThoughtEntity, action: String, nowMs: Long) {
		val existing = outboxDao.getByOperationId(thought.operationId)
		outboxDao.upsert(
			SyncOutboxEntity(
				operationId = thought.operationId,
				subsystem = SyncOutboxSubsystem.UNLOAD_THOUGHT,
				entityId = thought.id,
				action = action,
				baseRevision = thought.baseRevision?.toLong(),
				payloadJson = UnloadJson.encodeToString(thought.toModel()),
				status = SyncOutboxStatus.PENDING,
				attempts = 0,
				lastError = null,
				createdAt = existing?.createdAt ?: nowMs,
				updatedAt = nowMs,
				nextRetryAt = 0L,
			)
		)
	}

	suspend fun createSession(title: String = "", source: String = "android"): UnloadSession =
		commitTransaction(emitEdit = true, scheduleOutbox = true) {
			val nowIso = isoNow()
			val nowMs = System.currentTimeMillis()
			val created = UnloadSession(
				id = UUID.randomUUID().toString(),
				title = title.trim().take(120),
				status = "open",
				source = source,
				createdAt = nowIso,
				updatedAt = nowIso,
				revision = 1,
				deleted = false,
			)
			val entity = created.toEntity(dirty = true)
			unloadDao.upsertSession(entity)
			enqueueSessionOutbox(entity, "upsert", nowMs)
			val meta = ensureMeta()
			unloadDao.upsertMeta(
				meta.copy(
					activeSessionId = created.id,
					revision = meta.revision + 1,
				)
			)
			created
		}

	suspend fun selectSession(sessionId: String) {
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existing = unloadDao.getSession(sessionId)
			if (existing != null && !existing.deleted) {
				val meta = ensureMeta()
				if (meta.activeSessionId != sessionId) {
					unloadDao.upsertMeta(meta.copy(activeSessionId = sessionId))
				}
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
		val cleanText = text.replace("\r\n", "\n").trim().take(8000)
		require(cleanText.isNotEmpty()) { "Escribe un pensamiento antes de guardarlo." }
		val normalizedMode = if (inputMode in setOf("text", "voice", "watch")) inputMode else "text"

		var wasReplayed = false
		val result = commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existing = unloadDao.getThoughtByOperationId(operationId)
			if (existing != null) {
				wasReplayed = true
				val existingSession = unloadDao.getSession(existing.sessionId)?.toModel()
					?: UnloadSession(id = existing.sessionId)
				val currentPending = UnloadJsonMigrator.readSnapshotFromRoom(database).pendingCount
				return@commitTransaction AddThoughtResult(
					thought = existing.toModel(),
					session = existingSession,
					duplicate = false,
					replayed = true,
					pendingCount = currentPending,
				)
			}

			val nowIso = isoNow()
			val nowMs = System.currentTimeMillis()
			val meta = ensureMeta()
			val sessions = unloadDao.getAllSessions()

			var targetSessionEntity = sessionId
				?.let { id -> sessions.firstOrNull { it.id == id && !it.deleted } }
				?: meta.activeSessionId
					?.let { id -> sessions.firstOrNull { it.id == id && !it.deleted && it.status == "open" } }
				?: sessions
					.filter { !it.deleted && it.status == "open" }
					.maxByOrNull { it.updatedAt }

			if (targetSessionEntity == null) {
				val createdSession = UnloadSession(
					id = UUID.randomUUID().toString(),
					title = "",
					status = "open",
					source = when (normalizedMode) {
						"watch" -> "watch"
						"voice" -> "voice"
						else -> "android"
					},
					createdAt = nowIso,
					updatedAt = nowIso,
					revision = 1,
					deleted = false,
				)
				targetSessionEntity = createdSession.toEntity(dirty = true)
				unloadDao.upsertSession(targetSessionEntity)
				enqueueSessionOutbox(targetSessionEntity, "upsert", nowMs)
			}

			val hash = contentHashOf(cleanText)
			val existingThoughts = unloadDao.getAllThoughts()
			val duplicate = existingThoughts.any {
				!it.deleted &&
					it.status != "dismissed" &&
					it.sessionId == targetSessionEntity.id &&
					(it.contentHash.ifBlank { contentHashOf(it.text) }) == hash
			}

			val thought = UnloadThought(
				id = UUID.randomUUID().toString(),
				sessionId = targetSessionEntity.id,
				operationId = operationId,
				text = cleanText,
				originalText = cleanText,
				inputMode = normalizedMode,
				sourceDevice = sourceDevice.trim().take(80).ifBlank { "android" },
				contentHash = hash,
				status = "captured",
				createdAt = nowIso,
				updatedAt = nowIso,
				revision = 1,
				deleted = false,
			)
			val thoughtEntity = thought.toEntity(dirty = true)
			unloadDao.upsertThought(thoughtEntity)
			enqueueThoughtOutbox(thoughtEntity, "capture", nowMs)

			val reopened = targetSessionEntity.status == "developed" || targetSessionEntity.status == "organized"
			val updatedSessionEntity = targetSessionEntity.copy(
				status = if (reopened) "open" else targetSessionEntity.status,
				updatedAt = nowIso,
				dirty = targetSessionEntity.dirty || reopened,
			)
			unloadDao.upsertSession(updatedSessionEntity)
			if (reopened) {
				enqueueSessionOutbox(updatedSessionEntity, "upsert", nowMs)
			}

			unloadDao.upsertMeta(
				meta.copy(
					activeSessionId = updatedSessionEntity.id,
					revision = meta.revision + 1,
				)
			)

			val openCount = UnloadJsonMigrator.readSnapshotFromRoom(database).pendingCount
			AddThoughtResult(
				thought = thought,
				session = updatedSessionEntity.toModel(),
				duplicate = duplicate,
				replayed = false,
				pendingCount = openCount,
			)
		}
		if (!wasReplayed) {
			localEdits.tryEmit(Unit)
			context?.let { SyncEngine.enqueuePendingSync(it) }
		}
		return result
	}

	suspend fun editThought(id: String, newText: String): Boolean {
		val cleanText = newText.replace("\r\n", "\n").trim().take(8000)
		if (cleanText.isEmpty()) return false
		var changed = false
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existing = unloadDao.getThought(id)
			if (existing != null && !existing.deleted) {
				changed = true
				val nowIso = isoNow()
				val nowMs = System.currentTimeMillis()
				val updated = existing.copy(
					text = cleanText,
					originalText = existing.originalText.ifBlank { existing.text },
					contentHash = contentHashOf(cleanText),
					updatedAt = nowIso,
					baseRevision = existing.baseRevision ?: existing.revision,
					dirty = true,
				)
				unloadDao.upsertThought(updated)
				enqueueThoughtOutbox(updated, "edit", nowMs)
				val meta = ensureMeta()
				unloadDao.upsertMeta(meta.copy(revision = meta.revision + 1))
			}
		}
		if (changed) {
			localEdits.tryEmit(Unit)
			context?.let { SyncEngine.enqueuePendingSync(it) }
		}
		return changed
	}

	suspend fun archiveThought(id: String): Boolean {
		var changed = false
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existing = unloadDao.getThought(id)
			if (existing != null && !existing.deleted) {
				changed = true
				val nowIso = isoNow()
				val nowMs = System.currentTimeMillis()
				val updated = existing.copy(
					status = "archived",
					originalText = existing.originalText.ifBlank { existing.text },
					updatedAt = nowIso,
					baseRevision = existing.baseRevision ?: existing.revision,
					dirty = true,
				)
				unloadDao.upsertThought(updated)
				enqueueThoughtOutbox(updated, "archive", nowMs)
				val meta = ensureMeta()
				unloadDao.upsertMeta(meta.copy(revision = meta.revision + 1))
			}
		}
		if (changed) {
			localEdits.tryEmit(Unit)
			context?.let { SyncEngine.enqueuePendingSync(it) }
		}
		return changed
	}

	suspend fun deleteThought(id: String): Boolean {
		var changed = false
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existing = unloadDao.getThought(id)
			if (existing != null && !existing.deleted) {
				changed = true
				val nowIso = isoNow()
				val nowMs = System.currentTimeMillis()
				val updated = existing.copy(
					deleted = true,
					originalText = existing.originalText.ifBlank { existing.text },
					updatedAt = nowIso,
					baseRevision = existing.baseRevision ?: existing.revision,
					dirty = true,
				)
				unloadDao.upsertThought(updated)
				enqueueThoughtOutbox(updated, "delete", nowMs)
				val meta = ensureMeta()
				unloadDao.upsertMeta(meta.copy(revision = meta.revision + 1))
			}
		}
		if (changed) {
			localEdits.tryEmit(Unit)
			context?.let { SyncEngine.enqueuePendingSync(it) }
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

	internal suspend fun prepareOutboxSync(
		nowMs: Long = System.currentTimeMillis(),
	): PreparedUnloadSync = commitTransaction(emitEdit = false, scheduleOutbox = false) {
		val allSessions = unloadDao.getAllSessions()
		val allThoughts = unloadDao.getAllThoughts()
		val outboxByOpId = outboxDao.getBySubsystems(
			listOf(SyncOutboxSubsystem.UNLOAD_SESSION, SyncOutboxSubsystem.UNLOAD_THOUGHT)
		).associateBy { it.operationId }

		val selectedSessions = mutableListOf<UnloadSession>()
		val selectedThoughts = mutableListOf<UnloadThought>()
		val inFlightOps = mutableListOf<String>()

		for (session in allSessions.filter { it.dirty }) {
			val opId = UnloadJsonMigrator.sessionOutboxOperationId(session.id)
			val entry = outboxByOpId[opId]
			if (entry != null && entry.status == SyncOutboxStatus.RETRYABLE_ERROR && entry.nextRetryAt > nowMs) {
				continue
			}
			if (entry == null) {
				enqueueSessionOutbox(session, if (session.deleted) "delete" else "upsert", nowMs)
			}
			selectedSessions += session.toModel()
			inFlightOps += opId
		}

		for (thought in allThoughts.filter { it.dirty }) {
			val opId = thought.operationId
			val entry = outboxByOpId[opId]
			if (entry != null && entry.status == SyncOutboxStatus.RETRYABLE_ERROR && entry.nextRetryAt > nowMs) {
				continue
			}
			if (entry == null) {
				enqueueThoughtOutbox(
					thought,
					when {
						thought.deleted -> "delete"
						thought.status == "archived" -> "archive"
						else -> "upsert"
					},
					nowMs,
				)
			}
			selectedThoughts += thought.toModel()
			inFlightOps += opId
		}

		if (inFlightOps.isNotEmpty()) {
			outboxDao.markInFlight(inFlightOps, nowMs)
		}

		PreparedUnloadSync(
			request = UnloadSyncRequest(
				protocol = UNLOAD_PROTOCOL,
				sessions = selectedSessions,
				thoughts = selectedThoughts,
			),
			sentSessionIds = selectedSessions.mapTo(mutableSetOf()) { it.id },
			sentThoughtIds = selectedThoughts.mapTo(mutableSetOf()) { it.id },
			operationIds = inFlightOps,
		)
	}

	internal suspend fun markCaptureInFlight(
		operationId: String,
		nowMs: Long = System.currentTimeMillis(),
	) {
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			if (outboxDao.getByOperationId(operationId) != null) {
				outboxDao.markInFlight(listOf(operationId), nowMs)
			}
		}
	}

	internal suspend fun markOutboxRetryableError(
		operationIds: List<String>,
		error: String?,
		nowMs: Long = System.currentTimeMillis(),
	) {
		if (operationIds.isEmpty()) return
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			for (opId in operationIds) {
				val existing = outboxDao.getByOperationId(opId) ?: continue
				val nextAttempts = existing.attempts + 1
				val delay = SyncOutboxStatus.backoffDelayMs(nextAttempts)
				outboxDao.markRetryableError(
					operationId = opId,
					attempts = nextAttempts,
					error = error?.take(500),
					nextRetryAt = nowMs + delay,
					now = nowMs,
				)
			}
		}
	}

	suspend fun applyRemoteSync(
		response: UnloadSyncResponse,
		sentSessionIds: Set<String>,
		sentThoughtIds: Set<String>,
		nowMs: Long = System.currentTimeMillis(),
	) {
		val conflictedSessionIds = response.conflicts.filter { it.type == "session" }.map { it.id }.toSet()
		val conflictedThoughtIds = response.conflicts.filter { it.type == "thought" }.map { it.id }.toSet()
		val conflictReasonById = response.conflicts.associate {
			it.id to "Conflicto con revisión del servidor (${it.serverRevision})."
		}

		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val localSessions = unloadDao.getAllSessions().associateBy { it.id }
			val localThoughts = unloadDao.getAllThoughts().associateBy { it.id }
			val remoteSessionMap = response.sessions.associateBy { it.id }
			val remoteThoughtMap = response.thoughts.associateBy { it.id }

			val dirtySessionIds = localSessions.values.filter { it.dirty }.mapTo(mutableSetOf()) { it.id }
			val dirtyThoughtIds = localThoughts.values.filter { it.dirty }.mapTo(mutableSetOf()) { it.id }

			val remainingDirtySessions = (dirtySessionIds - sentSessionIds) + conflictedSessionIds
			val remainingDirtyThoughts = (dirtyThoughtIds - sentThoughtIds) + conflictedThoughtIds

			val mergedSessions = buildList {
				for (remote in response.sessions) {
					val local = localSessions[remote.id]
					val keepLocal = local != null && local.dirty && local.id !in sentSessionIds
					val next = if (keepLocal) {
						local
					} else {
						remote.copy(baseRevision = null).toEntity(dirty = remote.id in remainingDirtySessions)
					}
					add(next)
				}
				for (local in localSessions.values) {
					if (local.id !in remoteSessionMap && local.dirty) {
						add(local.copy(dirty = local.id in remainingDirtySessions))
					}
				}
			}

			val mergedThoughts = buildList {
				val seenOpIds = HashSet<String>()
				for (remote in response.thoughts) {
					val local = localThoughts[remote.id]
					val keepLocal = local != null && local.dirty && local.id !in sentThoughtIds
					val next = if (keepLocal) {
						local
					} else {
						remote.copy(
							originalText = remote.originalText.ifBlank { local?.originalText ?: remote.text },
							baseRevision = null,
						).toEntity(dirty = remote.id in remainingDirtyThoughts)
					}
					if (seenOpIds.add(next.operationId)) {
						add(next)
					}
				}
				for (local in localThoughts.values) {
					if (local.id !in remoteThoughtMap && local.dirty && seenOpIds.add(local.operationId)) {
						add(local.copy(dirty = local.id in remainingDirtyThoughts))
					}
				}
			}

			unloadDao.deleteAllSessions()
			if (mergedSessions.isNotEmpty()) unloadDao.upsertSessions(mergedSessions)

			unloadDao.deleteAllThoughts()
			if (mergedThoughts.isNotEmpty()) unloadDao.upsertThoughts(mergedThoughts)

			unloadDao.deleteAllAnalyses()
			if (response.analyses.isNotEmpty()) {
				unloadDao.upsertAnalyses(response.analyses.map { it.toEntity() })
				val proposals = response.analyses.flatMap { analysis ->
					analysis.proposals.mapIndexed { idx, proposal ->
						proposal.toEntity(analysisId = analysis.id, position = idx)
					}
				}
				if (proposals.isNotEmpty()) unloadDao.upsertProposals(proposals)
			}

			// Update outbox state for sent operations
			val ackOps = mutableListOf<String>()
			val conflictOps = mutableListOf<Pair<String, String?>>()

			for (sessionId in sentSessionIds) {
				val opId = UnloadJsonMigrator.sessionOutboxOperationId(sessionId)
				if (sessionId in conflictedSessionIds) {
					conflictOps += opId to conflictReasonById[sessionId]
				} else {
					ackOps += opId
				}
			}
			for (thoughtId in sentThoughtIds) {
				val opId = localThoughts[thoughtId]?.operationId ?: remoteThoughtMap[thoughtId]?.operationId ?: continue
				if (thoughtId in conflictedThoughtIds) {
					conflictOps += opId to conflictReasonById[thoughtId]
				} else {
					ackOps += opId
				}
			}
			// Also mark any conflict IDs reported by server even if not in sentThoughtIds
			for (conflict in response.conflicts) {
				if (conflict.type == "thought") {
					val opId = localThoughts[conflict.id]?.operationId ?: continue
					if (conflictOps.none { it.first == opId }) {
						conflictOps += opId to conflictReasonById[conflict.id]
					}
				} else if (conflict.type == "session") {
					val opId = UnloadJsonMigrator.sessionOutboxOperationId(conflict.id)
					if (conflictOps.none { it.first == opId }) {
						conflictOps += opId to conflictReasonById[conflict.id]
					}
				}
			}

			if (ackOps.isNotEmpty()) {
				outboxDao.markAcknowledged(ackOps.distinct(), nowMs)
			}
			for ((opId, reason) in conflictOps) {
				outboxDao.markConflict(listOf(opId), reason, nowMs)
			}
			outboxDao.deleteAcknowledgedOlderThan(nowMs - ACKNOWLEDGED_TTL_MS)

			val meta = ensureMeta()
			unloadDao.upsertMeta(
				meta.copy(
					revision = response.revision,
					aiConfigured = response.ai.configured,
					aiEnabled = response.ai.enabled,
					aiModel = response.ai.model,
					aiProvider = response.ai.provider,
					lastSyncedAt = isoNow(),
				)
			)
		}
	}

	suspend fun applyRemoteCapture(
		response: UnloadCaptureResponse,
		nowMs: Long = System.currentTimeMillis(),
	) {
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			unloadDao.upsertSession(response.session.copy(baseRevision = null).toEntity(dirty = false))
			// If local placeholder used a different ID for the same operationId, replace cleanly.
			val existingByOp = unloadDao.getThoughtByOperationId(response.thought.operationId)
			if (existingByOp != null && existingByOp.id != response.thought.id) {
				unloadDao.deleteThoughtById(existingByOp.id)
			}
			val localExisting = unloadDao.getThought(response.thought.id) ?: existingByOp
			val thoughtToSave = response.thought.copy(
				originalText = response.thought.originalText.ifBlank { localExisting?.originalText ?: response.thought.text },
				baseRevision = null,
			)
			unloadDao.upsertThought(thoughtToSave.toEntity(dirty = false))

			val ackOps = listOf(
				UnloadJsonMigrator.sessionOutboxOperationId(response.session.id),
				thoughtToSave.operationId,
			)
			outboxDao.markAcknowledged(ackOps, nowMs)

			val meta = ensureMeta()
			unloadDao.upsertMeta(meta.copy(activeSessionId = response.session.id))
		}
	}

	suspend fun applyRemoteAnalysis(analysis: UnloadAnalysis, session: UnloadSession?) {
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			unloadDao.upsertAnalysis(analysis.toEntity())
			unloadDao.deleteProposalsForAnalysis(analysis.id)
			if (analysis.proposals.isNotEmpty()) {
				unloadDao.upsertProposals(
					analysis.proposals.mapIndexed { idx, proposal ->
						proposal.toEntity(analysisId = analysis.id, position = idx)
					}
				)
			}
			if (session != null) {
				val existing = unloadDao.getSession(session.id)
				unloadDao.upsertSession(session.toEntity(dirty = existing?.dirty ?: false))
			}
			val groupedIds = (
				analysis.clusters.flatMap { it.thoughtIds } +
					analysis.proposals.flatMap { it.thoughtIds }
				).toSet()
			val updatedThoughts = unloadDao.getAllThoughts().mapNotNull { t ->
				if (!t.deleted && t.sessionId == analysis.sessionId && t.status == "captured" &&
					(groupedIds.isEmpty() || t.id in groupedIds)
				) {
					t.copy(status = "grouped")
				} else null
			}
			if (updatedThoughts.isNotEmpty()) {
				unloadDao.upsertThoughts(updatedThoughts)
			}
		}
	}

	suspend fun applyRemoteProposal(proposal: UnloadProposal) {
		commitTransaction(emitEdit = false, scheduleOutbox = false) {
			val existingProposal = unloadDao.getProposal(proposal.id)
			if (existingProposal != null) {
				unloadDao.upsertProposal(
					proposal.toEntity(
						analysisId = existingProposal.analysisId,
						position = existingProposal.position,
					)
				)
			}
			val nextThoughtStatus = when {
				proposal.status == "rejected" -> null
				proposal.kind == "archive" -> "archived"
				else -> "developed"
			}
			val linkedIds = proposal.thoughtIds.toSet()
			if (nextThoughtStatus != null && linkedIds.isNotEmpty()) {
				val updatedThoughts = unloadDao.getAllThoughts().mapNotNull { t ->
					if (!t.deleted && t.id in linkedIds) t.copy(status = nextThoughtStatus) else null
				}
				if (updatedThoughts.isNotEmpty()) {
					unloadDao.upsertThoughts(updatedThoughts)
				}
			}
		}
	}

	companion object {
		private const val ACKNOWLEDGED_TTL_MS = 24L * 60 * 60 * 1000L

		internal fun recomputeDerived(snapshot: UnloadSnapshot): UnloadSnapshot {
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
