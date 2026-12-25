package com.example.cleannotes.presentation.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateUtils {
	fun getTime(timestamp: Long): String = format(timestamp, "HH:mm")

	fun dayKey(timestamp: Long): String = format(timestamp, "yyyy-MM-dd")

	fun shortDate(timestamp: Long): String = format(timestamp, "d MMM yyyy")

	fun isToday(timestamp: Long): Boolean = dayKey(timestamp) == dayKey(System.currentTimeMillis())

	fun isYesterday(timestamp: Long): Boolean {
		val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
		return dayKey(timestamp) == dayKey(yesterday.timeInMillis)
	}

	/** The time for today, "Ayer", or the date. */
	fun recent(timestamp: Long): String = when {
		isToday(timestamp) -> getTime(timestamp)
		isYesterday(timestamp) -> "Ayer"
		else -> shortDate(timestamp)
	}

	private data class Formats(
		val zone: TimeZone,
		val values: MutableMap<String, SimpleDateFormat> = mutableMapOf()
	)

	// The app speaks Spanish whatever the language of the phone.
	private val locale = Locale.forLanguageTag("es-ES")

	private val formats = ThreadLocal<Formats>()

	private fun format(timestamp: Long, pattern: String): String {
		val zone = TimeZone.getDefault()
		val cache = formats.get()?.takeIf { it.zone == zone }
			?: Formats(zone).also(formats::set)
		val formatter =
			cache.values.getOrPut(pattern) { SimpleDateFormat(pattern, locale).apply { timeZone = zone } }
		return formatter.format(Date(timestamp))
	}
}
