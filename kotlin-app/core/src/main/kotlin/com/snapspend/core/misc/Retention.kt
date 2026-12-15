package com.snapspend.core.misc

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

enum class Retention(
    val wire: String,
    val label: String,
    val months: Int?,
) {
    NEVER("never", "Never", null),
    ONE_MONTH("1m", "1 month", 1),
    THREE_MONTHS("3m", "3 months", 3),
    SIX_MONTHS("6m", "6 months", 6),
    ONE_YEAR("1y", "1 year", 12),
}

val RETENTION_OPTIONS: List<Retention> = Retention.entries.toList()

val RETENTION_LABELS: Map<Retention, String> = Retention.entries.associateWith { it.label }

val DEFAULT_RETENTION: Retention = Retention.NEVER

/** Unknown or missing stored values fall back to Never, so nothing is deleted by surprise. */
fun parseRetention(value: String?): Retention = RETENTION_OPTIONS.firstOrNull { it.wire == value } ?: DEFAULT_RETENTION

/**
 * The ISO date before which photos are deleted (receipts dated strictly earlier), or null for
 * Never. Months are calendar months, clamped to the month's last day.
 */
fun retentionCutoff(
    option: Retention,
    today: String,
): String? {
    val months = option.months ?: return null
    val date = LocalDate.parse(today)
    val total = date.year * 12 + (date.monthValue - 1) - months
    val year = Math.floorDiv(total, 12)
    val month = Math.floorMod(total, 12) + 1
    val lastDay = YearMonth.of(year, month).lengthOfMonth()
    val day = minOf(date.dayOfMonth, lastDay)
    return LocalDate.of(year, month, day).toString()
}

private fun monthsRank(r: Retention): Int = r.months ?: Int.MAX_VALUE

/** True when switching from `from` to `to` can delete photos that are kept now. */
fun isStricter(
    from: Retention,
    to: Retention,
): Boolean = monthsRank(to) < monthsRank(from)

/** `1.4 MB`, `820 KB`: photo storage shown in Settings. */
fun formatBytes(bytes: Double): String {
    if (bytes < 1024.0 * 1024.0) {
        return "${maxOf(0L, Math.round(bytes / 1024.0))} KB"
    }
    val mb = BigDecimal(bytes / (1024.0 * 1024.0)).setScale(1, RoundingMode.HALF_UP)
    return "${mb.toPlainString()} MB"
}
