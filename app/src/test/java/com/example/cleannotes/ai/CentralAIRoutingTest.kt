package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIEvent
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.domain.AIRequest
import com.example.cleannotes.ai.domain.AIResponse
import com.example.cleannotes.ai.domain.AIRoutingMode
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.ai.domain.AIToolCall
import com.example.cleannotes.ai.domain.AIUsage
import com.example.cleannotes.ai.providers.central.CentralAIGateway
import com.example.cleannotes.ai.providers.central.SyncAIStatusResponse
import com.example.cleannotes.ai.services.AICommand
import com.example.cleannotes.ai.services.AIService
import com.example.cleannotes.ai.services.AIUpdate
import com.example.cleannotes.ai.services.ActionExecutor
import com.example.cleannotes.ai.services.AppliedActions
import com.example.cleannotes.ai.services.ContextService
import com.example.cleannotes.ai.services.ProposalFactory
import com.example.cleannotes.ai.services.SmartFeatures
import com.example.cleannotes.ai.tools.ToolRegistry
import com.example.cleannotes.presentation.ui.ai.AISettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeCentralGateway(
	var linked: Boolean = true,
	var status: SyncAIStatusResponse = SyncAIStatusResponse(
		configured = true,
		enabled = true,
		provider = "gemini",
		model = "gemini-3.5-flash-lite",
	),
	var streamBlock: (AIRequest, String) -> Flow<AIEvent> = { _, _ ->
		flow {
			emit(AIEvent.TextDelta("Respuesta central"))
			emit(
				AIEvent.Completed(
					AIResponse(AIMessage.Assistant("Respuesta central"), AIUsage(10, 5, 15))
				)
			)
		}
	},
) : CentralAIGateway {
	val requests = mutableListOf<Pair<AIRequest, String>>()
	var statusCalls = 0
	var testCalls = 0

	override fun isLinked(): Boolean = linked

	override suspend fun fetchStatus(): SyncAIStatusResponse {
		statusCalls++
		return status
	}

	override fun stream(request: AIRequest, agent: String): Flow<AIEvent> {
		requests += request to agent
		return streamBlock(request, agent)
	}

	override suspend fun testConnection(): SyncAIStatusResponse {
		testCalls++
		if (!status.configured) throw AIException(AIErrorKind.NOT_CONFIGURED)
		if (!status.enabled) throw AIException(AIErrorKind.DISABLED)
		return status
	}
}

@OptIn(ExperimentalCoroutinesApi::class)
class CentralAIRoutingTest {
	private val dispatcher = StandardTestDispatcher()

	@Before fun setUp() = Dispatchers.setMain(dispatcher)
	@After fun tearDown() = Dispatchers.resetMain()

	private fun createService(world: AIWorld, gateway: CentralAIGateway): AIService =
		AIService(
			world.settings,
			world.store,
			setOf(world.provider),
			world.repository,
			ContextService(),
			ToolRegistry(),
			world.conversation,
			world.usage,
			ProposalFactory(AppliedActions()),
			SmartFeatures(),
			world.clock,
			gateway,
		)

	@Test
	fun autoModeUsesCentralWithoutRequiringLocalApiKey() = runTest(dispatcher) {
		val world = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
			hasKey = false,
		)
		val gateway = FakeCentralGateway(linked = true)
		val service = createService(world, gateway)

