package com.snapspend.core.totals

import java.time.YearMonth

data class CalendarCell(
    val iso: String,
    val day: Int,
    val inMonth: Boolean,
)

private fun pad(value: Int): String = value.toString().padStart(2, '0')

fun daysInMonth(month: String): Int = YearMonth.parse(month).lengthOfMonth()

fun addMonths(
    month: String,
    delta: Int,
): String = YearMonth.parse(month).plusMonths(delta.toLong()).toString()

fun monthGrid(month: String): List<List<CalendarCell>> {
    val yearMonth = YearMonth.parse(month)
    val first = yearMonth.atDay(1)
    val firstWeekday = (first.dayOfWeek.value + 6) % 7
    val weeks = mutableListOf<List<CalendarCell>>()
    for (week in 0 until 6) {
        val cells = mutableListOf<CalendarCell>()
        for (day in 0 until 7) {
            val date = first.plusDays((week * 7 + day - firstWeekday).toLong())
            val cellMonth = YearMonth.from(date).toString()
            cells.add(CalendarCell(date.toString(), date.dayOfMonth, cellMonth == month))
        }
        weeks.add(cells)
    }
    return weeks
}

val WEEKDAY_INITIALS: List<String> = listOf("M", "T", "W", "T", "F", "S", "S")

val MONTH_NAMES: List<String> =
    listOf(
        "January",
        "February",
        "March",
        "April",
        "May",
        "June",
        "July",
        "August",
        "September",
        "October",
        "November",
        "December",
    )

fun monthTitle(month: String): String {
    val yearMonth = YearMonth.parse(month)
    return "${MONTH_NAMES[yearMonth.monthValue - 1]} ${yearMonth.year}"
}

fun isSelectable(
    iso: String,
    min: String? = null,
    max: String? = null,
): Boolean {
    if (!max.isNullOrEmpty() && iso > max) return false
    if (!min.isNullOrEmpty() && iso < min) return false
    return true
}

fun monthAfter(
    month: String,
    max: String?,
): Boolean = !max.isNullOrEmpty() && "$month-01" > max

fun monthBefore(
    month: String,
    min: String?,
): Boolean = !min.isNullOrEmpty() && "$month-${pad(daysInMonth(month))}" < min

fun formatClock(
    hour: Int,
    minute: Int,
): String = "${pad(hour)}:${pad(minute)}"

fun formatClock12(
    hour: Int,
    minute: Int,
): String {
    val converted = to12Hour(hour)
    return "${converted.hour12}:${pad(minute)} ${if (converted.pm) "PM" else "AM"}"
}

data class Hour12(
    val hour12: Int,
    val pm: Boolean,
)

fun to12Hour(hour: Int): Hour12 {
    val hour12 = if (hour % 12 == 0) 12 else hour % 12
    return Hour12(hour12, hour >= 12)
}

fun from12Hour(
    hour12: Int,
    pm: Boolean,
): Int = (hour12 % 12) + if (pm) 12 else 0

data class ClockTime(
    val hour: Int,
    val minute: Int,
)

fun parseClock(value: String): ClockTime? {
    val match = Regex("""^(\d{1,2})[:.](\d{2})$""").find(value.trim()) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    return if (hour <= 23 && minute <= 59) ClockTime(hour, minute) else null
}

fun minuteChoices(current: Int): List<Int> {
    val grid = (0 until 12).map { it * 5 }
    return if (current in grid) grid else (grid + current).sorted()
}
