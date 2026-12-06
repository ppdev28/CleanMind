package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.*
import com.example.cleannotes.ai.tools.*
import com.example.cleannotes.ai.tools.TaskTools.dailyContext
import com.example.cleannotes.model.*
import javax.inject.Inject
import kotlinx.serialization.json.*

data class SmartResult(
	val text: String,
	/** Each change with whether it starts selected. */
	val proposals: List<Pair<AIAction, Boolean>> = emptyList(),
	val noteIds: List<Int> = emptyList(),
	val notice: String? = null,
	val draft: EditorDraft? = null,
	val studyDraft: com.example.cleannotes.study.StudyOutline? = null,
)

sealed interface SmartPlan {
	/** Nothing worth sending: answered on the device without spending quota. */
	data class Local(val text: String) : SmartPlan

	class Request(
		val task: String,
		val defaultPrompt: String,
		/** Null for a streamed text answer. */
		val schema: JsonObject?,
		val data: String?,
		/** Sends nothing but the task and its data, and leaves no trace in the history. */
		val isolated: Boolean = false,
		val read: (answer: String, workspace: Workspace) -> SmartResult,
	) : SmartPlan
}

/**
 * Focused features. Structured ones ask for JSON matching a schema and turn it into proposals; ids,
 * dates and lengths in the answer are validated before anything is shown.
 */
class SmartFeatures @Inject constructor() {
	fun plan(command: AICommand, workspace: Workspace): SmartPlan =
		when (command.mode) {
			AIMode.ASK -> error("ASK no es una función dirigida")
			AIMode.BRAIN_DUMP -> brainDump(workspace)
			AIMode.BREAKDOWN -> breakdown(command, workspace)
			AIMode.PLAN_DAY -> planDay(command, workspace)
			AIMode.PRIORITIZE -> prioritize(workspace)
			AIMode.SUMMARIZE -> summarize(command, workspace)
			AIMode.EDIT -> edit(command, workspace)
			AIMode.STUDY_OUTLINE -> StudyOutlinePlan.build(command, workspace.settings)
		}

	private fun edit(command: AICommand, workspace: Workspace): SmartPlan {
		allow(workspace.settings.allowNotes)
		return EditorAssist.plan(command.edit ?: throw AIException(AIErrorKind.EMPTY_INPUT))
	}

