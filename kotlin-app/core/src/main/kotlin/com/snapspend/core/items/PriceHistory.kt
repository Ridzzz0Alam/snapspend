package com.snapspend.core.items

import com.snapspend.core.model.ItemUnit

interface LineTotalRow {
    val lineTotal: Long
}

data class PricedRow(
    val date: String,
    val time: String?,
    val store: String,
    val quantity: Double,
    val unit: ItemUnit,
    val unitPrice: Long?,
    override val lineTotal: Long,
) : LineTotalRow

data class PricePoint(
    val date: String,
    val time: String?,
    val store: String,
    /** Ft per pcs or per kg. */
    val price: Long,
    val quantity: Double,
    val lineTotal: Long,
)

data class PriceHistory(
    val unit: ItemUnit,
    /** Oldest first. */
    val points: List<PricePoint>,
    val last: PricePoint,
    /** Lowest unit price; the most recent one wins a tie. */
    val cheapest: PricePoint,
    /** Mean unit price, rounded to whole forints. */
    val average: Long,
    val timesBought: Int,
    val totalSpent: Long,
)

/** The printed unit price, or line total ÷ quantity when none was printed. */
fun effectiveUnitPrice(
    unitPrice: Long?,
    lineTotal: Long,
    quantity: Double,
): Long = unitPrice ?: Math.round(lineTotal.toDouble() / quantity)

fun effectiveUnitPrice(row: PricedRow): Long = effectiveUnitPrice(row.unitPrice, row.lineTotal, row.quantity)

/**
 * Price history for one product (rows sharing a normalizedKey). Returned items are skipped.
 * If the product was bought both per piece and per kg, only the unit of the latest purchase is used.
 */
fun priceHistory(rows: List<PricedRow>): PriceHistory? {
    val bought = rows.filter { it.lineTotal > 0L && it.quantity > 0.0 }
    if (bought.isEmpty()) return null

    val all =
        bought
            .map { toPoint(it) to it.unit }
            .sortedWith(compareBy<Pair<PricePoint, ItemUnit>> { it.first.date }.thenBy { it.first.time ?: "" })
    val unit = all.last().second
    val points = all.filter { it.second == unit }.map { it.first }

    var cheapest = points.first()
    for (point in points) if (point.price <= cheapest.price) cheapest = point

    return PriceHistory(
        unit = unit,
        points = points,
        last = points.last(),
        cheapest = cheapest,
        average = Math.round(points.sumOf { it.price }.toDouble() / points.size),
        timesBought = points.size,
        totalSpent = points.sumOf { it.lineTotal },
    )
}

private fun toPoint(row: PricedRow): PricePoint =
    PricePoint(
        date = row.date,
        time = row.time,
        store = row.store,
        price = effectiveUnitPrice(row),
        quantity = row.quantity,
        lineTotal = row.lineTotal,
    )

/** Footer total of the Items list (returns count as negative). */
fun sumLineTotals(rows: List<LineTotalRow>): Long = rows.sumOf { it.lineTotal }
