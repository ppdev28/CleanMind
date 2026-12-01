package com.example.cleannotes.data.source

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Durable deduplication for a confirmed write. Contains no draft text or analysis. */
@Entity(tableName = "mind_unload_receipt")
data class MindUnloadReceipt(
	@PrimaryKey val operation: String,
	val noteId: Int,
	val noteCreatedAt: Long,
)
