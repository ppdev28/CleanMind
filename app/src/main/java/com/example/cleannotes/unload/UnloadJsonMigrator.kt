package com.example.cleannotes.unload

import android.util.AtomicFile
import androidx.room.withTransaction
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.sync.SyncOutboxEntity
import com.example.cleannotes.sync.SyncOutboxStatus
import com.example.cleannotes.sync.SyncOutboxSubsystem
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface UnloadMigrationResult {
	data object NotNeeded : UnloadMigrationResult
	data object AlreadyMigrated : UnloadMigrationResult
	data class Migrated(
		val backupFile: File,
		val migratedFile: File,
		val sha256: String,
		val sessions: Int,
		val thoughts: Int,
		val analyses: Int,
		val proposals: Int,
		val outboxEntries: Int,
	) : UnloadMigrationResult
	data class Corrupt(val damagedFile: File) : UnloadMigrationResult
}

/**
 * Non-destructive, reversible migrator from legacy `noBackupFilesDir/unload.json` to Room v7.
 * Verifies SHA-256 of the backup before writing to Room and checks exact row counts inside the
 * Room transaction before renaming the source file.
 */
object UnloadJsonMigrator {
	internal const val BACKUP_SUFFIX = ".pre-room.bak"
	internal const val MIGRATED_SUFFIX = ".migrated"

	fun backupFileFor(legacyFile: File): File =
		File(legacyFile.parentFile, "${legacyFile.name}$BACKUP_SUFFIX")

	fun migratedFileFor(legacyFile: File): File =
		File(legacyFile.parentFile, "${legacyFile.name}$MIGRATED_SUFFIX")

	internal fun sha256Hex(bytes: ByteArray): String =
		MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

	internal fun sessionOutboxOperationId(sessionId: String): String = "unload-session:$sessionId"

