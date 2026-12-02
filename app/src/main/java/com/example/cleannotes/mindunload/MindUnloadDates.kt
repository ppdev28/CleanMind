package com.example.cleannotes.mindunload

import com.example.cleannotes.ai.domain.AIDates
import java.util.Calendar

/** Only unambiguous date expressions are resolved. A day alone never supplies a time. */
internal object MindUnloadDates {
	private val iso = Regex("""(?<!\d)\d{4}-\d{2}-\d{2}(?!\d)""")
	private val numeric = Regex("""(?<!\d)(\d{1,2})/(\d{1,2})/(\d{4})(?!\d)""")
	private val relative = Regex("""\b(hoy|mañana|today|tomorrow)\b""", RegexOption.IGNORE_CASE)
	private const val MERIDIEM = "[ap]m|de la mañana|de la tarde|de la noche"
	private val time = Regex(
		"""(?:\b(?:a las?|at)\s+|(?<=T))(\d{1,2})(?::(\d{2})|(\s+y media))?(?:\s*($MERIDIEM))?\b""",
		RegexOption.IGNORE_CASE,
	)
	private val clockTime = Regex("""(?<!\d)(\d{1,2}):(\d{2})()(?:\s*($MERIDIEM))?\b""", RegexOption.IGNORE_CASE)
	private val exactDay = Regex("""\d{4}-\d{2}-\d{2}""")
	private val exactDateTime = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}""")

	fun fromExcerpt(evidence: String, now: Long): String? {
		val dates = buildList {
			iso.findAll(evidence).forEach { add(it.value) }
			numeric.findAll(evidence).forEach {
				val (_, day, month, year) = it.groupValues
				add("$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}")
			}
			relative.findAll(evidence).forEach {
				// "a las nueve de la mañana" names a time of day, not the following day.
				if (!evidence.substring(0, it.range.first).endsWith("la ", ignoreCase = true)) {
					val calendar = Calendar.getInstance().apply {
						timeInMillis = now
						if (it.value.equals("mañana", true) || it.value.equals("tomorrow", true))
							add(Calendar.DAY_OF_YEAR, 1)
					}
					add(AIDates.day(calendar.timeInMillis))
				}
			}
		}
		val date = dates.singleOrNull()?.takeIf { AIDates.parseDay(it) != null } ?: return null
		val prefixed = time.findAll(evidence).toList()
		val times = prefixed.ifEmpty { clockTime.findAll(evidence).toList() }
		if (times.size > 1) return null
		val stamp = times.singleOrNull() ?: return date
		val (_, hours, minutes, halfHour, marker) = stamp.groupValues
		val hour = hours.toInt()
		val minute = minutes.toIntOrNull() ?: if (halfHour.isNotEmpty()) 30 else 0
		if (minute !in 0..59 || marker.isNotEmpty() && hour !in 1..12) return null
		val actualHour = when (marker.lowercase()) {
			"am", "de la mañana" -> hour % 12
			"pm", "de la tarde", "de la noche" -> hour % 12 + 12
			else -> hour
		}
		if (actualHour !in 0..23) return null
		return "${date}T${actualHour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
			.takeIf { AIDates.parseDateTime(it) != null }
	}

	fun valid(value: String): Boolean = when {
		exactDay.matches(value) -> AIDates.parseDay(value) != null
		exactDateTime.matches(value) -> AIDates.parseDateTime(value) != null
		else -> false
	}
}
