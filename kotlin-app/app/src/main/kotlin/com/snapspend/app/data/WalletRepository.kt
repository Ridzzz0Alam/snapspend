package com.snapspend.app.data

import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import com.snapspend.core.text.LOCALE_ORDER
import com.snapspend.core.text.jsTrim
import com.snapspend.core.wallet.MatchableExpense
import com.snapspend.core.wallet.RawWalletNotification
import com.snapspend.core.wallet.StoreAlias
import com.snapspend.core.wallet.WalletPayment
import com.snapspend.core.wallet.daysApart
import com.snapspend.core.wallet.exactMatches
import com.snapspend.core.wallet.minorAmount
import com.snapspend.core.wallet.nearMatches
import com.snapspend.core.wallet.parseWalletNotification
import com.snapspend.core.wallet.storeFromDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import com.snapspend.core.receipt.StoreAlias as ReceiptStoreAlias

enum class WalletImportKind {
    ADDED,
    LINKED,
    DUPLICATE,
    REFUND,
    UNREADABLE,
}

data class WalletImportOutcome(
    val kind: WalletImportKind,
    val id: String? = null,
    val payment: WalletPayment? = null,
)

fun lastCategoryForStore(
    db: SnapSpendDatabase,
    store: String,
): String {
    val name = store.jsTrim().lowercase()
    val own = db.receiptDao().lastReceiptCategory(name)
    if (!own.isNullOrEmpty()) return own
    val item = db.receiptDao().lastItemCategory(name)
    return if (!item.isNullOrEmpty()) item else FALLBACK_CATEGORY
}

private fun knownWalletKey(
    db: SnapSpendDatabase,
    key: String,
): Boolean = db.receiptDao().findByWalletKey(key) != null

private fun unlinkedReceipts(
    db: SnapSpendDatabase,
    fromDate: String,
    toDate: String,
): List<MatchableExpense> =
    db.receiptDao().unlinkedBetween(fromDate, toDate).map { r ->
        MatchableExpense(
            id = r.id,
            store = r.store,
            date = r.date,
            time = r.time,
            total = r.printedTotal,
            currency = currencyOf(r.currency),
        )
    }

private fun shiftDay(
    iso: String,
    delta: Int,
): String {
    val parts = iso.split('-')
    var year = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val month = parts.getOrNull(1)?.toIntOrNull() ?: 1
    val day = parts.getOrNull(2)?.toIntOrNull() ?: 1
    if (year in 0..99) year += 1900
    return LocalDate
        .of(year, 1, 1)
        .plusMonths((month - 1).toLong())
        .plusDays((day - 1 + delta).toLong())
        .toString()
}

private fun numberText(value: Double): String = if (value.isFinite() && value % 1.0 == 0.0) value.toLong().toString() else value.toString()

fun importWalletPayment(
    db: SnapSpendDatabase,
    raw: RawWalletNotification,
    deps: RepoDeps = RepoDeps(),
): WalletImportOutcome {
    val payment = parseWalletNotification(raw) ?: return WalletImportOutcome(WalletImportKind.UNREADABLE)
    if (knownWalletKey(db, payment.walletKey)) return WalletImportOutcome(WalletImportKind.DUPLICATE)
    if (payment.refund) return WalletImportOutcome(WalletImportKind.REFUND)

    // Null for a currency the app doesn't store, such as GBP.
    val amount = minorAmount(payment)
    val currency = if (amount == null) Currency.HUF else currencyOf(payment.currency)
    if (amount != null) {
        val near = unlinkedReceipts(db, shiftDay(payment.date, -1), shiftDay(payment.date, 1))
        val matches = exactMatches(amount.toDouble(), payment.date, near, currency)
        if (matches.size == 1) {
            val id = matches[0].id
            val now = deps.now()
            val existing = db.receiptDao().getLive(id)
            if (existing != null) {
                db.receiptDao().update(
                    existing.copy(
                        walletKey = payment.walletKey,
                        walletDescriptor = payment.descriptor,
                        updatedAt = bumpedUpdatedAt(now, existing.updatedAt),
                    ),
                )
            }
            return WalletImportOutcome(WalletImportKind.LINKED, id, payment)
        }
    }

    val store =
        storeFromDescriptor(
            payment.descriptor,
            aliases = listStoreAliases(db).map { StoreAlias(it.raw, it.canonical) },
            knownStores = listStores(db),
        )
    val input =
        ReceiptInput(
            kind = com.snapspend.core.model.ReceiptKind.MANUAL,
            store = store,
            date = payment.date,
            time = payment.time,
            printedTotal = amount ?: 0L,
            cardLast4 = payment.cardLast4,
            paymentMethod = "card",
            note =
                if (amount != null) {
                    null
                } else {
                    "Paid ${payment.currency} ${numberText(payment.amount)} by Google Wallet: " +
                        "enter the forint amount."
                },
            category = lastCategoryForStore(db, store),
            currency = currency.name,
            items = emptyList(),
            adjustments = emptyList(),
        )
    var newId = ""
    db.inTx {
        newId = createReceiptWithItemsInTx(db, input, deps)
        val created = db.receiptDao().get(newId)
        if (created != null) {
            db.receiptDao().update(
                created.copy(
                    walletKey = payment.walletKey,
                    walletDescriptor = payment.descriptor,
                ),
            )
        }
    }
    return WalletImportOutcome(WalletImportKind.ADDED, newId, payment)
}

