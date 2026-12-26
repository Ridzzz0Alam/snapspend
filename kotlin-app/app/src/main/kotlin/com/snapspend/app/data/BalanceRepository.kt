package com.snapspend.app.data

import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceExpense
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.FIRST_DEFAULT_CARD
import com.snapspend.core.balance.MainBalance
import com.snapspend.core.balance.MoneyRecord
import com.snapspend.core.balance.balanceKindOf
import com.snapspend.core.balance.computeCardBalances
import com.snapspend.core.balance.latestSet
import com.snapspend.core.balance.mainBalance
import com.snapspend.core.balance.moneyRecords
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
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
    card: String = FIRST_DEFAULT_CARD,
    currency: Currency = Currency.HUF,
): String {
    if (amount < -MAX_SAFE_INTEGER || amount > MAX_SAFE_INTEGER) {
        throw IllegalArgumentException("Amount is too large")
    }
    val ts = deps.now()
    val id = deps.newId()
    val cleanedNote = note?.jsTrim()?.takeIf { it.isNotEmpty() }
    db.balanceEntryDao().insert(
        BalanceEntryEntity(
            id = id,
            kind = kind.id,
            amount = amount,
            note = cleanedNote,
            at = at ?: ts,
            createdAt = ts,
            updatedAt = ts,
            deletedAt = null,
            card = card,
            currency = currency.name,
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
    db.balanceEntryDao().update(existing.copy(deletedAt = ts, updatedAt = bumpedUpdatedAt(ts, existing.updatedAt)))
    return true
}

fun BalanceEntryEntity.toCore(): BalanceEntry =
    BalanceEntry(
        id = id,
        kind = balanceKindOf(kind),
        amount = amount,
        note = note,
        at = at,
        deletedAt = deletedAt,
        card = card,
        currency = currencyOf(currency),
    )

/** The balance of every card that isn't removed (D130). */
fun getCardBalances(db: SnapSpendDatabase): List<CardBalance> {
    val entries = listBalanceEntries(db).map { it.toCore() }
    val since =
        entries
            .groupBy { it.card }
            .mapNotNull { (_, own) -> latestSet(own)?.at }
            .minOrNull()
    return computeCardBalances(entries, expensesSince(db, since), listCards(db))
}

/** Every time money was added or a balance was set, newest first (D145). */
fun getMoneyRecords(db: SnapSpendDatabase): List<MoneyRecord> {
    val entries = listBalanceEntries(db).map { it.toCore() }
    val since = entries.filter { it.kind == BalanceKind.SET }.minOfOrNull { it.at }
    return moneyRecords(entries, expensesSince(db, since), listCards(db))
}

/** What was paid from the day of [since] on; nothing when no balance was set. */
private fun expensesSince(
    db: SnapSpendDatabase,
    since: Long?,
): List<BalanceExpense> {
    if (since == null) return emptyList()
    val from =
        Instant
            .ofEpochMilli(since)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    return listByDateRange(
        db,
        from,
        "9999-12-31",
        transfers = TransferFilter.INCLUDE,
        currencies = CurrencyFilter.ALL,
    ).map { r ->
        BalanceExpense(
            date = r.date,
            time = r.time,
            createdAt = r.createdAt,
            total = receiptTotal(r.toReceiptData()),
            cardLast4 = r.cardLast4,
            currency = currencyOf(r.currency),
            transfer = r.kind == "transfer",
        )
    }
}

/** The main balance: all cards together (D142). */
fun getMainBalance(db: SnapSpendDatabase): MainBalance? = mainBalance(getCardBalances(db))

fun getDefaultCard(db: SnapSpendDatabase): CardBalance = getCardBalances(db).first { it.isDefault }

/** The default card's own balance. */
fun getBalance(db: SnapSpendDatabase): BalanceSummary? = getDefaultCard(db).summary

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
