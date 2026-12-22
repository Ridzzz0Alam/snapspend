package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.money.realCard

/**
 * The owner's cards, each with its own balance (D130), in the order of the stack: the last one is
 * in front. [id] is what the database, sync and backups store.
 */
enum class BalanceCard(
    val id: String,
    val title: String,
) {
    SKRILL("skrill", "Skrill"),
    WISE("wise", "Wise"),
    REVOLUT("revolut", "Revolut"),
    ERSTE("erste", "Erste"),
}

/** The default card until the owner picks another one (D132). */
val FIRST_DEFAULT_CARD = BalanceCard.ERSTE

/** Erste's own number (D121), so it can't be given to another card. */
private const val ERSTE_NUMBER = "8061"

/** Changes of the default card, newest first. */
private fun defaultChanges(entries: List<BalanceEntry>): List<BalanceEntry> =
    entries
        .filter { it.deletedAt == null && it.kind == BalanceKind.DEFAULT }
        .sortedByDescending { it.at }

/** The card behind "Main balance" now. It pays whatever no card's number claims. */
fun defaultCard(entries: List<BalanceEntry>): BalanceCard = defaultChanges(entries).firstOrNull()?.card ?: FIRST_DEFAULT_CARD

fun balanceCardOf(id: String?): BalanceCard = BalanceCard.entries.firstOrNull { it.id == id } ?: FIRST_DEFAULT_CARD

fun isBalanceCard(id: String): Boolean = BalanceCard.entries.any { it.id == id }

/**
 * The stack from back to front (D133). [saved] is the owner's own order, as [cardOrderText] writes
 * it; without one the default card lies in front and the others keep their places.
 */
fun cardOrder(
    saved: String?,
    default: BalanceCard,
): List<BalanceCard> {
    val known =
        saved
            .orEmpty()
            .split(",")
            .mapNotNull { id -> BalanceCard.entries.firstOrNull { it.id == id } }
            .distinct()
    if (known.isEmpty()) return BalanceCard.entries.sortedBy { it == default }
    // A card the saved order doesn't know yet goes to the back.
    return BalanceCard.entries.filter { it !in known } + known
}

fun cardOrderText(order: List<BalanceCard>): String = order.joinToString(",") { it.id }

/** The front card goes to the back. */
fun rotateCards(order: List<BalanceCard>): List<BalanceCard> = order.takeLast(1) + order.dropLast(1)

fun moveCard(
    order: List<BalanceCard>,
    card: BalanceCard,
    to: Int,
): List<BalanceCard> = (order - card).toMutableList().apply { add(to.coerceIn(0, size), card) }

private val NUMBER_SEPARATORS = Regex("[\\s,;]+")
private val LAST4 = Regex("^\\d{4}$")

/** `1234, 5678` → the numbers, or null when one of them isn't 4 digits. Empty text is no numbers. */
fun parseCardNumbers(input: String?): List<String>? {
    val parts = (input ?: "").trim().split(NUMBER_SEPARATORS).filter { it.isNotEmpty() }
    return if (parts.all { LAST4.matches(it) }) parts.distinct() else null
}

/** The numbers each card pays with, from its latest "set" entry. */
fun cardNumbers(entries: List<BalanceEntry>): Map<BalanceCard, List<String>> =
    BalanceCard.entries
        .filter { it != BalanceCard.ERSTE }
        .associateWith { card ->
            parseCardNumbers(latestSet(entries.filter { it.card == card })?.cardNumbers) ?: emptyList()
        }

/** Why these numbers can't be saved for [card], or null when they are fine. */
fun cardNumbersProblem(
    card: BalanceCard,
    input: String,
    entries: List<BalanceEntry>,
): String? {
    val numbers = parseCardNumbers(input) ?: return "Enter 4 digits for each card, for example 1234."
    if (numbers.any { realCard(it) == ERSTE_NUMBER }) return "That number is your Erste card."
    for ((other, taken) in cardNumbers(entries)) {
        if (other == card) continue
        val shared = numbers.firstOrNull { it in taken } ?: continue
        return "$shared is already your ${other.title} card."
    }
    return null
}

/**
 * The card an expense was paid with. Cash, transfers and unknown numbers belong to the card that
 * was the default at that time, so picking another default doesn't move what was already paid.
 */
private fun payingCard(
    e: BalanceExpense,
    numbers: Map<BalanceCard, List<String>>,
    changes: List<BalanceEntry>,
): BalanceCard {
    val last4 = e.cardLast4
    if (last4 != null && !e.transfer) {
        if (realCard(last4) == ERSTE_NUMBER) return BalanceCard.ERSTE
        numbers.entries.firstOrNull { last4 in it.value }?.let { return it.key }
    }
    return changes.firstOrNull { expenseAfter(e, it.at) }?.card ?: FIRST_DEFAULT_CARD
}

/** One card's balance now; [summary] is null until its balance is set. */
data class CardBalance(
    val card: BalanceCard,
    val currency: Currency,
    val numbers: List<String>,
    val summary: BalanceSummary?,
    /** Expenses paid with this card in another currency, per currency; never converted (D117). */
    val notCounted: Map<Currency, Long>,
    val isDefault: Boolean = false,
)

/** Every card's balance, in stack order. */
fun computeCardBalances(
    entries: List<BalanceEntry>,
    expenses: List<BalanceExpense>,
): List<CardBalance> {
    val numbers = cardNumbers(entries)
    val changes = defaultChanges(entries)
    val default = defaultCard(entries)
    val paidBy = expenses.groupBy { payingCard(it, numbers, changes) }
    return BalanceCard.entries.map { card ->
        val own = entries.filter { it.card == card }
        val since = latestSet(own)
        val currency = since?.currency ?: Currency.HUF
        val (same, other) = (paidBy[card] ?: emptyList()).partition { it.currency == currency }
        CardBalance(
            card = card,
            isDefault = card == default,
            currency = currency,
            numbers = numbers[card] ?: emptyList(),
            // Money added before the card's currency changed is in the old one.
            summary = computeBalance(own.filter { it.currency == currency }, same),
            notCounted =
                if (since == null) {
                    emptyMap()
                } else {
                    other
                        .filter { expenseAfter(it, since.at) }
                        .groupBy { it.currency }
                        .mapValues { (_, list) -> list.sumOf { it.total } }
                },
        )
    }
}
