package com.snapspend.core.totals

import com.snapspend.core.misc.storeVisual
import com.snapspend.core.money.HOME_CURRENCY
import com.snapspend.core.money.formatMoney
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** One of the seven bars of a week; [height] is its share of the week's biggest day, 0 to 1. */
data class WeekBar(
    val date: String,
    val height: Float,
    val spent: Boolean,
)

/** The days of one week, Monday to Sunday, inside one month (D158). */
data class HomeWeek<R>(
    val start: String,
    val end: String,
    val total: Long,
    val hasHuf: Boolean,
    val others: List<OtherTotal>,
    val days: List<HomeDay<R>>,
    val bars: List<WeekBar>,
)

private fun monday(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** The days of one month by week, in the order they come. A week that crosses the month is cut there. */
fun <R> groupWeeks(days: List<HomeDay<R>>): List<HomeWeek<R>> =
    days
        .groupBy { monday(LocalDate.parse(it.date)) }
        .map { (monday, inWeek) ->
            val any = LocalDate.parse(inWeek.first().date)
            val first = any.withDayOfMonth(1)
            val last = first.plusMonths(1).minusDays(1)
            val biggest = inWeek.maxOf { it.total }
            val byDate = inWeek.associateBy { it.date }
            HomeWeek(
                start = maxOf(monday, first).toString(),
                end = minOf(monday.plusDays(6), last).toString(),
                total = inWeek.sumOf { it.total },
                hasHuf = inWeek.any { it.hasHuf },
                others = otherTotals(inWeek.flatMap { it.receipts }),
                days = inWeek,
                bars =
                    (0L..6L).map { offset ->
                        val date = monday.plusDays(offset).toString()
                        val total = byDate[date]?.total ?: 0L
                        WeekBar(
                            date = date,
                            height = if (biggest > 0L) (total.toFloat() / biggest).coerceIn(0f, 1f) else 0f,
                            spent = date in byDate,
                        )
                    },
            )
        }

/** "21 to 27 Dec", or "1 Nov" for a single day. */
fun weekRange(week: HomeWeek<*>): String {
    val start = LocalDate.parse(week.start)
    val end = LocalDate.parse(week.end)
    val month = end.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return if (start == end) "${end.dayOfMonth} $month" else "${start.dayOfMonth} to ${end.dayOfMonth} $month"
}

/** "This week" and "Last week", or null for the others. */
fun weekName(
    week: HomeWeek<*>,
    today: String,
): String? {
    val now = monday(LocalDate.parse(today))
    return when (monday(LocalDate.parse(week.start))) {
        now -> "This week"
        now.minusWeeks(1) -> "Last week"
        else -> null
    }
}

/** The week's forints, with the other currencies apart (nothing is converted, D117). */
fun weekHeadline(week: HomeWeek<*>): DayHeadline =
    if (!week.hasHuf && week.others.isNotEmpty()) {
        DayHeadline(otherTotalsText(week.others.take(1)), otherTotalsText(week.others.drop(1)))
    } else {
        val extra = otherTotalsText(week.others)
        DayHeadline(formatMoney(week.total, HOME_CURRENCY), if (extra.isEmpty()) "" else "+ $extra")
    }

/** "Today", "Yesterday" or "Wednesday". */
fun dayName(
    date: String,
    today: String,
): String {
    val day = LocalDate.parse(date)
    val now = LocalDate.parse(today)
    return when (day) {
        now -> "Today"
        now.minusDays(1) -> "Yesterday"
        else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    }
}

/** Each store once: names with the same logo, such as "TESCO" and "TESCO-GLOBAL ZRT.", are one store. */
fun distinctStores(stores: List<String>): List<String> = stores.distinctBy { storeVisual(it).logo?.name ?: it.trim().lowercase() }
