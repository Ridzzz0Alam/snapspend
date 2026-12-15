package com.snapspend.core.totals

import com.snapspend.core.model.ReceiptData

data class BiggestDay(
    val date: String,
    val total: Long,
)

data class MonthStats(
    val total: Long,
    val elapsedDays: Int,
    val dailyAverage: Long,
    val biggest: BiggestDay?,
    val activeDays: Int,
    val previousSamePoint: Long,
)

fun dailyTotals(
    receipts: List<ReceiptData>,
    month: String,
): List<Long> {
    val days = MutableList(daysInMonth(month)) { 0L }
    for (receipt in receipts) {
        if (!receipt.date.startsWith("$month-")) continue
        val day =
            receipt.date
                .drop(8)
                .take(2)
                .toIntOrNull() ?: continue
        if (day in 1..days.size) days[day - 1] += receiptTotal(receipt)
    }
    return days
}

fun monthStats(
    receipts: List<ReceiptData>,
    month: String,
    today: String,
): MonthStats {
    val days = dailyTotals(receipts, month)
    val thisMonth = today.take(7)
    val elapsedDays =
        when {
            month < thisMonth -> days.size
            month == thisMonth -> today.substring(8, 10).toInt()
            else -> 0
        }
    val counted = days.take(elapsedDays)
    val total = days.sum()

    var biggest: BiggestDay? = null
    days.forEachIndexed { index, value ->
        val current = biggest
        if (value > 0L && (current == null || value > current.total)) {
            biggest =
                BiggestDay(
                    "$month-${(index + 1).toString().padStart(2, '0')}",
                    value,
                )
        }
    }

    val previous = dailyTotals(receipts, shiftMonth(month, -1))
    val previousSamePoint = previous.take(elapsedDays).sum()

    return MonthStats(
        total = total,
        elapsedDays = elapsedDays,
        dailyAverage =
            if (elapsedDays > 0) {
                Math.round(counted.sum().toDouble() / elapsedDays)
            } else {
                0L
            },
        biggest = biggest,
        activeDays = days.count { it > 0L },
        previousSamePoint = previousSamePoint,
    )
}

fun paceLabel(
    current: Long,
    previous: Long,
): String? {
    if (previous <= 0L) return null
    val pct = Math.round((current - previous).toDouble() / previous * 100)
    if (pct == 0L) return "same"
    return if (pct > 0L) "+$pct%" else "\u2212${Math.abs(pct)}%"
}
