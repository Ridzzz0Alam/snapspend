package com.snapspend.app.data

import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceExpense
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.computeBalance
import com.snapspend.core.balance.latestSet
import com.snapspend.core.text.jsTrim
import com.snapspend.core.totals.receiptTotal
import java.time.Instant
import java.time.ZoneId

private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L

fun listBalanceEntries(db: SnapSpendDatabase): List<BalanceEntryEntity> = db.balanceEntryDao().liveOrdered()

fun addBalanceEntry(
    db: SnapSpendDatabase,
    kind: BalanceKind,
    amount: Long,
    note: String? = null,
    at: Long? = null,
    deps: RepoDeps = RepoDeps(),
): String {
    if (amount < -MAX_SAFE_INTEGER || amount > MAX_SAFE_INTEGER) {
        throw IllegalArgumentException("Amount must be whole forints")
    }
    val ts = deps.now()
    val id = deps.newId()
    val cleanedNote = note?.jsTrim()?.takeIf { it.isNotEmpty() }
    db.balanceEntryDao().insert(
        BalanceEntryEntity(
            id = id,
            kind = if (kind == BalanceKind.ADD) "add" else "set",
            amount = amount,
            note = cleanedNote,
            at = at ?: ts,
            createdAt = ts,
            updatedAt = ts,
            deletedAt = null,
        ),
    )
    return id
}

fun deleteBalanceEntry(
    db: SnapSpendDatabase,
    id: String,
    now: () -> Long = { System.currentTimeMillis() },
): Boolean {
    val existing = db.balanceEntryDao().get(id) ?: return false
    if (existing.deletedAt != null) return false
    val ts = now()
    db.balanceEntryDao().update(existing.copy(deletedAt = ts, updatedAt = ts))
    return true
}

private fun BalanceEntryEntity.toCore(): BalanceEntry =
    BalanceEntry(
        id = id,
        kind = if (kind == "add") BalanceKind.ADD else BalanceKind.SET,
        amount = amount,
        note = note,
        at = at,
        deletedAt = deletedAt,
    )

fun getBalance(db: SnapSpendDatabase): BalanceSummary? {
    val entries = listBalanceEntries(db).map { it.toCore() }
    val since = latestSet(entries) ?: return null
    val sinceDate =
        Instant
            .ofEpochMilli(since.at)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    val expenses =
        listByDateRange(
            db,
            sinceDate,
            "9999-12-31",
            transfers = TransferFilter.INCLUDE,
        ).map { r ->
            BalanceExpense(
                date = r.date,
                time = r.time,
                createdAt = r.createdAt,
                total = receiptTotal(r.toReceiptData()),
            )
        }
    return computeBalance(entries, expenses)
}

fun balanceEntriesChangedSince(
    db: SnapSpendDatabase,
    since: Long,
): List<BalanceEntryEntity> = if (since > 0) db.balanceEntryDao().updatedSince(since) else db.balanceEntryDao().all()

fun applyBalanceEntry(
    db: SnapSpendDatabase,
    entry: BalanceEntryEntity,
): Boolean {
    val local = db.balanceEntryDao().get(entry.id)
    if (local != null && local.updatedAt >= entry.updatedAt) return false
    if (local != null) {
        db.balanceEntryDao().update(entry)
    } else {
        db.balanceEntryDao().insert(entry)
    }
    return true
}
