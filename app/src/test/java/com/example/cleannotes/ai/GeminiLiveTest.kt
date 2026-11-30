package com.example.cleannotes.ai

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.providers.gemini.GeminiProvider
import com.example.cleannotes.ai.services.*
import com.example.cleannotes.ai.tools.Workspace
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.NoteFolder
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.blocks.BlockType
import com.example.cleannotes.model.blocks.textBlock
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in checks against the real API, skipped unless GEMINI_API_KEY is set. They send fictitious
 * data and spend a little of the key's quota. See `.env.example`.
 */
class GeminiLiveTest {
	private val provider = GeminiProvider()
	private val key = System.getenv("GEMINI_API_KEY").orEmpty().trim()
	private val model =
		System.getenv("GEMINI_MODEL").orEmpty().ifBlank { provider.defaultModel }

	private fun assumeAvailable() {
		assumeTrue("GEMINI_API_KEY no definida", key.isNotEmpty())
		assumeTrue("AI_ENABLED=false", System.getenv("AI_ENABLED") != "false")
	}

	private suspend fun answer(request: AIRequest) =
		(provider.stream(request, key).toList().last() as AIEvent.Completed).response.message

	@Test
	fun `real key connects and streams a short answer`() = runBlocking {
		assumeAvailable()
		provider.testConnection(model, key)
		val message =
			answer(
				AIRequest(model, "Responde en una palabra.", listOf(AIMessage.User("Di hola")), 512)
			)
		assertTrue(message.text.isNotBlank())
	}

	@Test
	fun `real model accepts every editor schema`() = runBlocking {
		assumeAvailable()
		val workspace = Workspace(emptyList(), emptyList(), AISettings(enabled = true), NOW)
		val line = EditorLine("paragraph", "Hay que comprar pan y llamar a Ana el lunes.")
		listOf(EditorTask.STEPS, EditorTask.TITLE, EditorTask.TAGS).forEach { task ->
			val plan = EditorAssist.plan(EditorRequest(task, listOf(line)))
			val message =
				answer(
					AIRequest(
						model,
						plan.task,
						listOf(AIMessage.User("${plan.defaultPrompt}\n${plan.data}")),
						2_048,
						responseSchema = plan.schema,
					)
				)
			assertNotNull(task.name, plan.read(message.text, workspace).draft)
		}
	}

	@Test
	fun `real model organises the notebook with the tools`() = runBlocking {
		assumeAvailable()
		val world =
			AIWorld(AISettings(enabled = true, allowNotes = true, allowTasks = true))
		world.repository.folders.value = listOf(NoteFolder(1, "Antigua"))
		world.note(1, "Receta de pan", "Harina, agua y sal")
		world.note(2, "Borrador sin valor", "asdf")
		world.repository.notes[3] =
			Note(
				3,
				"Compra",
				NoteDocument(
						blocks =
							listOf(
								textBlock("Leche", BlockType.CHECKLIST, id = "a"),
								textBlock("Huevos", BlockType.CHECKLIST, id = "b"),
							)
					)
					.encode(),
				NOW,
			)
		world.repository.publish()
		world.task(4, "Llamar al dentista", "2026-11-30T09:00")
		val service =
			AIService(
				world.settings,
				world.store,
				setOf(provider),
				world.repository,
				ContextService(),
				world.tools,
				world.conversation,
				world.usage,
				ProposalFactory(world.applied),
				SmartFeatures(),
				world.clock,
			)
		world.store.files[apiKeyName(AIProviderId.GEMINI)] = key
		world.settings.update { it.copy(model = model) }
		val prompt =
			"Haz estos cambios: crea la carpeta Cocina y mueve ahí la receta; elimina la nota " +
				"Borrador sin valor; elimina la carpeta Antigua; en la nota Compra marca Leche, " +
				"borra Huevos y añade la casilla Pan; pon la etiqueta casa a Compra; y elimina " +
				"la tarea del dentista."
		val outcome =
			service.run(AICommand(prompt, AIScreenContext(), AIMode.ASK, 15)).toList().outcome
		assertEquals(0, world.repository.writes)
		val executor =
			ActionExecutor(world.repository, world.settings, world.applied, world.clock)
		// In the order proposed, as "confirm all" does.
		outcome.proposals.forEach {
			println("${it.action}")
			executor.execute(it)
		}
		val notes = world.repository.notes
		assertEquals(setOf(1, 3), notes.keys)
		val folders = world.repository.folders.value
		assertEquals(listOf("Cocina"), folders.map { it.name })
		assertEquals(folders.single().id, notes.getValue(1).folderId)
		val compra = notes.getValue(3).document
		assertEquals(listOf("casa"), compra.tags)
		assertEquals(
			listOf("Leche" to true, "Pan" to false),
			compra.blocks!!.filter { it.text.isNotBlank() }.map { it.text to it.checked },
		)
	}
}
