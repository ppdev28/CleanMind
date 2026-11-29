package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.AIEvent
import com.example.cleannotes.ai.domain.AIMessage
import com.example.cleannotes.ai.domain.AIRequest
import com.example.cleannotes.ai.providers.gemini.GeminiProvider
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in check against the real API, skipped unless GEMINI_API_KEY is set. It sends one fictitious
 * sentence and spends a few tokens of the key's quota. See `.env.example`.
 */
class GeminiLiveTest {
	@Test
	fun `real key connects and streams a short answer`() = runBlocking {
		val key = System.getenv("GEMINI_API_KEY").orEmpty().trim()
		assumeTrue("GEMINI_API_KEY no definida", key.isNotEmpty())
		assumeTrue("AI_ENABLED=false", System.getenv("AI_ENABLED") != "false")
		val provider = GeminiProvider()
		val model = System.getenv("GEMINI_MODEL").orEmpty().ifBlank { provider.defaultModel }
		provider.testConnection(model, key)
		val events =
			provider
				.stream(
					AIRequest(model, "Responde en una palabra.", listOf(AIMessage.User("Di hola")), 512),
					key,
				)
				.toList()
		assertTrue((events.last() as AIEvent.Completed).response.message.text.isNotBlank())
	}
}
