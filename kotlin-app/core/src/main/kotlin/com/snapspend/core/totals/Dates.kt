package com.snapspend.core.totals

import java.time.DateTimeException
import java.time.LocalDate

private val DISPLAY_DATE = Regex("""^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$""")
private val ISO_DATE = Regex("""^(\d{4})[-.](\d{1,2})[-.](\d{1,2})\.?$""")
private val CLOCK = Regex("""^(\d{1,2})[:.](\d{2})$""")

private fun pad(value: Int): String = value.toString().padStart(2, '0')

private fun validIso(
    year: Int,
    month: Int,
    day: Int,
): String? {
    // JS Date.UTC maps years 0-99 to 1900-1999, so the TS version rejects them.
    if (month !in 1..12 || year < 100) return null
    return try {
        val date = LocalDate.of(year, month, day)
        "${date.year}-${pad(date.monthValue)}-${pad(date.dayOfMonth)}"
    } catch (_: DateTimeException) {
        null
    }
}

fun parseDisplayDate(input: String): String? {
    val text = input.trim()
    DISPLAY_DATE.find(text)?.let { match ->
        val (day, month, year) = match.destructured
        return validIso(year.toInt(), month.toInt(), day.toInt())
    }
    ISO_DATE.find(text)?.let { match ->
        val (year, month, day) = match.destructured
        return validIso(year.toInt(), month.toInt(), day.toInt())
    }
    return null
}

data class ParsedTime(
    val ok: Boolean,
    val value: String? = null,
)

fun parseTime(input: String): ParsedTime {
    val text = input.trim()
    if (text.isEmpty()) return ParsedTime(true, null)
    val match = CLOCK.find(text) ?: return ParsedTime(false)
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    if (hour > 23 || minute > 59) return ParsedTime(false)
    return ParsedTime(true, "${pad(hour)}:${pad(minute)}")
}

fun dateFromIso(iso: String): LocalDate = LocalDate.parse(iso)

fun isoFromDate(date: LocalDate): String = date.toString()

fun passEndFor(fromIso: String): String {
    val date = LocalDate.parse(fromIso)
    val nextMonth = date.withDayOfMonth(1).plusMonths(1)
    val nextMonthDays = nextMonth.lengthOfMonth()
    val end = nextMonth.withDayOfMonth(minOf(date.dayOfMonth, nextMonthDays)).minusDays(1)
    return isoFromDate(end)
}
