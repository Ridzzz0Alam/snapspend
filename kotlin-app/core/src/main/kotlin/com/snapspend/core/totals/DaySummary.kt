package com.snapspend.core.totals

import com.snapspend.core.misc.storeVisual
import com.snapspend.core.money.formatAmount

data class StoreTotal(
    val store: String,
    val total: Long,
)

/**
 * One line per store, the largest first (D154). "TESCO" and "TESCO-GLOBAL ZRT." are one store: they
 * share a logo. The line has the name that most was spent under.
 */
fun mergeStores(totals: List<StoreTotal>): List<StoreTotal> =
    totals
        .groupBy { t -> storeVisual(t.store).logo?.name ?: t.store.trim().lowercase() }
        .values
        .map { same -> StoreTotal(same.maxBy { it.total }.store.trim(), same.sumOf { it.total }) }
        .sortedByDescending { it.total }

data class StoreLines(
    val shown: List<StoreTotal>,
    /** How many stores the last line stands for; 0 when all are shown. */
    val moreCount: Int,
    val moreTotal: Long,
)

/** The first [max] stores and the rest together; a single store too many is just shown. */
fun storeLines(
    totals: List<StoreTotal>,
    max: Int,
): StoreLines {
    val stores = mergeStores(totals)
    if (stores.size <= max + 1) return StoreLines(stores, 0, 0)
    val rest = stores.drop(max)
    return StoreLines(stores.take(max), rest.size, rest.sumOf { it.total })
}

/** "3,540 Ft spent today", "3,540 Ft, 12.50 EUR spent today" or "Nothing spent today". */
fun spentTitle(
    forints: Long,
    others: List<OtherTotal>,
    day: String = "today",
): String {
    if (forints == 0L && others.isEmpty()) return "Nothing spent $day"
    val amounts =
        listOfNotNull(
            if (forints != 0L) "${formatAmount(forints)} Ft" else null,
            if (others.isEmpty()) null else otherTotalsText(others),
        ).joinToString(", ")
    return "$amounts spent $day"
}
