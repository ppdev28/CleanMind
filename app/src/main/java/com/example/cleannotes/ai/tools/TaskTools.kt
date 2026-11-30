package com.example.cleannotes.ai.tools

import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.model.*
import kotlinx.serialization.json.*

/** Tasks are the app's reminders; their steps are the checklist of a note. */
internal object TaskTools {
	val repeats = listOf("none", "day", "week", "month")

	private val id = "id" to JsonSchema.integer("Id de la tarea.", 1)
	private val due =
		"due" to
			JsonSchema.string(
				"Fecha y hora local YYYY-MM-DDTHH:mm. Solo si el usuario la ha indicado.",
				19,
			)

	val all =
		listOf(
			AITool(
				"list_tasks",
				"Lista tareas y recordatorios, ordenados por fecha de aviso.",
				JsonSchema.obj(
					"status" to
						JsonSchema.string(
							"Estado.",
							options = listOf("pending", "completed", "all"),
						),
					"due_before" to
						JsonSchema.string("Con aviso hasta este día incluido, YYYY-MM-DD.", 10),
					"limit" to JsonSchema.integer("Máximo de resultados.", 1, 50),
					"offset" to
						JsonSchema.integer("Resultados que se saltan, para ver los siguientes."),
				),
				needsTasks,
			) { args ->
				val status = args.text("status") ?: "pending"
				val before = args.text("due_before")?.let { day(it) + DAY_MILLIS }
				val found =
					notes
						.filter { it.isTask }
						.filter {
							status == "all" ||
								(status == "completed") == it.document.reminderCompleted
						}
						.filter {
							before == null ||
								(it.document.reminder?.at ?: Long.MAX_VALUE) < before
						}
						.sortedBy { it.document.reminder?.at ?: Long.MAX_VALUE }
				val skipped = args.int("offset") ?: 0
				val shown = found.drop(skipped).take(args.int("limit") ?: 15)
				ToolOutcome.Data(
					buildJsonObject {
						put("total", found.size)
						put("tareas", JsonArray(shown.map { summary(it) }))
						if (skipped + shown.size < found.size)
							put("siguiente_offset", skipped + shown.size)
					},
					shown.mapNotNull { it.id },
				)
			},
			AITool(
				"get_daily_context",
				"Resume un día: tareas vencidas, de ese día, sin fecha y próximas. Úsala para planificar.",
				JsonSchema.obj("day" to JsonSchema.string("Día YYYY-MM-DD; hoy si se omite.", 10)),
				needsTasks,
			) { args ->
				dailyContext(day(args.text("day") ?: AIDates.day(now)))
			},
			AITool(
				"create_task",
				"Propone crear una tarea o recordatorio. Sin fecha queda pendiente sin aviso.",
				JsonSchema.obj(
					"title" to JsonSchema.string("Acción concreta.", 120),
					"details" to JsonSchema.string("Detalle opcional.", 1_000),
					due,
					"repeat" to
						JsonSchema.string("Repetición, solo con fecha.", options = repeats),
					required = listOf("title"),
				),
				needsTasks,
			) { args ->
				val dueAt = args.text("due")?.let { futureDate(it) }
				val repeat = args.text("repeat") ?: "none"
				if (dueAt == null && repeat != "none")
					throw ToolFailure("La repetición necesita una fecha.")
				ToolOutcome.Proposal(
					AIAction.CreateTask(
						args.text("title") ?: throw ToolFailure("title está vacío."),
						args.text("details").orEmpty(),
						dueAt,
						repeat,
					)
				)
			},
			AITool(
				"update_task",
				"Propone cambiar el título, detalle, fecha de aviso o repetición de una tarea. " +
					"Con due también pone un aviso a una nota.",
				JsonSchema.obj(
					id,
					"title" to JsonSchema.string("Título nuevo.", 120),
					"details" to
						JsonSchema.string("Detalle de un recordatorio; vacío lo borra.", 1_000),
					due,
					"clear_due" to JsonSchema.boolean("Quita el aviso."),
					"repeat" to JsonSchema.string("Repetición.", options = repeats),
					required = listOf("id"),
				),
				needsTasks,
			) { args ->
				val item = require(args.int("id"))
				val action =
					AIAction.UpdateTask(
						requireNotNull(item.id),
						args.text("title"),
						args.text("due")?.let { futureDate(it) },
						args.flag("clear_due") == true,
						args.raw("details"),
						args.text("repeat"),
					)
				if (!item.isTask && action.dueAt == null)
					throw ToolFailure("Ese elemento no es una tarea.")
				if (action.clearDue && action.dueAt != null)
					throw ToolFailure("No se puede poner y quitar la fecha a la vez.")
				if (action.details != null && !item.isReminder)
					throw ToolFailure(
						"El detalle es de los recordatorios; en una nota usa edit_note_content."
					)
				if (
					action.repeat != null &&
						(action.clearDue ||
							action.dueAt == null && item.document.reminder == null)
				)
					throw ToolFailure("La repetición necesita una fecha.")
				if (action == AIAction.UpdateTask(action.targetId))
					throw ToolFailure("Indica qué cambiar.")
				ToolOutcome.Proposal(action)
			},
			AITool(
				"complete_task",
				"Propone marcar una tarea como completada, o volver a dejarla pendiente.",
				JsonSchema.obj(
					id,
					"reopen" to JsonSchema.boolean("true para dejarla pendiente otra vez."),
					required = listOf("id"),
				),
				needsTasks,
			) { args ->
				val task = task(args.int("id"))
				val reopen = args.flag("reopen") == true
				if (task.document.reminderCompleted != reopen)
					throw ToolFailure(
						if (reopen) "La tarea ya está pendiente."
						else "La tarea ya está completada."
					)
				ToolOutcome.Proposal(AIAction.CompleteTask(requireNotNull(task.id), reopen))
			},
			AITool(
				"add_subtasks",
				"Propone añadir pasos como casillas a una nota. Para dividir una tarea " +
					"(recordatorio) usa create_note con checklist.",
				JsonSchema.obj(
					"note_id" to JsonSchema.integer("Id de la nota.", 1),
					"steps" to
						JsonSchema.array(
							"Pasos pequeños y concretos.",
							JsonSchema.string("Paso.", 200),
							15,
						),
					required = listOf("note_id", "steps"),
				),
				needsNotes,
			) { args ->
				val note = editableNote(args.int("note_id"))
				val steps = args.texts("steps")
				if (steps.isEmpty()) throw ToolFailure("steps está vacío.")
				ToolOutcome.Proposal(AIAction.AddSubtasks(requireNotNull(note.id), steps))
			},
		)

