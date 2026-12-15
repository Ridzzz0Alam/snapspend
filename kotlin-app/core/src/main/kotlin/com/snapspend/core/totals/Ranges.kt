package com.snapspend.core.totals

import com.snapspend.core.format.formatLogDate
import java.time.LocalDate

data class DateRange(
    val from: String,
    val to: String,
)

enum class RangePreset {
    TODAY,
    THIS_WEEK,
    THIS_MONTH,
    LAST_MONTH,
}

data class RangePresetInfo(
    val key: RangePreset,
    val label: String,
)

val RANGE_PRESETS: List<RangePresetInfo> =
    listOf(
        RangePresetInfo(RangePreset.TODAY, "Today"),
        RangePresetInfo(RangePreset.THIS_WEEK, "This week"),
        RangePresetInfo(RangePreset.THIS_MONTH, "This month"),
        RangePresetInfo(RangePreset.LAST_MONTH, "Last month"),
    )

private fun formatIso(date: LocalDate): String = date.toString()

fun addDays(
    iso: String,
    days: Int,
): String = formatIso(LocalDate.parse(iso).plusDays(days.toLong()))

fun presetRange(
    preset: RangePreset,
    today: String,
): DateRange {
    val date = LocalDate.parse(today)
    return when (preset) {
        RangePreset.TODAY -> DateRange(today, today)
        RangePreset.THIS_WEEK -> {
            val sinceMonday = (date.dayOfWeek.value + 6) % 7
            val monday = formatIso(date.minusDays(sinceMonday.toLong()))
            val firstOfMonth = "${today.take(7)}-01"
            DateRange(if (monday < firstOfMonth) firstOfMonth else monday, today)
        }
        RangePreset.THIS_MONTH -> DateRange("${today.take(7)}-01", today)
        RangePreset.LAST_MONTH -> {
            val firstThis = date.withDayOfMonth(1)
            val lastPrev = firstThis.minusDays(1)
            DateRange("${formatIso(lastPrev).take(7)}-01", formatIso(lastPrev))
        }
    }
}

fun normalizeRange(range: DateRange): DateRange = if (range.from <= range.to) range else DateRange(range.to, range.from)

fun defaultGrandTotal(range: DateRange): Boolean = range.from != range.to

fun formatRange(range: DateRange): String =
    if (range.from == range.to) {
        formatLogDate(range.from)
    } else {
        "${formatLogDate(range.from)} \u2013 ${formatLogDate(range.to)}"
    }
