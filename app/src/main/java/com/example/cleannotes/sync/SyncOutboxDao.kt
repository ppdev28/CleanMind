package com.example.cleannotes.sync

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface SyncOutboxDao {
	@Upsert
	suspend fun upsert(entry: SyncOutboxEntity)

	@Upsert
	suspend fun upsertAll(entries: List<SyncOutboxEntity>)

	@Query("SELECT * FROM sync_outbox WHERE operationId = :operationId")
	suspend fun getByOperationId(operationId: String): SyncOutboxEntity?

	@Query("SELECT * FROM sync_outbox WHERE subsystem = :subsystem AND entityId = :entityId")
	suspend fun getBySubsystemAndEntity(subsystem: String, entityId: String): List<SyncOutboxEntity>

	@Query("SELECT * FROM sync_outbox ORDER BY createdAt ASC")
	suspend fun getAll(): List<SyncOutboxEntity>

	@Query("SELECT * FROM sync_outbox WHERE subsystem IN (:subsystems) ORDER BY createdAt ASC")
	suspend fun getBySubsystems(subsystems: List<String>): List<SyncOutboxEntity>

	@Query(
		"SELECT * FROM sync_outbox " +
			"WHERE subsystem IN (:subsystems) " +
			"AND status IN ('PENDING', 'RETRYABLE_ERROR') " +
			"AND nextRetryAt <= :now " +
			"ORDER BY createdAt ASC"
	)
	suspend fun getEligible(subsystems: List<String>, now: Long): List<SyncOutboxEntity>

	@Query("SELECT COUNT(*) FROM sync_outbox WHERE status IN ('PENDING', 'RETRYABLE_ERROR')")
	suspend fun countPendingOrRetryable(): Int

	@Query("SELECT COUNT(*) FROM sync_outbox WHERE subsystem IN (:subsystems) AND status = 'PENDING'")
	suspend fun countPendingForSubsystems(subsystems: List<String>): Int

	@Query("UPDATE sync_outbox SET status = 'IN_FLIGHT', updatedAt = :now WHERE operationId IN (:operationIds)")
	suspend fun markInFlight(operationIds: List<String>, now: Long)

	@Query(
		"UPDATE sync_outbox SET status = 'ACKNOWLEDGED', lastError = NULL, updatedAt = :now " +
			"WHERE operationId IN (:operationIds)"
	)
	suspend fun markAcknowledged(operationIds: List<String>, now: Long)

	@Query(
		"UPDATE sync_outbox SET status = 'CONFLICT', lastError = :error, updatedAt = :now " +
			"WHERE operationId IN (:operationIds)"
	)
	suspend fun markConflict(operationIds: List<String>, error: String?, now: Long)

	@Query(
		"UPDATE sync_outbox SET status = 'RETRYABLE_ERROR', attempts = :attempts, " +
			"lastError = :error, nextRetryAt = :nextRetryAt, updatedAt = :now " +
			"WHERE operationId = :operationId"
	)
	suspend fun markRetryableError(
		operationId: String,
		attempts: Int,
		error: String?,
		nextRetryAt: Long,
		now: Long,
	)

	@Query("UPDATE sync_outbox SET status = 'PENDING', updatedAt = :now WHERE status = 'IN_FLIGHT'")
	suspend fun resetStaleInFlight(now: Long)

	@Query("DELETE FROM sync_outbox WHERE status = 'ACKNOWLEDGED' AND updatedAt < :cutoff")
	suspend fun deleteAcknowledgedOlderThan(cutoff: Long)

	@Query("DELETE FROM sync_outbox WHERE operationId IN (:operationIds)")
	suspend fun deleteByOperationIds(operationIds: List<String>)
}