	fun Workspace.dailyContext(start: Long): ToolOutcome {
		val pending = pendingTasks()
		val end = start + DAY_MILLIS
		fun at(note: Note) = note.document.reminder?.at
		val overdue = pending.filter { (at(it) ?: Long.MAX_VALUE) < start }.take(8)
		val today = pending.filter { at(it)?.let { due -> due in start until end } == true }.take(12)
		val undated = pending.filter { at(it) == null }.sortedByDescending { it.timestamp }.take(10)
		val upcoming =
			pending.filter { at(it)?.let { due -> due >= end && due < end + 7 * DAY_MILLIS } == true }
				.take(5)
		return ToolOutcome.Data(
			buildJsonObject {
				put("dia", AIDates.day(start))
				put("vencidas", JsonArray(overdue.map { summary(it) }))
				put("del_dia", JsonArray(today.map { summary(it) }))
				put("sin_fecha", JsonArray(undated.map { summary(it) }))
				put("proximas", JsonArray(upcoming.map { summary(it) }))
			},
			(overdue + today).mapNotNull { it.id },
		)
	}

	private fun Workspace.task(id: Int?): Note =
		require(id).also { if (!it.isTask) throw ToolFailure("Ese elemento no es una tarea.") }

	private fun Workspace.futureDate(text: String): Long {
		val at =
			AIDates.parseDateTime(text)
				?: throw ToolFailure("Usa una fecha real con formato YYYY-MM-DDTHH:mm.")
		if (at <= now) throw ToolFailure("Esa fecha ya ha pasado.")
		return at
	}
}
