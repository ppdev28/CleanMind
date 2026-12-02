package com.example.cleannotes.ai

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.cleannotes.ai.data.DataStoreAISettingsRepository
import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.services.UsageService
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AIStorageTest {
	@get:Rule val folder = TemporaryFolder()
	private val scope = CoroutineScope(Dispatchers.IO + Job())
	private var now = 1_800_000_000_000L
	private val dataStore by lazy {
		PreferenceDataStoreFactory.create(scope = scope) {
			File(folder.root, "ai.preferences_pb")
		}
	}

	@After fun close() = scope.cancel()

	private fun refusal(block: suspend () -> Unit) =
		assertThrows(AIException::class.java) { runBlocking { block() } }.kind

	@Test
	fun `ai and data access are off until the user enables them`() = runBlocking {
		val settings = DataStoreAISettingsRepository(dataStore).settings.first()
		assertFalse(settings.enabled)
		assertFalse(settings.allowNotes)
		assertFalse(settings.allowTasks)
		assertFalse(settings.saveHistory)
	}

	@Test
	fun `settings persist and limits are clamped`() = runBlocking {
		val repository = DataStoreAISettingsRepository(dataStore)
		repository.update {
			it.copy(
				enabled = true,
				model = "  gemini-3.8-flash ",
				requestsPerMinute = 9_999,
				requestsPerDay = -4,
				maxOutputTokens = 1,
				customInstructions = "x".repeat(5_000),
			)
		}
		val saved = repository.settings.first()
		assertTrue(saved.enabled)
		assertEquals("gemini-3.8-flash", saved.model)
		assertEquals(30, saved.requestsPerMinute)
		assertEquals(1, saved.requestsPerDay)
		assertEquals(512, saved.maxOutputTokens)
		assertEquals(AISettings.MAX_INSTRUCTIONS, saved.customInstructions.length)
	}

	@Test
	fun `minute limit frees up after a minute and survives a new service`() = runBlocking {
		val settings = AISettings(requestsPerMinute = 2, requestsPerDay = 10)
		val usage = UsageService(dataStore, { now })
		usage.reserveRequest(settings)
		usage.reserveRequest(settings)
		val restarted = UsageService(dataStore, { now })
		assertEquals(AIErrorKind.LOCAL_MINUTE_LIMIT, refusal { restarted.reserveRequest(settings) })
		assertEquals(2, restarted.usage.first().requestsToday)
		now += 60_001
		restarted.reserveRequest(settings)
		assertEquals(3, restarted.usage.first().requestsToday)
	}

	@Test
	fun `daily request and token limits reset on a new day while totals remain`() = runBlocking {
		val settings = AISettings(requestsPerDay = 1, dailyTokenLimit = 1_000)
		val usage = UsageService(dataStore, { now })
		usage.reserveRequest(settings)
		assertEquals(AIErrorKind.LOCAL_DAY_LIMIT, refusal { usage.reserveRequest(settings) })
		usage.record(AIUsage(700, 300, 1_000))
		assertEquals(
			AIErrorKind.TOKEN_BUDGET,
			refusal { usage.reserveRequest(settings.copy(requestsPerDay = 9)) },
		)
		now += 2 * 24 * 60 * 60 * 1_000L
		usage.reserveRequest(settings)
		val snapshot = usage.usage.first()
		assertEquals(1, snapshot.requestsToday)
		assertEquals(0L, snapshot.tokensToday)
		assertEquals(2L, snapshot.totalRequests)
		assertEquals(700L, snapshot.totalInputTokens)
		assertEquals(300L, snapshot.totalOutputTokens)
	}

	@Test
	fun `dates are strict`() {
		val at = AIDates.parseDateTime("2026-12-01T09:30")!!
		assertEquals("2026-12-01T09:30", AIDates.dateTime(at))
		assertEquals(at, AIDates.parseDateTime("2026-12-01T09:30:00"))
		listOf("2026-02-30T10:00", "mañana", "2026-12-01", "2026-12-01T25:00", "2026-12-01T09:30Z")
			.forEach { assertNull(it, AIDates.parseDateTime(it)) }
		assertNull(AIDates.parseDay("2026-13-01"))
		assertNotNull(AIDates.parseDay("2026-12-31"))
	}
}
