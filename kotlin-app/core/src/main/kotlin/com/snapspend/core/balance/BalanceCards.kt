package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.money.realCard

/**
 * One of the owner's cards, with its own balance (D130, D134). [id] is what the database, sync and
 * backups store on every balance entry.
 */
data class BalanceCard(
    val id: String,
    val title: String,
    /** `#RRGGBB`, or null for the built-in design of the bank. */
    val color: String? = null,
    /** Last 4 digits this card pays with. */
    val numbers: List<String> = emptyList(),
    /** When the owner hid the card; its balance and past expenses are kept. */
    val removedAt: Long? = null,
    /** The colour [color] runs into, `#RRGGBB`; null is one colour (D136). */
    val color2: String? = null,
    /** The text on the card, [INK_LIGHT] or [INK_DARK]; null picks the one that reads best. */
    val ink: String? = null,
) {
    val removed: Boolean get() = removedAt != null
}

const val ERSTE_ID = "erste"

/** The default card until the owner picks another one (D132). */
const val FIRST_DEFAULT_CARD = ERSTE_ID

/** The cards the app starts with, back to front. 8061 is Erste's own number (D121). */
val BUILT_IN_CARDS =
    listOf(
        BalanceCard("skrill", "Skrill"),
        BalanceCard("wise", "Wise"),
        BalanceCard("revolut", "Revolut"),
        BalanceCard(ERSTE_ID, "Erste", numbers = listOf("8061")),
    )

fun isBuiltInCard(id: String): Boolean = BUILT_IN_CARDS.any { it.id == id }

/**
 * A card as it is saved: one the owner added, or their changes to a built-in one. A null [name] or
 * [numbers] means the built-in card's own.
 */
data class SavedCard(
    val id: String,
    val name: String?,
    val color: String?,
    /** `1234,5678`; empty text is no numbers. */
    val numbers: String?,
    val removedAt: Long?,
    val createdAt: Long,
    val color2: String? = null,
    val ink: String? = null,
)

/** Every card, removed ones too: the built-in ones first, then the owner's, oldest first. */
fun balanceCards(saved: List<SavedCard>): List<BalanceCard> {
    val byId = saved.associateBy { it.id }

    fun SavedCard.over(base: BalanceCard) =
        BalanceCard(
            id = id,
            title = name ?: base.title,
            color = color,
            numbers = if (numbers == null) base.numbers else parseCardNumbers(numbers) ?: emptyList(),
            removedAt = removedAt,
            color2 = color2,
            ink = ink,
        )
    val all =
        BUILT_IN_CARDS.map { byId[it.id]?.over(it) ?: it } +
            saved
                .filter { !isBuiltInCard(it.id) }
                .sortedWith(compareBy({ it.createdAt }, { it.id }))
                .map { it.over(BalanceCard(it.id, "Card")) }
    // Two phones can each remove what the other kept; there is always a card to pay with.
    return if (all.all { it.removed }) all.map { if (it.id == FIRST_DEFAULT_CARD) it.copy(removedAt = null) else it } else all
}

/** Changes of the default card, newest first. */
private fun defaultChanges(entries: List<BalanceEntry>): List<BalanceEntry> =
    entries
        .filter { it.deletedAt == null && it.kind == BalanceKind.DEFAULT }
        .sortedByDescending { it.at }

/**
 * The card behind "Main balance" now; it pays whatever no card's number claims. If the one picked
 * last is removed or not known yet, the front one of the others takes over.
 */
fun defaultCard(
    entries: List<BalanceEntry>,
    cards: List<BalanceCard>,
): BalanceCard {
    val picked = defaultChanges(entries).firstOrNull()?.card ?: FIRST_DEFAULT_CARD
    val active = cards.filter { !it.removed }
    return active.firstOrNull { it.id == picked }
        ?: active.firstOrNull { it.id == FIRST_DEFAULT_CARD }
        ?: active.last()
}

/**
 * The stack from back to front, as card ids (D133). [saved] is the owner's own order, as
 * [cardOrderText] writes it; without one the default card lies in front and the others keep their
 * places.
 */
fun cardOrder(
    saved: String?,
    cards: List<String>,
    default: String,
): List<String> {
    val known =
        saved
            .orEmpty()
            .split(",")
            .filter { it in cards }
            .distinct()
    if (known.isEmpty()) return cards.sortedBy { it == default }
    // A card the saved order doesn't know yet goes to the back.
    return cards.filter { it !in known } + known
}

fun cardOrderText(order: List<String>): String = order.joinToString(",")

/** The front card goes to the back. */
fun rotateCards(order: List<String>): List<String> = order.takeLast(1) + order.dropLast(1)

