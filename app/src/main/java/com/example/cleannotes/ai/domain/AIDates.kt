package com.example.cleannotes.ai.domain

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The only date formats exchanged with a model, always in the device time zone. `java.time` is not
 * available on the minimum Android version.
 */
object AIDates {
	private const val DAY = "yyyy-MM-dd"
	private const val DATE_TIME = "yyyy-MM-dd'T'HH:mm"

	fun day(at: Long) = format(DAY, at)

	fun dateTime(at: Long) = format(DATE_TIME, at)

	fun weekday(at: Long): String = format("EEEE", at)

	/** Midnight at the start of `yyyy-MM-dd`, or null when the text is not a real date. */
	fun parseDay(text: String): Long? =
		if (text.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) parse(DAY, text) else null

	/** `yyyy-MM-ddTHH:mm`, with optional seconds; other offsets and formats are rejected. */
	fun parseDateTime(text: String): Long? =
		if (text.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2})?")))
			parse(DATE_TIME, text.take(16))
		else null

	private fun formatter(pattern: String) =
		SimpleDateFormat(pattern, Locale.ROOT).apply {
			timeZone = TimeZone.getDefault()
			isLenient = false
		}

	private fun format(pattern: String, at: Long): String = formatter(pattern).format(Date(at))

	private fun parse(pattern: String, text: String): Long? {
		val position = ParsePosition(0)
		val date = formatter(pattern).parse(text, position)
		return date?.takeIf { position.index == text.length }?.time
	}
}
