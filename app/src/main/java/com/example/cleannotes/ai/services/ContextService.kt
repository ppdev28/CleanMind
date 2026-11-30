package com.example.cleannotes.ai.services

import com.example.cleannotes.ai.domain.AIDates
import com.example.cleannotes.ai.tools.Workspace
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import kotlinx.serialization.json.*

enum class AIScreen(val label: String) {
	HOME("inicio"),
	NOTES("notas"),
	REMINDERS("recordatorios"),
	SEARCH("búsqueda"),
	EDITOR("editor de nota"),
}

data class AIScreenContext(val screen: AIScreen = AIScreen.HOME, val noteId: Int? = null)

/**
 * The minimum a request needs: time, screen, the open note, folder names and the nearest tasks. The
 * rest is fetched on demand through tools. Everything is JSON, so note text cannot escape its field
 * and pose as part of the request.
 */
class ContextService @Inject constructor() {
	fun build(workspace: Workspace, screen: AIScreenContext): String {
		val context = buildJsonObject {
			put("ahora", AIDates.dateTime(workspace.now))
			put("dia_semana", AIDates.weekday(workspace.now))
			put("zona_horaria", TimeZone.getDefault().id)
			put("idioma_dispositivo", Locale.getDefault().toLanguageTag())
			put("pantalla", screen.screen.label)
			putJsonObject("permisos") {
				put("notas", workspace.settings.allowNotes)
				put("tareas", workspace.settings.allowTasks)
			}
			if (screen.noteId != null) {
				val note = workspace.find(screen.noteId)
				put(
					"nota_abierta",
					note?.let { workspace.detail(it, 0, OPEN_NOTE_CHARS) }
						?: buildJsonObject { put("sin_permiso", true) },
				)
			}
			if (workspace.folders.isNotEmpty())
				put(
					"carpetas",
					JsonArray(workspace.folders.take(MAX_FOLDERS).map { JsonPrimitive(it.name) }),
				)
			val pending = workspace.pendingTasks()
			if (workspace.settings.allowTasks)
				putJsonObject("tareas_pendientes") {
					put("total", pending.size)
					putJsonArray("mas_proximas") {
						pending.take(MAX_TASKS).forEach { task ->
							addJsonObject {
								put("id", requireNotNull(task.id))
								put("titulo", task.title.take(Workspace.TITLE_CHARS))
								task.document.reminder?.let {
									put("fecha_aviso", AIDates.dateTime(it.at))
								}
							}
						}
					}
				}
		}
		return context.toString()
	}

	companion object {
		const val OPEN_NOTE_CHARS = 8_000
		private const val MAX_FOLDERS = 20
		private const val MAX_TASKS = 8
	}
}
