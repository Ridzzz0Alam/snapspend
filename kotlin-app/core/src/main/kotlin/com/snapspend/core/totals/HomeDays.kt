package com.snapspend.core.totals

import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.compareInDay
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.format.formatReceiptBody
import com.snapspend.core.model.ReceiptData
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.HOME_CURRENCY
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatLogMoney
import com.snapspend.core.money.formatMoney
import java.time.YearMonth

/** `receipt` is the caller's own row (e.g. with its id), as with the TS generic `R`. */
data class HomeReceiptLine<R>(
    val receipt: R,
    val body: String,
    val total: Long,
    val currency: Currency,
)

data class OtherTotal(
    val currency: Currency,
    val total: Long,
)

data class HomeDay<R>(
    val date: String,
    val total: Long,
    val hasHuf: Boolean,
    val others: List<OtherTotal>,
    val receipts: List<HomeReceiptLine<R>>,
    val stores: List<String>,
    val logText: String,
)

fun groupDays(receipts: List<ReceiptData>): List<HomeDay<ReceiptData>> = groupDays(receipts) { it }

/** Groups any rows by day, newest first; `data` reads the receipt fields from a row. */
fun <R> groupDays(
    receipts: List<R>,
    data: (R) -> ReceiptData,
): List<HomeDay<R>> {
    val byDay = LinkedHashMap<String, MutableList<R>>()
    for (row in receipts) {
        byDay.getOrPut(data(row).date) { mutableListOf() }.add(row)
    }
    return byDay.keys
        .sorted()
        .reversed()
        .map { date ->
            val rows =
                byDay.getValue(date).sortedWith(Comparator { a, b -> compareInDay(data(a), data(b)) })
            val list = rows.map(data)
            val lines =
                rows.mapIndexed { index, row ->
                    val receipt = list[index]
                    HomeReceiptLine(
                        receipt = row,
                        body = formatReceiptBody(receipt),
                        total = receiptTotal(receipt),
                        currency = currencyOf(receipt.currency),
                    )
                }
            val huf = lines.filter { it.currency == HOME_CURRENCY }
            HomeDay(
                date = date,
                total = huf.sumOf { it.total },
                hasHuf = huf.isNotEmpty(),
                others = otherTotals(lines),
                receipts = lines,
                stores = list.map { it.store }.distinct(),
                logText = formatDailyLog(list, DailyLogOptions(grandTotal = false)),
            )
        }
}

/** Every expense, newest first, with its day. In a day: latest time first, entries without a time last. */
fun <R> latestEntries(
    days: List<HomeDay<R>>,
    data: (R) -> ReceiptData,
): List<Pair<String, HomeReceiptLine<R>>> =
    days.flatMap { day ->
        day.receipts
            .sortedWith(
                compareByDescending<HomeReceiptLine<R>, String?>(nullsFirst()) { data(it.receipt).time }
                    .thenByDescending { data(it.receipt).createdAt ?: 0L },
            ).map { day.date to it }
    }

/** The biggest [limit] categories, and one row for the rest ("5 more", as "Other" is a real category). */
fun topCategories(
    rows: List<LabelTotal>,
    limit: Int = 3,
): List<LabelTotal> {
    if (rows.size <= limit + 1) return rows
    val rest = rows.drop(limit)
    return rows.take(limit) + LabelTotal("${rest.size} more", rest.sumOf { it.total })
}

fun shiftMonth(
    month: String,
    delta: Int,
): String = YearMonth.parse(month).plusMonths(delta.toLong()).toString()

fun weekdayShort(iso: String): String {
    val date = java.time.LocalDate.parse(iso)
    val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    return names[date.dayOfWeek.value % 7]
}

fun shareOfMonth(
    dayTotal: Long,
    monthTotal: Long,
): String {
    if (monthTotal <= 0L) return ""
    val pct = Math.round(dayTotal.toDouble() / monthTotal * 100)
    return if (pct < 1L && dayTotal > 0L) "<1% of month" else "$pct% of month"
}

fun otherTotals(lines: List<HomeReceiptLine<*>>): List<OtherTotal> =
    CURRENCIES
        .filter { it != HOME_CURRENCY }
        .mapNotNull { currency ->
            val matching = lines.filter { it.currency == currency }
            if (matching.isEmpty()) null else OtherTotal(currency, matching.sumOf { it.total })
        }

fun otherTotalsText(others: List<OtherTotal>): String = others.joinToString(", ") { formatMoney(it.total, it.currency) }

data class DayHeadline(
    val main: String,
    val sub: String,
)

fun dayHeadline(
    day: HomeDay<*>,
    monthTotal: Long,
): DayHeadline {
    if (!day.hasHuf && day.others.isNotEmpty()) {
        val first = day.others.first()
        return DayHeadline(
            main = formatMoney(first.total, first.currency),
            sub = otherTotalsText(day.others.drop(1)),
        )
    }
    val extra = otherTotalsText(day.others)
    return DayHeadline(
        main = formatMoney(day.total, HOME_CURRENCY),
        sub = if (extra.isNotEmpty()) "+ $extra" else shareOfMonth(day.total, monthTotal),
    )
}

fun lineTotalText(
    total: Long,
    currency: Currency,
): String = "${formatLogMoney(total, currency)} ${if (currency == HOME_CURRENCY) "Ft" else currency.name}"

/** What a day in the calendar shows below its date (D138), and what a screen reader says. */
data class CalendarAmount(
    val text: String,
    val spoken: String,
)

/**
 * The spending of each day, by date. Nothing is converted (D117) and there is room for one amount:
 * forints first, with a `+` when the day also has expenses in another currency.
 */
fun calendarAmounts(days: List<HomeDay<*>>): Map<String, CalendarAmount> =
    days
        .mapNotNull { day ->
            val totals =
                buildList {
                    if (day.hasHuf) add(lineTotalText(day.total, HOME_CURRENCY))
                    for (other in day.others) add(lineTotalText(other.total, other.currency))
                }
            val first = totals.firstOrNull() ?: return@mapNotNull null
            day.date to
                CalendarAmount(
                    text = first + if (totals.size > 1) " +" else "",
                    spoken = totals.joinToString(" and "),
                )
        }.toMap()

fun dayTotalLines(day: HomeDay<*>): List<String> =
    buildList {
        if (day.hasHuf) add("TOTAL - ${lineTotalText(day.total, HOME_CURRENCY)}")
        for (other in day.others) add("TOTAL - ${lineTotalText(other.total, other.currency)}")
    }