	suspend fun migrateIfNeeded(
		database: NoteDatabase,
		legacyFile: File,
		now: Long = System.currentTimeMillis(),
		verifyHook: (() -> Unit)? = null,
	): UnloadMigrationResult = withContext(Dispatchers.IO) {
		val unloadDao = database.unloadDao
		val existingMeta = unloadDao.getMeta()
		if (existingMeta?.migratedFromJson == true) {
			return@withContext UnloadMigrationResult.AlreadyMigrated
		}
		if (!legacyFile.exists()) {
			return@withContext UnloadMigrationResult.NotNeeded
		}
		val hasRoomData =
			unloadDao.countSessions() > 0 ||
				unloadDao.countThoughts() > 0 ||
				unloadDao.countAnalyses() > 0
		if (hasRoomData) {
			return@withContext UnloadMigrationResult.AlreadyMigrated
		}

		val rawBytes = try {
			AtomicFile(legacyFile).openRead().use { it.readBytes() }
		} catch (_: FileNotFoundException) {
			return@withContext UnloadMigrationResult.NotNeeded
		}

		val snapshot = runCatching {
			UnloadJson.decodeFromString<UnloadSnapshot>(rawBytes.decodeToString())
		}.getOrElse {
			val damaged = File(legacyFile.parentFile, "unload-${System.currentTimeMillis()}.damaged")
			runCatching { legacyFile.copyTo(damaged, overwrite = true) }
			return@withContext UnloadMigrationResult.Corrupt(damaged)
		}

		// Step 1: Write verified backup before touching Room.
		val sourceHash = sha256Hex(rawBytes)
		val backupFile = backupFileFor(legacyFile)
		backupFile.parentFile?.mkdirs()
		writeBytesAtomically(backupFile, rawBytes)
		val backupHash = sha256Hex(AtomicFile(backupFile).openRead().use { it.readBytes() })
		check(backupHash == sourceHash) {
			"La verificación SHA-256 del backup de unload.json ha fallado."
		}

		val sessionEntities = snapshot.sessions
			.distinctBy { it.id }
			.map { it.toEntity(dirty = it.id in snapshot.dirtySessionIds) }

		// Enforce uniqueness of both id and operationId to match Room constraints.
		val seenOperationIds = HashSet<String>()
		val thoughtEntities = snapshot.thoughts
			.distinctBy { it.id }
			.map { thought ->
				val baseOp = thought.operationId.ifBlank { thought.id }
				val uniqueOp = if (seenOperationIds.add(baseOp)) baseOp else "${thought.id}:$baseOp"
				thought.copy(operationId = uniqueOp)
					.toEntity(dirty = thought.id in snapshot.dirtyThoughtIds)
			}

		val analysisEntities = snapshot.analyses
			.distinctBy { it.id }
			.map { it.toEntity() }

		val proposalEntities = snapshot.analyses
			.distinctBy { it.id }
			.flatMap { analysis ->
				analysis.proposals.mapIndexed { index, proposal ->
					proposal.toEntity(analysisId = analysis.id, position = index)
				}
			}
			.distinctBy { it.id }

		val outboxEntries = buildList {
			for (session in sessionEntities) {
				if (session.dirty) {
					add(
						SyncOutboxEntity(
							operationId = sessionOutboxOperationId(session.id),
							subsystem = SyncOutboxSubsystem.UNLOAD_SESSION,
							entityId = session.id,
							action = if (session.deleted) "delete" else "upsert",
							baseRevision = session.baseRevision?.toLong(),
							payloadJson = UnloadJson.encodeToString(session.toModel()),
							status = SyncOutboxStatus.PENDING,
							attempts = 0,
							lastError = null,
							createdAt = now,
							updatedAt = now,
							nextRetryAt = 0L,
						)
					)
				}
			}
			for (thought in thoughtEntities) {
				if (thought.dirty) {
					add(
						SyncOutboxEntity(
							operationId = thought.operationId,
							subsystem = SyncOutboxSubsystem.UNLOAD_THOUGHT,
							entityId = thought.id,
							action = when {
								thought.deleted -> "delete"
								thought.status == "archived" -> "archive"
								else -> "upsert"
							},
							baseRevision = thought.baseRevision?.toLong(),
							payloadJson = UnloadJson.encodeToString(thought.toModel()),
							status = SyncOutboxStatus.PENDING,
							attempts = 0,
							lastError = null,
							createdAt = now,
							updatedAt = now,
							nextRetryAt = 0L,
						)
					)
				}
			}
		}

		// Step 2: Atomic Room import + in-transaction count verification.
		database.withTransaction {
			val metaInside = unloadDao.getMeta()
			if (metaInside?.migratedFromJson == true) return@withTransaction
			if (unloadDao.countSessions() > 0 || unloadDao.countThoughts() > 0 || unloadDao.countAnalyses() > 0) {
				return@withTransaction
			}

			unloadDao.upsertMeta(
				UnloadMetaEntity(
					id = 1,
					revision = snapshot.revision,
					activeSessionId = snapshot.activeSessionId,
					aiConfigured = snapshot.ai.configured,
					aiEnabled = snapshot.ai.enabled,
					aiModel = snapshot.ai.model,
					aiProvider = snapshot.ai.provider,
					lastSyncedAt = snapshot.lastSyncedAt,
					migratedFromJson = true,
				)
			)
			if (sessionEntities.isNotEmpty()) unloadDao.upsertSessions(sessionEntities)
			if (thoughtEntities.isNotEmpty()) unloadDao.upsertThoughts(thoughtEntities)
			if (analysisEntities.isNotEmpty()) unloadDao.upsertAnalyses(analysisEntities)
			if (proposalEntities.isNotEmpty()) unloadDao.upsertProposals(proposalEntities)
			if (outboxEntries.isNotEmpty()) database.syncOutboxDao.upsertAll(outboxEntries)

			verifyHook?.invoke()

			check(unloadDao.countSessions() == sessionEntities.size) {
				"Recuento de sesiones migradas inconsistente."
			}
			check(unloadDao.countThoughts() == thoughtEntities.size) {
				"Recuento de pensamientos migrados inconsistente."
			}
			check(unloadDao.countAnalyses() == analysisEntities.size) {
				"Recuento de análisis migrados inconsistente."
			}
			check(unloadDao.countProposals() == proposalEntities.size) {
				"Recuento de propuestas migradas inconsistente."
			}
			val expectedDirtySessions = sessionEntities.count { it.dirty }
			val expectedDirtyThoughts = thoughtEntities.count { it.dirty }
			check(unloadDao.countDirtySessions() == expectedDirtySessions) {
				"Recuento de sesiones pendientes inconsistente."
			}
			check(unloadDao.countDirtyThoughts() == expectedDirtyThoughts) {
				"Recuento de pensamientos pendientes inconsistente."
			}
			val pendingOutbox = database.syncOutboxDao.countPendingForSubsystems(
				listOf(SyncOutboxSubsystem.UNLOAD_SESSION, SyncOutboxSubsystem.UNLOAD_THOUGHT)
			)
			check(pendingOutbox == outboxEntries.size) {
				"Recuento de outbox migrado inconsistente."
			}
		}

		// Step 3: Rename source file to `.migrated` while preserving `.pre-room.bak` for rollback.
		val migratedFile = migratedFileFor(legacyFile)
		if (migratedFile.exists()) migratedFile.delete()
		if (!legacyFile.renameTo(migratedFile)) {
			writeBytesAtomically(migratedFile, rawBytes)
			legacyFile.delete()
		}

		UnloadMigrationResult.Migrated(
			backupFile = backupFile,
			migratedFile = migratedFile,
			sha256 = sourceHash,
			sessions = sessionEntities.size,
			thoughts = thoughtEntities.size,
			analyses = analysisEntities.size,
			proposals = proposalEntities.size,
			outboxEntries = outboxEntries.size,
		)
	}

