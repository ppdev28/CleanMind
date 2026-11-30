package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable data class ConversationTurn(val user: String, val assistant: String)

/**
 * Recent turns, as plain text only: no tool results or note snapshots are replayed. Kept in memory,
 * and written encrypted to the device only when the user turns history saving on.
 */
@Singleton
class ConversationService @Inject constructor(private val store: SecureStore) {
	private val mutex = Mutex()
	private var turns: List<ConversationTurn>? = null

	suspend fun turns(settings: AISettings): List<ConversationTurn> =
		mutex.withLock { load(settings) }

	suspend fun messages(settings: AISettings): List<AIMessage> =
		turns(settings).flatMap {
			listOf(AIMessage.User(it.user), AIMessage.Assistant(it.assistant))
		}

	suspend fun add(settings: AISettings, user: String, assistant: String) =
		mutex.withLock {
			val next =
				(load(settings) +
						ConversationTurn(
							user.take(MAX_CHARS),
							assistant.take(MAX_CHARS).ifBlank { "(sin texto)" },
						))
					.takeLast(MAX_TURNS)
			turns = next
			persist(settings, next)
		}

	/** Applies the saving preference at once: turning it off removes the stored copy. */
	suspend fun applySaving(settings: AISettings) =
		mutex.withLock { persist(settings, load(settings)) }

	suspend fun clear() =
		mutex.withLock {
			turns = emptyList()
			store.delete(FILE)
		}

	private suspend fun load(settings: AISettings): List<ConversationTurn> =
		turns
			?: (if (settings.saveHistory)
					// An unreadable history is discarded rather than blocking the assistant.
					runCatching {
							store.read(FILE)?.let {
								Json.decodeFromString<List<ConversationTurn>>(it)
							}
						}
						.getOrNull()
				else null)
				.orEmpty()
				.also { turns = it }

	private suspend fun persist(settings: AISettings, value: List<ConversationTurn>) {
		if (settings.saveHistory && value.isNotEmpty())
			store.write(FILE, Json.encodeToString(value))
		else store.delete(FILE)
	}

	private companion object {
		const val FILE = "ai_history"
		const val MAX_TURNS = 4
		const val MAX_CHARS = 1_200
	}
}