	private fun brainDump(workspace: Workspace): SmartPlan {
		val settings = workspace.settings
		allow(settings.allowNotes || settings.allowTasks)
		val schema =
			JsonSchema.obj(
				"summary" to JsonSchema.string("Una frase sobre lo encontrado.", 300),
				"items" to
					JsonSchema.array(
						"Elementos independientes.",
						JsonSchema.obj(
							"kind" to
								JsonSchema.string("Tipo.", options = listOf("task", "note")),
							"title" to JsonSchema.string("Título breve.", 120),
							"details" to JsonSchema.string("Detalle opcional.", 1_000),
							"due" to
								JsonSchema.string(
									"YYYY-MM-DDTHH:mm, solo si el texto da una fecha.",
									19,
								),
							"folder" to JsonSchema.string("Carpeta para una nota.", 40),
							"checklist" to
								JsonSchema.array(
									"Casillas de una lista.",
									JsonSchema.string("Elemento.", 200),
									20,
								),
							required = listOf("kind", "title"),
						),
						MAX_ITEMS,
					),
				required = listOf("items"),
			)
		return SmartPlan.Request(
			"""
			Separa el volcado de ideas del usuario en elementos independientes, sin añadir nada que no haya escrito.
			- task: una acción que hay que hacer, incluidos los recordatorios.
			- note: una idea, un pensamiento o información. Una lista (por ejemplo, la compra) es una sola note con checklist.
			- due solo si el texto indica día u hora; si indica día sin hora, usa las 09:00.
			- folder solo si encaja claramente una carpeta del contexto.
			- Si hay más de $MAX_ITEMS elementos, dilo en summary: el resto se podrá volcar después.
			"""
				.trimIndent(),
			"",
			schema,
			null,
		) { answer, current ->
			val json = parse(answer, schema)
			var droppedDates = 0
			var refused = 0
			val actions =
				ToolArgs(json).objects("items").mapNotNull { item ->
					val title = item.text("title") ?: return@mapNotNull null
					val steps = item.texts("checklist")
					if (item.text("kind") == "task") {
						if (!current.settings.allowTasks) {
							refused++
							return@mapNotNull null
						}
						val due =
							item.text("due")?.let { text ->
								AIDates.parseDateTime(text)
									?.takeIf { it > current.now }
									.also { if (it == null) droppedDates++ }
							}
						val details =
							(listOfNotNull(item.text("details")) + steps.map { "- $it" })
								.joinToString("\n")
						AIAction.CreateTask(title, details, due)
					} else {
						if (!current.settings.allowNotes) {
							refused++
							return@mapNotNull null
						}
						val folder =
							item.text("folder")?.let {
								runCatching { normalizedFolderName(it) }.getOrNull()
							}
						AIAction.CreateNote(title, item.text("details").orEmpty(), folder, steps)
					}
				}
			val notice =
				listOfNotNull(
						"Se quitaron fechas pasadas o no válidas ($droppedDates)."
							.takeIf { droppedDates > 0 },
						"Faltan permisos para proponer $refused elementos."
							.takeIf { refused > 0 },
					)
					.joinToString(" ")
					.ifEmpty { null }
			SmartResult(
				ToolArgs(json).text("summary")
					?: if (actions.isEmpty()) "No he encontrado nada que guardar."
					else "Revisa lo que he separado.",
				actions.distinct().map { it to true },
				notice = notice,
			)
		}
	}

	private fun breakdown(command: AICommand, workspace: Workspace): SmartPlan {
		allow(workspace.settings.allowNotes)
		val source = openItem(command, workspace)
		if (source == null && command.prompt.isBlank()) throw AIException(AIErrorKind.EMPTY_INPUT)
		val minutes = command.stepMinutes.coerceIn(1, 120)
		val schema =
			JsonSchema.obj(
				"title" to JsonSchema.string("Nombre breve de lo que se divide.", 100),
				"steps" to
					JsonSchema.array(
						"Pasos en orden.",
						JsonSchema.obj(
							"text" to JsonSchema.string("Acción concreta.", 180),
							"minutes" to JsonSchema.integer("Duración estimada.", 1, 240),
							required = listOf("text", "minutes"),
						),
						12,
					),
				required = listOf("title", "steps"),
			)
		return SmartPlan.Request(
			"Divide la tarea en pasos pequeños y concretos de como máximo $minutes minutos " +
				"cada uno. El primero debe ser muy fácil de empezar. Usa los menos pasos " +
				"posibles y no repitas casillas que ya existan.",
			"Divide en pasos la nota abierta.",
			schema,
			source?.let { workspace.detail(it, 0, ContextService.OPEN_NOTE_CHARS).toString() },
		) { answer, current ->
			val json = ToolArgs(parse(answer, schema))
			val steps =
				json.objects("steps").mapNotNull { step ->
					step.text("text")?.let { "$it (≈${step.int("minutes")} min)" }
				}
			if (steps.isEmpty()) throw AIException(AIErrorKind.INVALID_OUTPUT)
			val note = source?.id?.let(current::find)?.takeUnless { it.isReminder }
			val title = note?.title ?: source?.title ?: json.text("title") ?: "tarea"
			val action =
				if (note != null) AIAction.AddSubtasks(requireNotNull(note.id), steps)
				else AIAction.CreateNote("Pasos: $title".take(120), checklist = steps)
			SmartResult("He dividido «$title» en ${steps.size} pasos.", listOf(action to true))
		}
	}