	suspend fun readSnapshotFromRoom(database: NoteDatabase): UnloadSnapshot {
		val unloadDao = database.unloadDao
		val meta = unloadDao.getMeta() ?: UnloadMetaEntity()
		val sessionEntities = unloadDao.getAllSessions()
		val thoughtEntities = unloadDao.getAllThoughts()
		val analysisEntities = unloadDao.getAllAnalyses()
		val proposalsByAnalysis = unloadDao.getAllProposals().groupBy { it.analysisId }

		val sessions = sessionEntities.map { it.toModel() }.sortedByDescending { it.updatedAt }
		val thoughts = thoughtEntities.map { it.toModel() }.sortedByDescending { it.createdAt }
		val analyses = analysisEntities
			.map { entity -> entity.toModel(proposalsByAnalysis[entity.id].orEmpty()) }
			.sortedByDescending { it.createdAt }

		val raw = UnloadSnapshot(
			revision = meta.revision,
			sessions = sessions,
			thoughts = thoughts,
			analyses = analyses,
			ai = meta.toAiInfo(),
			activeSessionId = meta.activeSessionId,
			dirtySessionIds = sessionEntities.filter { it.dirty }.mapTo(mutableSetOf()) { it.id },
			dirtyThoughtIds = thoughtEntities.filter { it.dirty }.mapTo(mutableSetOf()) { it.id },
			lastSyncedAt = meta.lastSyncedAt,
		)
		return UnloadStore.recomputeDerived(raw)
	}

	suspend fun exportSnapshotForRollback(
		database: NoteDatabase,
		targetFile: File,
	): UnloadSnapshot = withContext(Dispatchers.IO) {
		val snapshot = readSnapshotFromRoom(database)
		targetFile.parentFile?.mkdirs()
		val bytes = UnloadJson.encodeToString(snapshot).encodeToByteArray()
		writeBytesAtomically(targetFile, bytes)
		snapshot
	}

	private fun writeBytesAtomically(file: File, bytes: ByteArray) {
		val atomic = AtomicFile(file)
		val out = atomic.startWrite()
		try {
			out.write(bytes)
			atomic.finishWrite(out)
		} catch (e: Exception) {
			atomic.failWrite(out)
			throw e
		}
	}
}