private val walletQueueJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

private fun JsonPrimitive?.jsNumber(): Double {
    if (this == null || this is JsonNull) return Double.NaN
    if (isString) {
        val t = content.jsTrim()
        return if (t.isEmpty()) 0.0 else t.toDoubleOrNull() ?: Double.NaN
    }
    if (content == "true") return 1.0
    if (content == "false") return 0.0
    return content.toDoubleOrNull() ?: Double.NaN
}

fun importWalletQueue(
    db: SnapSpendDatabase,
    lines: List<String>,
    deps: RepoDeps = RepoDeps(),
): List<WalletImportOutcome> =
    lines.map { line ->
        val parsed =
            try {
                walletQueueJson.parseToJsonElement(line) as? JsonObject
            } catch (_: Exception) {
                null
            }
        val title = parsed?.get("title") as? JsonPrimitive
        val text = parsed?.get("text") as? JsonPrimitive
        if (
            parsed == null ||
            title == null ||
            !title.isString ||
            text == null ||
            !text.isString
        ) {
            return@map WalletImportOutcome(WalletImportKind.UNREADABLE)
        }
        val rawWhen = (parsed["when"] as? JsonPrimitive)?.jsNumber() ?: Double.NaN
        val whenValue = if (rawWhen.isFinite()) rawWhen.toLong() else 0L
        val key = (parsed["key"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val postTime =
            (parsed["postTime"] as? JsonPrimitive)?.jsNumber()?.takeIf { it.isFinite() }?.toLong()
        val channel = (parsed["channel"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        importWalletPayment(
            db,
            RawWalletNotification(
                key = key,
                `when` = whenValue,
                postTime = postTime,
                channel = channel,
                title = title.content,
                text = text.content,
            ),
            deps,
        )
    }

data class WalletExpense(
    val id: String,
    val store: String,
    val date: String,
    val time: String?,
    val total: Long,
    val walletDescriptor: String?,
    val currency: Currency = Currency.HUF,
)

fun WalletExpense.toMatchable(): MatchableExpense =
    MatchableExpense(id = id, store = store, date = date, time = time, total = total, currency = currency)

fun listNeedsReceipt(db: SnapSpendDatabase): List<WalletExpense> =
    db.receiptDao().needsReceipt().map { r ->
        WalletExpense(
            id = r.id,
            store = r.store,
            date = r.date,
            time = r.time,
            total = r.printedTotal,
            walletDescriptor = r.walletDescriptor,
            currency = currencyOf(r.currency),
        )
    }

fun setWalletNoReceipt(
    db: SnapSpendDatabase,
    id: String,
    noReceipt: Boolean,
    now: () -> Long = { System.currentTimeMillis() },
): Boolean {
    val existing = db.receiptDao().getLive(id) ?: return false
    if (existing.walletKey == null || existing.kind != "manual") return false
    db.receiptDao().update(
        existing.copy(
            walletNoReceipt = noReceipt,
            updatedAt = bumpedUpdatedAt(now(), existing.updatedAt),
        ),
    )
    return true
}

data class WalletDuplicate(
    val wallet: WalletExpense,
    val receipts: List<MatchableExpense>,
)

fun findWalletDuplicates(
    db: SnapSpendDatabase,
    skip: Set<String> = emptySet(),
): List<WalletDuplicate> {
    val out = mutableListOf<WalletDuplicate>()
    for (wallet in listNeedsReceipt(db)) {
        if (wallet.total <= 0L) continue
        val near =
            unlinkedReceipts(db, shiftDay(wallet.date, -1), shiftDay(wallet.date, 1))
                .filter { r -> r.id != wallet.id && !skip.contains("${wallet.id}|${r.id}") }
        val matches =
            exactMatches(wallet.total.toDouble(), wallet.date, near, wallet.currency)
                .sortedBy { daysApart(it.date, wallet.date) }
        if (matches.isNotEmpty()) out.add(WalletDuplicate(wallet, matches))
    }
    return out
}

/**
 * Whether a payment can be the same purchase as a saved expense. A payment without an amount was in
 * a currency the app couldn't store (its note has it), so that one can be anything.
 */
fun fitsCurrency(
    wallet: StoredReceipt,
    receipt: StoredReceipt,
): Boolean = wallet.currency == receipt.currency || wallet.printedTotal == 0L

fun matchCandidates(
    db: SnapSpendDatabase,
    walletId: String,
    days: Int = 1,
): List<StoredReceipt> {
    val wallet = getReceipt(db, walletId) ?: return emptyList()
    return listByDateRange(
        db,
        shiftDay(wallet.date, -days),
        shiftDay(wallet.date, days),
        currencies = CurrencyFilter.ALL,
    ).filter { r -> r.id != walletId && r.walletKey == null && fitsCurrency(wallet, r) }
        .sortedWith(
            Comparator { a, b ->
                val bSame = b.printedTotal == wallet.printedTotal
                val aSame = a.printedTotal == wallet.printedTotal
                if (aSame != bSame) return@Comparator if (bSame) 1 else -1
                val dayOrder = daysApart(a.date, wallet.date).compareTo(daysApart(b.date, wallet.date))
                if (dayOrder != 0) return@Comparator dayOrder
                LOCALE_ORDER.compare(a.time ?: "", b.time ?: "")
            },
        )
}

fun mergeWalletIntoReceipt(
    db: SnapSpendDatabase,
    walletId: String,
    receiptId: String,
    now: () -> Long = { System.currentTimeMillis() },
): Boolean {
    val wallet = getReceipt(db, walletId)
    val receipt = getReceipt(db, receiptId)
    if (
        wallet == null ||
        wallet.walletKey == null ||
        wallet.kind != "manual" ||
        receipt == null ||
        receipt.walletKey != null ||
        !fitsCurrency(wallet, receipt)
    ) {
        return false
    }
    val ts = now()
    val merged =
        db.inTx {
            val current = db.receiptDao().getLive(receiptId)
            if (current == null || current.walletKey != null) {
                return@inTx false
            }
            db.receiptDao().update(
                current.copy(
                    walletKey = wallet.walletKey,
                    walletDescriptor = wallet.walletDescriptor,
                    time = wallet.time ?: current.time,
                    updatedAt = bumpedUpdatedAt(ts, current.updatedAt),
                ),
            )
            deleteReceiptInTx(db, walletId, ts)
        }
    if (!merged) return false
    val descriptor = wallet.walletDescriptor?.jsTrim()
    if (
        !descriptor.isNullOrEmpty() &&
        descriptor.lowercase() != receipt.store.jsTrim().lowercase() &&
        listStoreAliases(db).none { it.raw.lowercase() == descriptor.lowercase() }
    ) {
        saveStoreAlias(db, ReceiptStoreAlias(descriptor, receipt.store))
    }
    return true
}

data class WalletCandidates(
    val exact: List<WalletExpense>,
    val near: List<WalletExpense>,
)

fun walletCandidatesFor(
    db: SnapSpendDatabase,
    store: String,
    date: String,
    printedTotal: Long,
    currency: Currency = Currency.HUF,
): WalletCandidates {
    val open = listNeedsReceipt(db)
    val byId = open.associateBy { it.id }
    val matchable = open.map { it.toMatchable() }
    val exact = exactMatches(printedTotal.toDouble(), date, matchable, currency).mapNotNull { byId[it.id] }
    val near =
        if (exact.isNotEmpty()) {
            emptyList()
        } else {
            nearMatches(store, printedTotal.toDouble(), date, matchable, currency).mapNotNull { byId[it.id] }
        }
    return WalletCandidates(exact, near)
}

fun attachReceiptToWallet(
    db: SnapSpendDatabase,
    walletId: String,
    input: ReceiptInput,
    deps: RepoDeps = RepoDeps(),
): Boolean {
    val wallet = getReceipt(db, walletId)
    if (wallet == null || wallet.walletKey == null) return false
    return updateReceipt(db, walletId, input.copy(time = wallet.time ?: input.time), deps)
}

fun isWalletExpense(r: ReceiptEntity): Boolean = r.walletKey != null
