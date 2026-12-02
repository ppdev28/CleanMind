package com.example.cleannotes.ai

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.AIUsageSnapshot
import com.example.cleannotes.presentation.ui.ai.*
import com.example.cleannotes.presentation.ui.settings.SettingsScreen
import com.example.cleannotes.presentation.ui.settings.SettingsUiState
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
class AISettingsViewModelTest {
	private val dispatcher = StandardTestDispatcher()
	private val world = AIWorld(AISettings(), hasKey = false)
	private val keyName = apiKeyName(AIProviderId.GEMINI)

	@Before fun setUp() = Dispatchers.setMain(dispatcher)

	@After fun tearDown() = Dispatchers.resetMain()

	private fun test(block: suspend TestScope.(AISettingsViewModel) -> Unit) =
		runTest(dispatcher) {
			val model =
				AISettingsViewModel(
					world.settings,
					world.store,
					setOf(world.provider),
					world.usage,
					world.conversation,
				)
			advanceUntilIdle()
			block(model)
		}

	private val settings
		get() = world.settings.value.value

	@Test
	fun `starts closed without key`() = test { model ->
		val state = model.state.value
		assertFalse(state.loading)
		assertFalse(state.settings.enabled)
		assertNull(state.keyEnding)
		assertEquals("gemini-fake-flash", state.model)
		assertEquals(listOf(AIProviderId.GEMINI), state.providers)
	}

	@Test
	fun `a saved key is stored securely and never shown again`() = test { model ->
		model.onKeyInput(" corta ")
		model.saveKey()
		advanceUntilIdle()
		assertTrue(model.state.value.message!!.isError)
		assertNull(world.store.files[keyName])
		model.onKeyInput("  clave-ficticia-ABCDEF123456\n")
		model.saveKey()
		advanceUntilIdle()
		assertEquals("clave-ficticia-ABCDEF123456", world.store.files[keyName])
		assertEquals("", model.state.value.keyInput)
		assertEquals("3456", model.state.value.keyEnding)
		assertFalse(model.state.value.toString().contains("ABCDEF123456"))
		model.deleteKey()
		advanceUntilIdle()
		assertNull(world.store.files[keyName])
		assertNull(model.state.value.keyEnding)
	}

	@Test
	fun `connection test uses the typed or stored key and reports failures`() = test { model ->
		model.testConnection()
		advanceUntilIdle()
		assertEquals(AIErrorKind.NOT_CONFIGURED.message, model.state.value.message!!.text)
		model.onKeyInput("clave-sin-guardar-123456")
		model.testConnection()
		advanceUntilIdle()
		assertFalse(model.state.value.message!!.isError)
		assertEquals("clave-sin-guardar-123456", world.provider.keys.last())
		assertNull(world.store.files[keyName])
		world.provider.connectionError = AIException(AIErrorKind.AUTHENTICATION)
		model.testConnection()
		advanceUntilIdle()
		assertEquals(AIErrorKind.AUTHENTICATION.message, model.state.value.message!!.text)
		assertFalse(model.state.value.testing)
		assertTrue(world.provider.requests.isEmpty())
	}

	@Test
	fun `only supported models are accepted`() = test { model ->
		model.setModel("gemini-pro")
		advanceUntilIdle()
		assertEquals("", settings.model)
		assertTrue(model.state.value.message!!.isError)
		model.setModel(" gemini-other-flash ")
		advanceUntilIdle()
		assertEquals("gemini-other-flash", settings.model)
		assertEquals("gemini-other-flash", model.state.value.model)
	}

	@Test
	fun `permissions history and limits persist`() = test { model ->
		model.setEnabled(true)
		model.setAllowNotes(true)
		model.setSaveHistory(true)
		advanceUntilIdle()
		world.conversation.add(settings, "hola", "adiós")
		model.refreshHistory()
		advanceUntilIdle()
		assertEquals(1, model.state.value.historyTurns)
		assertNotNull(world.store.files["ai_history"])
		// Turning access off forgets text that may quote that data.
		model.setAllowNotes(false)
		advanceUntilIdle()
		assertNull(world.store.files["ai_history"])
		assertEquals(0, model.state.value.historyTurns)
		model.saveLimits("x", "1", "1", "1")
		advanceUntilIdle()
		assertEquals(8, settings.requestsPerMinute)
		model.saveLimits("3", "20", "5000", "99999")
		advanceUntilIdle()
		assertEquals(3, settings.requestsPerMinute)
		assertEquals(20, settings.requestsPerDay)
		assertEquals(5_000, settings.dailyTokenLimit)
		assertEquals(8_192, settings.maxOutputTokens)
		assertTrue(settings.enabled)
	}

	@Test
	fun `secure storage failures are visible`() = test { model ->
		world.store.fail = true
		model.onKeyInput("clave-ficticia-123456789")
		model.saveKey()
		advanceUntilIdle()
		assertEquals(AIErrorKind.STORAGE.message, model.state.value.message!!.text)
		assertNull(model.state.value.keyEnding)
	}
}

@RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
	sdk = [35],
	qualifiers = "es-w390dp-h844dp-mdpi",
	application = Application::class,
)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AISettingsScreenTest {
	@get:org.junit.Rule val compose = createAndroidComposeRule<ComponentActivity>()

	private val state =
		AISettingsUiState(
			loading = false,
			providers = listOf(AIProviderId.GEMINI),
			models = listOf(AIModelOption("gemini-fake-flash", "Falso", "Pruebas")),
			model = "gemini-fake-flash",
			keyEnding = "WXYZ",
			usage = AIUsageSnapshot(2, 300, 5, 400, 100),
		)

	@Test
	fun `settings offer key permissions usage limits and privacy`() {
		var enabled = false
		var notes = false
		var deleted = false
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				AISettingsScreen(
					state,
					AISettingsCallbacks(
						onEnabled = { enabled = it },
						onNotes = { notes = it },
						onDeleteKey = { deleted = true },
					),
				)
			}
		}
		compose.onNodeWithText("Activar la IA").performClick()
		compose.onNodeWithText("Google Gemini").assertExists()
		compose.onNodeWithText("Clave guardada, termina en ····WXYZ").assertExists()
		compose.onNodeWithText("Comprobar conexión").performScrollTo().assertIsEnabled()
		compose.onNodeWithText("Eliminar clave").performScrollTo().performClick()
		compose.onNodeWithText("Acceso a notas").performScrollTo().performClick()
		listOf(
				"Acceso a tareas",
				"Borrar historial",
				"Hoy: 2 de 100 peticiones · 300 de 100000 tokens",
				"Guardar límites",
				"Guardar instrucciones",
				"Leer las condiciones de Google",
			)
			.forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
		assertTrue(enabled && notes && deleted)
	}

	@Test
	fun `general settings link to the ai section`() {
		var opened = false
		compose.setContent {
			CleanMindTheme(darkTheme = false) {
				SettingsScreen(
					SettingsUiState(isLoading = false),
					{},
					{},
					{},
					storageContent = {},
					onOpenAI = { opened = true },
				)
			}
		}
		compose.onNodeWithText("Inteligencia artificial").performScrollTo().performClick()
		assertTrue(opened)
	}
}
