package com.example.cleannotes.sync

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncOutboxStatus {
	const val PENDING = "PENDING"
	const val IN_FLIGHT = "IN_FLIGHT"
	const val ACKNOWLEDGED = "ACKNOWLEDGED"
	const val RETRYABLE_ERROR = "RETRYABLE_ERROR"
	const val CONFLICT = "CONFLICT"

	fun backoffDelayMs(attempts: Int): Long =
		minOf(30_000L * (1L shl attempts.coerceIn(0, 6)), 15 * 60_000L)
}

object SyncOutboxSubsystem {
	const val UNLOAD_SESSION = "unload_session"
	const val UNLOAD_THOUGHT = "unload_thought"
}

@Entity(
	tableName = "sync_outbox",
	indices = [
		Index(value = ["status", "nextRetryAt"]),
		Index(value = ["subsystem", "entityId"]),
	],
)
data class SyncOutboxEntity(
	@PrimaryKey val operationId: String,
	val subsystem: String,
	val entityId: String,
	val action: String,
	val baseRevision: Long? = null,
	val payloadJson: String? = null,
	val status: String = SyncOutboxStatus.PENDING,
	val attempts: Int = 0,
	val lastError: String? = null,
	val createdAt: Long,
	val updatedAt: Long,
	val nextRetryAt: Long = 0L,
)
