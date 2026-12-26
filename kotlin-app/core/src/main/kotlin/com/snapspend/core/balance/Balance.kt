package com.snapspend.core.balance

import com.snapspend.core.money.Currency
import com.snapspend.core.money.MAX_SAFE_INTEGER
import com.snapspend.core.text.JS_SPACE_CHARS
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

enum class BalanceKind {
    SET,
    ADD,

    /** The entry's card became the default card at that moment (D132); its amount is 0. */
    DEFAULT,
    ;

    /** What the database, sync and backups store. */
    val id: String get() = name.lowercase()
}

fun balanceKindOf(id: String?): BalanceKind = BalanceKind.entries.firstOrNull { it.id == id } ?: BalanceKind.SET

data class BalanceEntry(
    val id: String,
    val kind: BalanceKind,
    val amount: Long,
    val note: String?,
    val at: Long,
    val deletedAt: Long?,
    /** The id of its [BalanceCard]. */
    val card: String = FIRST_DEFAULT_CARD,
    val currency: Currency = Currency.HUF,
)

data class BalanceExpense(
    val date: String,
    val time: String?,
    val createdAt: Long,
    val total: Long,
    val cardLast4: String? = null,
    val currency: Currency = Currency.HUF,
    val transfer: Boolean = false,
)

data class BalanceSummary(
    val balance: Long,
    val since: BalanceEntry,
    val added: Long,
    val spent: Long,
)

/** Epoch ms of an ISO date and `HH:MM` on the device clock. */
fun localMoment(
    date: String,
    time: String,
): Long {
    val dateParts = date.split('-')
    val year = dateParts.getOrNull(0)?.toIntOrNull() ?: 1970
    val month = dateParts.getOrNull(1)?.toIntOrNull() ?: 1
    val day = dateParts.getOrNull(2)?.toIntOrNull() ?: 1
    val timeParts = time.split(':')
    val hour = timeParts.getOrNull(0)?.toIntOrNull() ?: 0
    val minute = timeParts.getOrNull(1)?.toIntOrNull() ?: 0
    // Like JS `new Date(y, m - 1, d, h, min)`: out-of-range parts roll over instead of throwing,
    // so one odd stored time can't crash Home. Years 0-99 mean 1900-1999 in JS.
    return LocalDateTime
        .of(if (year in 0..99) year + 1900 else year, 1, 1, 0, 0)
        .plusMonths((month - 1).toLong())
        .plusDays((day - 1).toLong())
        .plusHours(hour.toLong())
        .plusMinutes(minute.toLong())
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
}

private const val MINUTE_MS = 60_000L

/**
 * Whether an expense happened after `at`. An expense knows only its minute, so within the minute of
 * `at` the moment it was saved decides.
 */
fun expenseAfter(
    e: BalanceExpense,
    at: Long,
): Boolean {
    val day =
        Instant
            .ofEpochMilli(at)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    if (e.date != day) return e.date > day
    val time = e.time
    if (time.isNullOrEmpty()) return e.createdAt > at
    val moment = localMoment(e.date, time)
    return if (moment == at - Math.floorMod(at, MINUTE_MS)) e.createdAt > at else moment > at
}

/** The latest live "set" entry, or null when the balance was never set. */
fun latestSet(entries: List<BalanceEntry>): BalanceEntry? {
    var best: BalanceEntry? = null
    for (e in entries) {
        if (e.deletedAt != null || e.kind != BalanceKind.SET) continue
        val current = best
        if (current == null || e.at > current.at) best = e
    }
    return best
}

/** The balance now, or null when it was never set. */
fun computeBalance(
    entries: List<BalanceEntry>,
    expenses: List<BalanceExpense>,
): BalanceSummary? {
    val since = latestSet(entries) ?: return null
    val added =
        entries
            .filter { it.deletedAt == null && it.kind == BalanceKind.ADD && it.at > since.at }
            .sumOf { it.amount }
    val spent = expenses.filter { expenseAfter(it, since.at) }.sumOf { it.total }
    return BalanceSummary(
        balance = since.amount + added - spent,
        since = since,
        added = added,
        spent = spent,
    )
}

private val TRAILING_FT = Regex("[$JS_SPACE_CHARS]*Ft$", RegexOption.IGNORE_CASE)
private val FORINTS = Regex("^-?\\d{1,3}([ ,.]?\\d{3})*$|^-?\\d+$")
private val GROUP_SEPARATORS = Regex("[ ,.]")

/**
 * Parses a forint amount typed by the owner: digits with optional spaces, commas or dots as
 * thousands separators. Whole forints only. Null if not a number.
 */
fun parseForints(input: String): Long? {
    val s = TRAILING_FT.replace(input.trim(), "")
    if (!FORINTS.matches(s)) return null
    val n = s.replace(GROUP_SEPARATORS, "").toLongOrNull() ?: return null
    return if (n >= -MAX_SAFE_INTEGER && n <= MAX_SAFE_INTEGER) n else null
}