fun moveCard(
    order: List<String>,
    card: String,
    to: Int,
): List<String> = (order - card).toMutableList().apply { add(to.coerceIn(0, size), card) }

private val NUMBER_SEPARATORS = Regex("[\\s,;]+")
private val LAST4 = Regex("^\\d{4}$")

/** `1234, 5678` → the numbers, or null when one of them isn't 4 digits. Empty text is no numbers. */
fun parseCardNumbers(input: String?): List<String>? {
    val parts = (input ?: "").trim().split(NUMBER_SEPARATORS).filter { it.isNotEmpty() }
    return if (parts.all { LAST4.matches(it) }) parts.distinct() else null
}

const val MAX_CARD_NAME = 24

private val CARD_COLOR = Regex("^#[0-9A-Fa-f]{6}$")

fun isCardColor(text: String): Boolean = CARD_COLOR.matches(text)

/** What the owner types as a colour, with or without `#`, as `#RRGGBB`; null when it isn't one. */
fun parseCardColor(text: String): String? = "#${text.trim().removePrefix("#")}".uppercase().takeIf(::isCardColor)

const val INK_LIGHT = "light"
const val INK_DARK = "dark"

fun isCardInk(text: String): Boolean = text == INK_LIGHT || text == INK_DARK

/** The card that pays with [last4]. A card in use goes before a removed one. */
private fun cardWithNumber(
    last4: String,
    cards: List<BalanceCard>,
): BalanceCard? {
    val number = realCard(last4)
    return cards.sortedBy { it.removed }.firstOrNull { card -> card.numbers.any { realCard(it) == number } }
}

/** Why [numbers] can't be used for the card [id] (null for a new one), or null when they can. */
fun cardNumbersProblem(
    id: String?,
    numbers: String,
    cards: List<BalanceCard>,
): String? {
    val parsed = parseCardNumbers(numbers) ?: return "Enter 4 digits for each number, for example 1234."
    val others = cards.filter { it.id != id && !it.removed }
    for (number in parsed) {
        val other = cardWithNumber(number, others) ?: continue
        return "$number is already your ${other.title} card."
    }
    return null
}

/** Why a card can't be saved like this, or null when it can. */
fun cardProblem(
    id: String?,
    name: String,
    numbers: String,
    cards: List<BalanceCard>,
): String? {
    val title = name.trim()
    if (title.isEmpty()) return "Enter a name for the card."
    if (title.length > MAX_CARD_NAME) return "Use at most $MAX_CARD_NAME characters for the name."
    if (cards.any { it.id != id && !it.removed && it.title.equals(title, ignoreCase = true) }) {
        return "You already have a card named $title."
    }
    return cardNumbersProblem(id, numbers, cards)
}

/** One card's balance now; [summary] is null until its balance is set. */
data class CardBalance(
    val card: BalanceCard,
    val currency: Currency,
    val summary: BalanceSummary?,
    /** Expenses paid with this card in another currency, per currency; never converted (D117). */
    val notCounted: Map<Currency, Long>,
    val isDefault: Boolean = false,
)

/** The balance of every card that isn't removed; exactly one is the default. */
fun computeCardBalances(
    entries: List<BalanceEntry>,
    expenses: List<BalanceExpense>,
    cards: List<BalanceCard>,
): List<CardBalance> {
    val changes = defaultChanges(entries)
    val default = defaultCard(entries, cards)

    // Cash, transfers and unknown numbers belong to the card that was the default at that time, so
    // picking another default doesn't move what was already paid.
    fun payingCard(e: BalanceExpense): String {
        val last4 = e.cardLast4
        if (last4 != null && !e.transfer) cardWithNumber(last4, cards)?.let { return it.id }
        val change = changes.firstOrNull { expenseAfter(e, it.at) }
        val picked = change?.card ?: FIRST_DEFAULT_CARD
        // A later default took over from this one.
        if (change !== changes.firstOrNull()) return picked
        // The current default may be gone (removed on another phone): it keeps what it paid until then.
        val removedAt = cards.firstOrNull { it.id == picked }?.removedAt
        return if (removedAt != null && !expenseAfter(e, removedAt)) picked else default.id
    }
    val paidBy = expenses.groupBy(::payingCard)
    return cards.filter { !it.removed }.map { card ->
        val own = entries.filter { it.card == card.id }
        val since = latestSet(own)
        val currency = since?.currency ?: Currency.HUF
        val (same, other) = (paidBy[card.id] ?: emptyList()).partition { it.currency == currency }
        CardBalance(
            card = card,
            isDefault = card.id == default.id,
            currency = currency,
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