	private fun planDay(command: AICommand, workspace: Workspace): SmartPlan {
		allow(workspace.settings.allowTasks)
		if (workspace.pendingTasks().isEmpty() && command.prompt.isBlank())
			return SmartPlan.Local(
				"No tienes tareas pendientes. Escribe qué quieres hacer y te propongo un orden."
			)
		val today = AIDates.parseDay(AIDates.day(workspace.now))!!
		val data = (workspace.dailyContext(today) as ToolOutcome.Data).result.toString()
		val schema =
			JsonSchema.obj(
				"day" to JsonSchema.string("Día planificado, YYYY-MM-DD.", 10),
				"intro" to JsonSchema.string("Una frase.", 300),
				"blocks" to
					JsonSchema.array(
						"Bloques realistas.",
						JsonSchema.obj(
							"task_id" to JsonSchema.integer("Id de una tarea existente.", 1),
							"title" to JsonSchema.string("Qué hacer.", 120),
							"start" to JsonSchema.string("Hora HH:mm.", 5),
							"minutes" to JsonSchema.integer("Duración estimada.", 5, 240),
							"reason" to JsonSchema.string("Por qué ahora.", 200),
							required = listOf("title", "minutes"),
						),
						MAX_BLOCKS,
					),
				"left_out" to JsonSchema.string("Qué puede esperar.", 300),
				required = listOf("day", "blocks"),
			)
		return SmartPlan.Request(
			"Propón un plan para un día (hoy salvo que el usuario pida otro). Máximo " +
				"$MAX_BLOCKS bloques, con margen y descansos; es mejor poco y posible. Prioriza " +
				"lo vencido y lo que tenga fecha. No inventes compromisos ni fechas límite. Las " +
				"duraciones son estimaciones.",
			"Organiza mi día.",
			schema,
			data,
		) { answer, current ->
			val json = ToolArgs(parse(answer, schema))
			val day = json.text("day")?.let(AIDates::parseDay) ?: today
			val pending = current.pendingTasks().associateBy { it.id }
			val proposals = mutableListOf<Pair<AIAction, Boolean>>()
			val ids = mutableListOf<Int>()
			val lines =
				json.objects("blocks").mapNotNull { block ->
					val title = block.text("title") ?: return@mapNotNull null
					val task = block.int("task_id")?.let { pending[it] }
					val start =
						block.text("start")?.let {
							AIDates.parseDateTime("${AIDates.day(day)}T$it")
						}
					task?.id?.let { id ->
						ids += id
						// A reminder is a new commitment, so it is offered unselected.
						if (
							task.document.reminder == null &&
								start != null &&
								start > current.now
						)
							proposals += AIAction.UpdateTask(id, dueAt = start) to false
					}
					buildString {
						append("- ")
						start?.let { append(AIDates.dateTime(it).takeLast(5)).append(" · ") }
						append(task?.title ?: title)
						append(" (≈").append(block.int("minutes")).append(" min)")
						block.text("reason")?.let { append(": ").append(it) }
					}
				}
			SmartResult(
				listOfNotNull(
						json.text("intro"),
						"Plan para el ${AIDates.day(day)}:\n" + lines.joinToString("\n"),
						json.text("left_out")?.let { "Puede esperar: $it" },
					)
					.joinToString("\n\n"),
				proposals.distinct(),
				ids.distinct(),
				"Puedes añadir avisos marcando las propuestas.".takeIf { proposals.isNotEmpty() },
			)
		}
	}