		val updates = service.run(AICommand("Hola servidor")).toList()
		val finished = updates.last() as AIUpdate.Finished
		assertEquals("Respuesta central", finished.outcome.text)
		assertEquals(1, gateway.requests.size)
		assertEquals("notes", gateway.requests.single().second)
		assertTrue(world.provider.requests.isEmpty())
	}

	@Test
	fun autoModeFallsBackToByokBeforeTextOnlyWhenLocalKeyExists() = runTest(dispatcher) {
		for (eligibleKind in listOf(
			AIErrorKind.NOT_CONFIGURED,
			AIErrorKind.DISABLED,
			AIErrorKind.NETWORK,
			AIErrorKind.TIMEOUT,
		)) {
			// With local key: falls back cleanly to local provider.
			val withKey = AIWorld(
				AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
				hasKey = true,
			)
			withKey.provider.script.addLast(Step.Reply("Respuesta BYOK local"))
			val failingGateway = FakeCentralGateway(
				linked = true,
				streamBlock = { _, _ -> flow { throw AIException(eligibleKind, retryable = eligibleKind == AIErrorKind.TIMEOUT) } },
			)
			val okUpdates = createService(withKey, failingGateway).run(AICommand("Ayuda")).toList()
			val finished = okUpdates.last() as AIUpdate.Finished
			assertEquals("Expected BYOK fallback for $eligibleKind", "Respuesta BYOK local", finished.outcome.text)
			assertEquals(1, failingGateway.requests.size)
			assertEquals(1, withKey.provider.requests.size)

			// Without local key: propagates central error (no crash, no local call).
			val withoutKey = AIWorld(
				AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
				hasKey = false,
			)
			val noKeyGateway = FakeCentralGateway(
				linked = true,
				streamBlock = { _, _ -> flow { throw AIException(eligibleKind, retryable = false) } },
			)
			val failUpdates = createService(withoutKey, noKeyGateway).run(AICommand("Ayuda")).toList()
			val failed = failUpdates.last() as AIUpdate.Failed
			assertEquals(eligibleKind, failed.kind)
			assertTrue(withoutKey.provider.requests.isEmpty())
		}
	}

	@Test
	fun autoModeNeverFallsBackAfterTextEmittedOrOnAuthAndRateLimitErrors() = runTest(dispatcher) {
		// Partial text emitted before NETWORK failure -> must NOT silently fallback to BYOK.
		val partialWorld = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
			hasKey = true,
		)
		partialWorld.provider.script.addLast(Step.Reply("No debería usarse"))
		val partialGateway = FakeCentralGateway(
			linked = true,
			streamBlock = { _, _ ->
				flow {
					emit(AIEvent.TextDelta("Inicio parcial..."))
					throw AIException(AIErrorKind.NETWORK)
				}
			},
		)
		val partialUpdates = createService(partialWorld, partialGateway).run(AICommand("Pregunta")).toList()
		val partialFailed = partialUpdates.last() as AIUpdate.Failed
		assertEquals(AIErrorKind.NETWORK, partialFailed.kind)
		assertEquals("Inicio parcial...", partialFailed.partial.text)
		assertTrue(partialWorld.provider.requests.isEmpty())

		// Auth (401), Access Denied (403) and Rate Limit (429) -> must NOT fallback to BYOK.
		for (nonFallbackKind in listOf(
			AIErrorKind.AUTHENTICATION,
			AIErrorKind.ACCESS_DENIED,
			AIErrorKind.RATE_LIMIT,
		)) {
			val world = AIWorld(
				AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
				hasKey = true,
			)
			world.provider.script.addLast(Step.Reply("No debería usarse"))
			val gw = FakeCentralGateway(
				linked = true,
				streamBlock = { _, _ -> flow { throw AIException(nonFallbackKind, retryable = false) } },
			)
			val updates = createService(world, gw).run(AICommand("Pregunta")).toList()
			val failed = updates.last() as AIUpdate.Failed
			assertEquals(nonFallbackKind, failed.kind)
			assertTrue("Must not fallback for $nonFallbackKind", world.provider.requests.isEmpty())
		}
	}

	@Test
	fun centralOnlyNeverFallsBackAndRequiresLinkedServer() = runTest(dispatcher) {
		val linkedWorld = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.CENTRAL_ONLY),
			hasKey = true,
		)
		linkedWorld.provider.script.addLast(Step.Reply("Nunca debe ejecutarse"))
		val failingGateway = FakeCentralGateway(
			linked = true,
			streamBlock = { _, _ -> flow { throw AIException(AIErrorKind.NETWORK) } },
		)
		val fail1 = createService(linkedWorld, failingGateway).run(AICommand("Hola")).toList().last() as AIUpdate.Failed
		assertEquals(AIErrorKind.NETWORK, fail1.kind)
		assertTrue(linkedWorld.provider.requests.isEmpty())

		val unlinkedWorld = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.CENTRAL_ONLY),
			hasKey = true,
		)
		val unlinkedGateway = FakeCentralGateway(linked = false)
		val fail2 = createService(unlinkedWorld, unlinkedGateway).run(AICommand("Hola")).toList().last() as AIUpdate.Failed
		assertEquals(AIErrorKind.NOT_CONFIGURED, fail2.kind)
		assertTrue(unlinkedWorld.provider.requests.isEmpty())
	}

	@Test
	fun localByokAlwaysUsesLocalProviderEvenWhenCentralIsLinked() = runTest(dispatcher) {
		val world = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.LOCAL_BYOK),
			hasKey = true,
		)
		world.provider.script.addLast(Step.Reply("Respuesta directa BYOK"))
		val gateway = FakeCentralGateway(linked = true)

		val finished = createService(world, gateway).run(AICommand("Hola local")).toList().last() as AIUpdate.Finished
		assertEquals("Respuesta directa BYOK", finished.outcome.text)
		assertTrue(gateway.requests.isEmpty())
		assertEquals(1, world.provider.requests.size)
	}

	@Test
	fun centralToolCallsRequireExplicitUserConfirmationBeforeWriting() = runTest(dispatcher) {
		val world = AIWorld(
			AISettings(enabled = true, allowNotes = true, routingMode = AIRoutingMode.AUTO),
			hasKey = false,
		)
		var round = 0
		val gateway = FakeCentralGateway(
			linked = true,
			streamBlock = { _, _ ->
				round++
				flow {
					if (round == 1) {
						val call = AIToolCall(
							id = "call-1",
							name = "create_note",
							arguments = buildJsonObject {
								put("title", "Nota propuesta por servidor")
								put("text", "Contenido pendiente de confirmar")
							},
						)
						emit(AIEvent.Completed(AIResponse(AIMessage.Assistant("", listOf(call)), AIUsage(10, 10, 20))))
					} else {
						emit(AIEvent.TextDelta("He preparado la propuesta."))
						emit(AIEvent.Completed(AIResponse(AIMessage.Assistant("He preparado la propuesta."), AIUsage(5, 5, 10))))
					}
				}
			},
		)

		val finished = createService(world, gateway).run(AICommand("Crea una nota")).toList().last() as AIUpdate.Finished
		assertEquals(1, finished.outcome.proposals.size)
		// Guard: zero writes in repository before explicit confirmation.
		assertTrue("AIService must never persist before user confirmation", world.repository.notes.isEmpty())

		// Only ActionExecutor persists after explicit confirmation.
		val executor = ActionExecutor(world.repository, world.settings, AppliedActions(), world.clock)
		val createdId = executor.execute(finished.outcome.proposals.single())
		assertNotNull(createdId)
		assertEquals(1, world.repository.notes.size)
		assertEquals("Nota propuesta por servidor", world.repository.notes.values.single().title)
	}

	@Test
	fun settingsViewModelPersistsRoutingModeAndTestsActiveRoute() = runTest(dispatcher) {
		val world = AIWorld(AISettings(enabled = true), hasKey = true)
		val gateway = FakeCentralGateway(linked = true)
		val vm = AISettingsViewModel(
			world.settings,
			world.store,
			setOf(world.provider),
			world.usage,
			world.conversation,
			gateway,
		)
		advanceUntilIdle()
		assertTrue(vm.state.value.isServerLinked)
		assertNotNull(vm.state.value.centralStatus)

		// Default AUTO + linked -> testConnection hits central gateway.
		vm.testConnection()
		advanceUntilIdle()
		assertEquals(1, gateway.testCalls)
		assertTrue(vm.state.value.message?.isError == false)

		// Switch to LOCAL_BYOK -> persisted & testConnection hits local BYOK provider.
		vm.setRoutingMode(AIRoutingMode.LOCAL_BYOK)
		advanceUntilIdle()
		assertEquals(AIRoutingMode.LOCAL_BYOK, world.settings.value.value.routingMode)
		vm.testConnection()
		advanceUntilIdle()
		assertEquals(1, gateway.testCalls)
		assertEquals(1, world.provider.keys.size)

		// Switch to CENTRAL_ONLY -> persisted & hits central again.
		vm.setRoutingMode(AIRoutingMode.CENTRAL_ONLY)
		advanceUntilIdle()
		assertEquals(AIRoutingMode.CENTRAL_ONLY, world.settings.value.value.routingMode)
		vm.testConnection()
		advanceUntilIdle()
		assertEquals(2, gateway.testCalls)
	}
}
