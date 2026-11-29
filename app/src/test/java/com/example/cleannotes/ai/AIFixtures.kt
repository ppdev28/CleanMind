package com.example.cleannotes.ai

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.*
import com.example.cleannotes.ai.tools.ToolRegistry
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.ReminderConfig
import com.example.cleannotes.testing.FakeNoteRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

/** A fixed "now": 29 November 2026 at 12:00 in the device zone. All data is fictitious. */
val NOW: Long = AIDates.parseDateTime("2026-11-29T12:00")!!

class MemorySettings(initial: AISettings = AISettings()) : AISettingsRepository {
	val value = MutableStateFlow(initial)
	override val settings: Flow<AISettings> = value

	override suspend fun update(transform: (AISettings) -> AISettings) {
		value.value = transform(value.value).normalized()
	}
}

class MemoryStore : SecureStore {
	val files = mutableMapOf<String, String>()
	var fail = false

	override suspend fun read(name: String) =
		files[name].also { if (fail) throw AIException(AIErrorKind.STORAGE) }

	override suspend fun write(name: String, value: String) {
		if (fail) throw AIException(AIErrorKind.STORAGE)
		files[name] = value
	}

	override suspend fun delete(name: String) {
		if (fail) throw AIException(AIErrorKind.STORAGE)
		files.remove(name)
	}
}

class MemoryDataStore : DataStore<Preferences> {
	private val state = MutableStateFlow(emptyPreferences())
	private val mutex = Mutex()
	override val data: Flow<Preferences> = state

	override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
		mutex.withLock { transform(state.value).also { state.value = it } }
}

/** One scripted provider answer. */
sealed interface Step {
	data class Reply(
		val text: String = "",
		val calls: List<AIToolCall> = emptyList(),
		val usage: AIUsage = AIUsage(10, 5, 15),
	) : Step

	data class Fail(val error: AIException, val textFirst: String = "") : Step

	data class Hang(val textFirst: String = "") : Step
}

class FakeProvider : AIProvider {
	override val id = AIProviderId.GEMINI
	override val models = listOf(AIModelOption("gemini-fake-flash", "Falso", "Pruebas"))
	override val defaultModel = "gemini-fake-flash"
	val script = ArrayDeque<Step>()
	val requests = mutableListOf<AIRequest>()
	val keys = mutableListOf<String>()
	var cancelled = false
	var connectionError: AIException? = null

	override fun isSupportedModel(model: String) = "flash" in model

	override fun stream(request: AIRequest, apiKey: String): Flow<AIEvent> = flow {
		requests += request
		keys += apiKey
		when (val step = script.removeFirstOrNull() ?: error("Respuesta no prevista")) {
			is Step.Reply -> {
				step.text.chunked(5).forEach { emit(AIEvent.TextDelta(it)) }
				emit(
					AIEvent.Completed(
						AIResponse(
							AIMessage.Assistant(step.text, step.calls, "estado"),
							step.usage,
						)
					)
				)
			}
			is Step.Fail -> {
				if (step.textFirst.isNotEmpty()) emit(AIEvent.TextDelta(step.textFirst))
				throw step.error
			}
			is Step.Hang -> {
				if (step.textFirst.isNotEmpty()) emit(AIEvent.TextDelta(step.textFirst))
				try {
					awaitCancellation()
				} finally {
					cancelled = true
				}
			}
		}
	}

	override suspend fun testConnection(model: String, apiKey: String) {
		keys += apiKey
		connectionError?.let { throw it }
	}
}

fun call(name: String, vararg arguments: Pair<String, Any>, id: String = name) =
	AIToolCall(
		id,
		name,
		JsonObject(arguments.associate { (key, value) -> key to json(value) }),
	)

private fun json(value: Any): JsonElement =
	when (value) {
		is String -> JsonPrimitive(value)
		is Number -> JsonPrimitive(value)
		is Boolean -> JsonPrimitive(value)
		is List<*> -> JsonArray(value.map { json(requireNotNull(it)) })
		is JsonElement -> value
		else -> error("Tipo no admitido")
	}

class AIWorld(
	settings: AISettings = AISettings(enabled = true, allowNotes = true, allowTasks = true),
	hasKey: Boolean = true,
) {
	val repository = FakeNoteRepository()
	val settings = MemorySettings(settings)
	val store =
		MemoryStore().apply {
			if (hasKey) files[apiKeyName(AIProviderId.GEMINI)] = "clave-ficticia-0123456789"
		}
	val provider = FakeProvider()
	var now = NOW
	val clock = AIClock { now }
	val dataStore = MemoryDataStore()
	val usage = UsageService(dataStore, clock)
	val conversation = ConversationService(store)
	val applied = AppliedActions()
	val tools = ToolRegistry()
	val service =
		AIService(
			this.settings,
			store,
			setOf(provider),
			repository,
			ContextService(),
			tools,
			conversation,
			usage,
			ProposalFactory(applied),
			SmartFeatures(),
			clock,
		)

	fun note(
		id: Int,
		title: String,
		text: String = "",
		folder: Int? = null,
		created: Long = NOW,
		pinned: Boolean = false,
	) = add(Note(id, title, NoteDocument(text, createdAt = created, pinned = pinned).encode(), created, false, folder))

	fun task(id: Int, title: String, due: String? = null, completed: Boolean = false) =
		add(
			Note(
				id,
				title,
				NoteDocument(
						createdAt = NOW,
						reminder = due?.let { ReminderConfig(AIDates.parseDateTime(it)!!) },
						reminderCompleted = completed,
					)
					.encode(),
				NOW,
				true,
			)
		)

	private fun add(note: Note): Note {
		repository.notes[requireNotNull(note.id)] = note
		repository.publish()
		return note
	}

	suspend fun run(
		prompt: String,
		screen: AIScreenContext = AIScreenContext(),
		mode: AIMode = AIMode.ASK,
		stepMinutes: Int = 15,
	) = service.run(AICommand(prompt, screen, mode, stepMinutes)).toList()
}

val List<AIUpdate>.outcome
	get() = (last() as AIUpdate.Finished).outcome

val List<AIUpdate>.failure
	get() = last() as AIUpdate.Failed

/** Everything the provider received, to assert what leaves the device. */
fun AIRequest.sent() = systemPrompt + messages.joinToString()