	private fun prioritize(workspace: Workspace): SmartPlan {
		allow(workspace.settings.allowTasks)
		val pending = workspace.pendingTasks()
		if (pending.isEmpty()) return SmartPlan.Local("No tienes tareas pendientes.")
		val data =
			JsonArray(pending.take(MAX_CANDIDATES).map { workspace.summary(it) }).toString()
		val schema =
			JsonSchema.obj(
				"ordered" to
					JsonSchema.array(
						"De más a menos prioritaria.",
						JsonSchema.obj(
							"task_id" to JsonSchema.integer("Id de la tarea.", 1),
							"priority" to
								JsonSchema.string(
									"Prioridad propuesta.",
									options = listOf("alta", "media", "baja"),
								),
							"reason" to JsonSchema.string("Motivo breve.", 200),
							required = listOf("task_id", "priority", "reason"),
						),
						MAX_RANKED,
					),
				"advice" to JsonSchema.string("Primer paso recomendado.", 300),
				required = listOf("ordered"),
			)
		return SmartPlan.Request(
			"Propón prioridades para las tareas según fechas de aviso, urgencia, importancia, " +
				"duración probable y dependencias que se deduzcan del texto. Muestra como máximo " +
				"$MAX_RANKED. No inventes fechas límite ni compromisos; si no hay datos, dilo.",
			"¿Por dónde empiezo?",
			schema,
			data,
		) { answer, current ->
			val json = ToolArgs(parse(answer, schema))
			val tasks = current.pendingTasks().associateBy { it.id }
			val ranked =
				json
					.objects("ordered")
					.mapNotNull { item -> tasks[item.int("task_id")]?.let { it to item } }
					.distinctBy { it.first.id }
			if (ranked.isEmpty()) throw AIException(AIErrorKind.INVALID_OUTPUT)
			val lines =
				ranked.mapIndexed { index, (task, item) ->
					"${index + 1}. ${task.title} · ${item.text("priority")}\n" +
						item.text("reason").orEmpty()
				}
			SmartResult(
				listOfNotNull(lines.joinToString("\n"), json.text("advice")).joinToString("\n\n"),
				noteIds = ranked.mapNotNull { it.first.id },
				notice =
					if (pending.size > MAX_CANDIDATES)
						"Solo se han valorado $MAX_CANDIDATES de ${pending.size} tareas."
					else null,
			)
		}
	}

	private fun summarize(command: AICommand, workspace: Workspace): SmartPlan {
		val source = openItem(command, workspace)
		if (source == null && command.prompt.isBlank()) throw AIException(AIErrorKind.EMPTY_INPUT)
		val cut = source != null && source.searchableText.length > MAX_SUMMARY_CHARS
		return SmartPlan.Request(
			"Resume de forma breve y fiel: las ideas principales en pocas líneas y, solo si las " +
				"hay, una lista de acciones. No inventes datos.",
			"Resume la nota abierta.",
			null,
			source?.let { workspace.detail(it, 0, MAX_SUMMARY_CHARS).toString() },
		) { answer, current ->
			val note = source?.id?.let(current::find)?.takeUnless { it.isReminder }
			SmartResult(
				answer,
				listOfNotNull(
					note?.id?.let {
						AIAction.UpdateNote(
							it,
							appendText = "Resumen:\n${answer.trim()}".take(4_000),
						) to false
					}
				),
				notice = "La nota es muy larga: solo se ha resumido el principio.".takeIf { cut },
			)
		}
	}

	/** The open item, refusing clearly when it exists but its permission is off. */
	private fun openItem(command: AICommand, workspace: Workspace): Note? {
		val id = command.screen.noteId ?: return null
		return workspace.find(id) ?: throw AIException(AIErrorKind.PERMISSION_REQUIRED)
	}

	private fun allow(granted: Boolean) {
		if (!granted) throw AIException(AIErrorKind.PERMISSION_REQUIRED)
	}

	private fun parse(answer: String, schema: JsonObject): JsonObject {
		val raw =
			runCatching { Json.parseToJsonElement(answer) as? JsonObject }.getOrNull()
				?: throw AIException(AIErrorKind.INVALID_OUTPUT)
		val json = JsonSchema.clip(schema, raw).jsonObject
		if (JsonSchema.validate(schema, json, "respuesta") != null)
			throw AIException(AIErrorKind.INVALID_OUTPUT)
		return json
	}

	private companion object {
		const val MAX_ITEMS = 15
		const val MAX_BLOCKS = 5
		const val MAX_RANKED = 7
		const val MAX_CANDIDATES = 30
		const val MAX_SUMMARY_CHARS = 24_000
	}
}
