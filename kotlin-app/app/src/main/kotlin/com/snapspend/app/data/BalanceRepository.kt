package com.snapspend.app.data

import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceExpense
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.FIRST_DEFAULT_CARD
import com.snapspend.core.balance.balanceCardOf
import com.snapspend.core.balance.balanceKindOf
import com.snapspend.core.balance.computeCardBalances
import com.snapspend.core.balance.latestSet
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
    card: BalanceCard = FIRST_DEFAULT_CARD,
    currency: Currency = Currency.HUF,
    cardNumbers: String? = null,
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
            card = card.id,
            currency = currency.name,
            cardNumbers = cardNumbers?.ifEmpty { null },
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

fun BalanceEntryEntity.toCore(): BalanceEntry =
    BalanceEntry(
        id = id,
        kind = balanceKindOf(kind),
        amount = amount,
        note = note,
        at = at,
        deletedAt = deletedAt,
        card = balanceCardOf(card),
        currency = currencyOf(currency),
        cardNumbers = cardNumbers,
    )

/** Every card's balance (D130), in stack order. */
fun getCardBalances(db: SnapSpendDatabase): List<CardBalance> {
    val entries = listBalanceEntries(db).map { it.toCore() }
    val sinceDate =
        BalanceCard.entries
            .mapNotNull { card -> latestSet(entries.filter { it.card == card })?.at }
            .minOrNull()
            ?.let {
                Instant
                    .ofEpochMilli(it)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            } ?: return computeCardBalances(entries, emptyList())
    val expenses =
        listByDateRange(
            db,
            sinceDate,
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
    return computeCardBalances(entries, expenses)
}

/** The main balance: the default card's (D132). */
fun getMainBalance(db: SnapSpendDatabase): CardBalance = getCardBalances(db).first { it.isDefault }

fun getBalance(db: SnapSpendDatabase): BalanceSummary? = getMainBalance(db).summary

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
