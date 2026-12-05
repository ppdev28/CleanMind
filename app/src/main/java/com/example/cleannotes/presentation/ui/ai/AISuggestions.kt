package com.example.cleannotes.presentation.ui.ai

import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIScreen

/** [immediate] runs on tap; otherwise it only switches the mode of the text field. */
data class AISuggestion(
	val label: String,
	val mode: AIMode,
	val prompt: String = "",
	val immediate: Boolean = true,
)

private val brainDump = AISuggestion("Volcar ideas", AIMode.BRAIN_DUMP, immediate = false)
private val planDay = AISuggestion("Planificar mi día", AIMode.PLAN_DAY)
private val pending =
	AISuggestion("¿Qué tengo pendiente?", AIMode.ASK, "¿Qué tareas tengo pendientes?")

fun suggestionsFor(screen: AIScreen): List<AISuggestion> =
	when (screen) {
		AIScreen.HOME -> listOf(brainDump, planDay, pending)
		AIScreen.NOTES ->
			listOf(
				AISuggestion(
					"Organizar notas",
					AIMode.ASK,
					"Revisa mis notas sin carpeta y propón en qué carpeta guardarlas, agrupando " +
						"las relacionadas, y mejores títulos solo si hacen falta.",
				),
				AISuggestion(
					"Buscar duplicados",
					AIMode.ASK,
					"Busca notas posiblemente duplicadas y dime cuáles revisar.",
				),
				brainDump,
			)
		AIScreen.REMINDERS ->
			listOf(
				AISuggestion("Priorizar", AIMode.PRIORITIZE),
				planDay,
				AISuggestion("Dividir una tarea", AIMode.BREAKDOWN, immediate = false),
			)
		AIScreen.SEARCH ->
			listOf(
				AISuggestion(
					"Ideas de la semana pasada",
					AIMode.ASK,
					"¿Qué ideas anoté la semana pasada?",
				),
				pending,
			)
		AIScreen.EDITOR ->
			listOf(
				AISuggestion("Resumir", AIMode.SUMMARIZE),
				AISuggestion(
					"Extraer tareas",
					AIMode.ASK,
					"Extrae las tareas accionables de la nota abierta y propón crearlas.",
				),
				AISuggestion("Dividir en pasos", AIMode.BREAKDOWN),
				AISuggestion(
					"Título y carpeta",
					AIMode.ASK,
					"Propón un título claro y una carpeta para la nota abierta.",
				),
			)
	}

fun placeholderFor(screen: AIScreen, mode: AIMode = AIMode.ASK): String =
	when (mode) {
		AIMode.BRAIN_DUMP -> "Suelta todo lo que tienes en la cabeza…"
		AIMode.BREAKDOWN -> "¿Qué tarea quieres dividir?"
		AIMode.PLAN_DAY -> "Algo a tener en cuenta (opcional)"
		AIMode.PRIORITIZE -> "Algo a tener en cuenta (opcional)"
		AIMode.SUMMARIZE -> "Pega el texto que quieres resumir…"
		AIMode.STUDY_OUTLINE -> "¿Qué quieres estudiar?"
		// Editor actions have no free text field.
		AIMode.ASK,
		AIMode.EDIT ->
			when (screen) {
				AIScreen.HOME -> "¿Qué tienes en mente?"
				AIScreen.NOTES -> "Busca u organiza notas…"
				AIScreen.REMINDERS -> "¿Qué tienes pendiente?"
				AIScreen.SEARCH -> "Pregunta por tus notas…"
				AIScreen.EDITOR -> "¿Qué hago con esta nota?"
			}
	}
