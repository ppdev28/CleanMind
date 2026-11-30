package com.example.cleannotes.ai

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.*
import com.example.cleannotes.ai.tools.ToolRegistry
import com.example.cleannotes.data.repository.NoteRepositoryImpl
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.data.source.NoteEntity
import com.example.cleannotes.presentation.ui.ai.*
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import java.io.File
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole slice on Android with a simulated provider: send, review, edit in the real dialog,
 * confirm and read the result from a Room database held in memory. The app's notes, key and settings
 * are not touched. Fictitious data only.
 */
@RunWith(AndroidJUnit4::class)
class AICommandDeviceTest {
	@get:Rule val compose = createComposeRule()

	private val context = InstrumentationRegistry.getInstrumentation().targetContext
	private val database =
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).build()

	@After fun close() = database.close()

	private object Provider : AIProvider {
		override val id = AIProviderId.GEMINI
		override val models = emptyList<AIModelOption>()
		override val defaultModel = "simulated-flash"
		private var round = 0

		override fun isSupportedModel(model: String) = true

		override fun stream(request: AIRequest, apiKey: String): Flow<AIEvent> = flow {
			val calls =
				if (round++ % 2 == 0)
					listOf("Llamar al dentista", "Comprar comida").map { title ->
						AIToolCall(
							title,
							"create_task",
							JsonObject(mapOf("title" to JsonPrimitive(title))),
						)
					}
				else emptyList()
			val text = if (calls.isEmpty()) "Revisa estas dos tareas." else ""
			if (text.isNotEmpty()) emit(AIEvent.TextDelta(text))
			emit(AIEvent.Completed(AIResponse(AIMessage.Assistant(text, calls), AIUsage(10, 5, 15))))
		}

		override suspend fun testConnection(model: String, apiKey: String) = Unit
	}

	@Test
	fun proposalsAreEditedConfirmedAndStored() {
		// A high first id keeps reminder bookkeeping away from any real note ids on the device.
		runBlocking {
			database.noteDao.insertNote(NoteEntity(1_900_000_000, "Base", "", 1L))
		}
		val repository = NoteRepositoryImpl(database.noteDao, context)
		val settings =
			object : AISettingsRepository {
				override val settings =
					MutableStateFlow(
						AISettings(enabled = true, allowNotes = true, allowTasks = true)
					)

				override suspend fun update(transform: (AISettings) -> AISettings) {
					settings.value = transform(settings.value)
				}
			}
		val store =
			object : SecureStore {
				override suspend fun read(name: String) = "clave-simulada-0123456789"

				override suspend fun write(name: String, value: String) = Unit

				override suspend fun delete(name: String) = Unit
			}
		val dataStore =
			object : DataStore<Preferences> {
				private val state = MutableStateFlow(emptyPreferences())
				override val data: Flow<Preferences> = state

				override suspend fun updateData(
					transform: suspend (Preferences) -> Preferences
				) = transform(state.value).also { state.value = it }
			}
		val clock = AIClock(System::currentTimeMillis)
		val applied = AppliedActions()
		val service =
			AIService(
				settings,
				store,
				setOf(Provider),
				repository,
				ContextService(),
				ToolRegistry(),
				ConversationService(store),
				UsageService(dataStore, clock),
				ProposalFactory(applied),
				SmartFeatures(),
				clock,
			)
		val model =
			AICommandViewModel(
				settings,
				service,
				ActionExecutor(repository, settings, applied, clock),
			)
		compose.setContent {
			val state by model.state.collectAsState()
			CleanMindTheme(darkTheme = true) {
				Surface {
					AICommandPanel(
						state,
						AIScreen.HOME,
						AICommandCallbacks(
							onInput = model::onInput,
							onSend = { model.send(AIScreenContext()) },
							onToggle = model::toggle,
							onEdit = model::edit,
							onConfirm = model::confirm,
						),
						Modifier.fillMaxSize(),
					)
				}
			}
		}
		compose
			.onNodeWithContentDescription("Petición al asistente")
			.performTextInput("dentista y comida")
		compose.onNodeWithContentDescription("Enviar").performClick()
		compose.waitUntil(10_000) {
			model.state.value.proposals.size == 2 && !model.state.value.running
		}
		assertEquals(listOf("Base"), titles(repository))
		screenshot("ai-proposals")

		compose
			.onNodeWithContentDescription("Editar Nueva tarea: Llamar al dentista")
			.performScrollTo()
			.performClick()
		compose
			.onNode(hasSetTextAction() and hasText("Título"))
			.performTextReplacement("Pedir cita al dentista")
		compose.onNodeWithText("Guardar cambios").performClick()
		compose.onNodeWithText("Nueva tarea: Comprar comida").performScrollTo().performClick()
		compose.onNodeWithText("Confirmar selección (1)").performClick()
		compose.waitUntil(10_000) {
			model.state.value.proposals.first().status == ProposalStatus.DONE
		}
		assertEquals(setOf("Base", "Pedir cita al dentista"), titles(repository).toSet())
		assertTrue(
			runBlocking { repository.observeNotes().first() }
				.single { it.title != "Base" }
				.isReminder
		)
		screenshot("ai-confirmed")
	}

	private fun titles(repository: NoteRepositoryImpl) = runBlocking {
		repository.observeNotes().first().map { it.title }
	}

	private fun screenshot(name: String) {
		compose.waitForIdle()
		val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
		File(context.cacheDir, "$name.png").outputStream().use {
			bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
		}
	}
}
