package com.snapspend.core.wallet

import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatMoney
import com.snapspend.core.text.JS_SPACE
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class MatchableExpense(
    val id: String,
    val store: String,
    val date: String,
    val time: String?,
    /** In minor units of [currency]. */
    val total: Long,
    val currency: Currency = Currency.HUF,
)

data class RawWalletNotification(
    val key: String? = null,
    val `when`: Long,
    val postTime: Long? = null,
    val channel: String? = null,
    val title: String,
    val text: String,
)

data class WalletPayment(
    val walletKey: String,
    val descriptor: String,
    val currency: String,
    val amount: Double,
    val cardLast4: String?,
    val refund: Boolean,
    val date: String,
    val time: String,
    val at: Long,
)

data class StoreAlias(
    val raw: String,
    val canonical: String,
)

private val CURRENCY_SYMBOLS =
    mapOf(
        "Ft" to "HUF",
        "\u20AC" to "EUR",
        "\$" to "USD",
        "\u00A3" to "GBP",
    )

// A thin space (U+2009) in a notification ("HUF 1,000.00") must not hide the payment.
private val AMOUNT_SPACE = JS_SPACE
private val TEXT_SPACE = Regex("[\u00A0\u202F]")
private val AMOUNT_SHAPE = Regex("^\\d[\\d.,]*\$")
private val FRACTION = Regex("^\\d{1,2}\$")
private val SEPARATORS = Regex("[.,]")
private val DIGITS_ONLY = Regex("^\\d+\$")

private val CODE_FIRST = Regex("""(?:^|\s)([A-Z]{3})\s?(\d[\d.,\s]*\d|\d)""")
private val AMOUNT_FIRST =
    Regex("(\\d[\\d.,\\s]*\\d|\\d)\\s?(Ft|HUF|EUR|\u20AC|\\\$|\u00A3)(?=\\s|\$|[^\\w])")
private val SYMBOL_FIRST = Regex("(\u20AC|\\\$|\u00A3)\\s?(\\d[\\d.,\\s]*\\d|\\d)")
private val CARD = Regex("(?:\\u2022\\u2022|\\u2022\\u2022|\\*{2,}|x{2,})\\s?(\\d{4})\\b", RegexOption.IGNORE_CASE)
private val REFUND = Regex("\\b(refund|refunded|returned)\\b|visszat\u00E9r\u00EDt|j\u00F3v\u00E1\u00EDr", RegexOption.IGNORE_CASE)

private val SPACES_PLUS = Regex("[\\s\\p{Zs}]+")
private val CODE_CHAR = Regex("\\d|[:*#/]")

const val WALLET_IMPORT_DELAY_MS: Long = 3 * 60_000L

/** How long after a payment the owner is reminded of its receipt (D153). */
const val RECEIPT_REMINDER_DELAY_MS: Long = 10 * 60_000L
private const val REMINDER_MAX_AGE_MS: Long = 12 * 3_600_000L

/** Payments only, and not those from long ago, for example after the phone was off (D153). */
fun wantsReminder(
    payment: WalletPayment,
    paidAt: Long,
    now: Long,
): Boolean = !payment.refund && now - paidAt < REMINDER_MAX_AGE_MS

private fun pad(n: Int): String = n.toString().padStart(2, '0')

fun parseAmount(raw: String): Double? {
    val s = raw.replace(AMOUNT_SPACE, "")
    if (!AMOUNT_SHAPE.matches(s)) return null
    val last = maxOf(s.lastIndexOf('.'), s.lastIndexOf(','))
    var whole = s
    var frac = ""
    if (last >= 0 && FRACTION.matches(s.substring(last + 1))) {
        whole = s.substring(0, last)
        frac = s.substring(last + 1)
    }
    val digits = whole.replace(SEPARATORS, "")
    if (!DIGITS_ONLY.matches(digits)) return null
    val n = "$digits.${frac.ifEmpty { "0" }}".toDoubleOrNull() ?: return null
    return if (n.isFinite()) n else null
}

fun parseWalletNotification(raw: RawWalletNotification): WalletPayment? {
    val title = raw.title.trim()
    val text = raw.text.replace(TEXT_SPACE, " ").trim()
    if (title.isEmpty() || text.isEmpty() || raw.`when` <= 0L) return null

    var currency: String? = null
    var amountText: String? = null
    // Match on a copy with every JS whitespace as a plain space (1:1, so `\s?` still means one).
    val matchText = text.replace(JS_SPACE, " ")
    val codeFirst = CODE_FIRST.find(matchText)
    val amountFirst = AMOUNT_FIRST.find(matchText)
    val symbolFirst = SYMBOL_FIRST.find(matchText)
    if (codeFirst != null) {
        currency = codeFirst.groupValues[1]
        amountText = codeFirst.groupValues[2]
    } else if (amountFirst != null) {
        val token = amountFirst.groupValues[2]
        currency = CURRENCY_SYMBOLS[token] ?: token
        amountText = amountFirst.groupValues[1]
    } else if (symbolFirst != null) {
        val token = symbolFirst.groupValues[1]
        currency = CURRENCY_SYMBOLS[token] ?: token
        amountText = symbolFirst.groupValues[2]
    }
    if (currency == null || amountText == null) return null
    val parsed = parseAmount(amountText.trim())
    if (parsed == null || parsed <= 0.0) return null
    val amount = if (currency == "HUF") Math.round(parsed).toDouble() else parsed

    val card = CARD.find(matchText)
    val refund = REFUND.containsMatchIn("$title $matchText")

    val d = Instant.ofEpochMilli(raw.`when`).atZone(ZoneId.systemDefault())
    val key = raw.key?.trim()
    return WalletPayment(
        walletKey = if (key.isNullOrEmpty()) "${raw.`when`}|$title|$text" else key,
        descriptor = title,
        currency = currency,
        amount = amount,
        cardLast4 = card?.groupValues?.get(1),
        refund = refund,
        date = "${d.year}-${pad(d.monthValue)}-${pad(d.dayOfMonth)}",
        time = "${pad(d.hour)}:${pad(d.minute)}",
        at = raw.`when`,
    )
}

private fun titleCase(word: String): String =
    if (word.length <= 1) {
        word.uppercase()
    } else {
        word.take(1).uppercase() + word.drop(1).lowercase()
    }

fun storeFromDescriptor(
    descriptor: String,
    aliases: List<StoreAlias> = emptyList(),
    knownStores: List<String> = emptyList(),
): String {
    val clean = descriptor.trim().replace(SPACES_PLUS, " ")
    val cleanLower = clean.lowercase()
    aliases.firstOrNull { it.raw.trim().lowercase() == cleanLower }?.let { return it.canonical }

    val words = clean.split(" ")
    val lowerWords = words.map { it.lowercase() }
    var best: String? = null
    for (store in knownStores) {
        val sw = store.trim().lowercase().split(SPACES_PLUS)
        val current = best
        val matches =
            sw.isNotEmpty() &&
                sw.withIndex().all { (i, w) -> lowerWords.getOrNull(i) == w } &&
                (current == null || store.length > current.length)
        if (matches) best = store
    }
    best?.let { return it }

    val lead = mutableListOf<String>()
    for (w in words) {
        if (CODE_CHAR.containsMatchIn(w)) break
        lead.add(w)
    }
    val name = (if (lead.isNotEmpty()) lead else words.take(1)).joinToString(" ") { titleCase(it) }
    return name.ifEmpty { clean }
}

private fun dayNumber(iso: String): Long {
    val parts = iso.split("-")
    val rawYear = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val month = parts.getOrNull(1)?.toIntOrNull() ?: 1
    val day = parts.getOrNull(2)?.toIntOrNull() ?: 1
    val year = if (rawYear in 0..99) rawYear + 1900 else rawYear
    return LocalDate
        .of(year, 1, 1)
        .plusMonths((month - 1).toLong())
        .plusDays((day - 1).toLong())
        .toEpochDay()
}

fun daysApart(
    a: String,
    b: String,
): Long = Math.abs(dayNumber(a) - dayNumber(b))

/** The amount in whole forints or cents, or null for a currency the app doesn't store. */
fun minorAmount(payment: WalletPayment): Long? =
    when (payment.currency) {
        Currency.HUF.name -> Math.round(payment.amount)
        Currency.EUR.name, Currency.USD.name -> Math.round(payment.amount * 100)
        else -> null
    }

/** Same amount in the same currency: 1250 can be 1,250 Ft or 12.50 EUR. */
fun exactMatches(
    amount: Double,
    date: String,
    candidates: List<MatchableExpense>,
    currency: Currency = Currency.HUF,
): List<MatchableExpense> = candidates.filter { it.currency == currency && it.total.toDouble() == amount && daysApart(it.date, date) <= 1L }

private fun sameStore(
    a: String,
    b: String,
): Boolean {
    fun norm(s: String): String = s.trim().lowercase().replace(SPACES_PLUS, " ")
    val x = norm(a)
    val y = norm(b)
    return x == y || x.startsWith("$y ") || y.startsWith("$x ")
}

fun nearMatches(
    store: String,
    amount: Double,
    date: String,
    candidates: List<MatchableExpense>,
    currency: Currency = Currency.HUF,
): List<MatchableExpense> =
    candidates.filter {
        it.currency == currency &&
            it.total.toDouble() != amount &&
            it.date == date &&
            sameStore(it.store, store)
    }

fun describeWalletMatch(c: MatchableExpense): String {
    val parts = c.date.split("-")
    val y = parts.getOrElse(0) { "" }
    val m = parts.getOrElse(1) { "" }
    val d = parts.getOrElse(2) { "" }
    val time = c.time?.let { " $it" } ?: ""
    return "${c.store}, $d/$m/$y$time, ${formatMoney(c.total, c.currency)}"
}

private val QUEUE_JSON = Json { isLenient = false }

/** JS `Number(v)` for a JSON value: numbers, numeric strings ("" is 0), booleans as 1 / 0. */
private fun jsNumber(value: kotlinx.serialization.json.JsonElement?): Double {
    if (value !is JsonPrimitive || value is JsonNull) return Double.NaN
    if (value.isString) {
        val t = value.content.trim()
        return if (t.isEmpty()) 0.0 else t.toDoubleOrNull() ?: Double.NaN
    }
    value.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
    return value.content.toDoubleOrNull() ?: Double.NaN
}

/**
 * How many of the queued lines (oldest first) are old enough to import now (D108). Only a
 * leading run counts, because the native queue drops lines from the front. A line without a
 * readable time (or not valid JSON) counts as ready so it can never hold the queue up.
 */
fun readyWalletLines(
    lines: List<String>,
    now: Long,
    delayMs: Long = WALLET_IMPORT_DELAY_MS,
): Int {
    var n = 0
    for (line in lines) {
        val raw = runCatching { QUEUE_JSON.parseToJsonElement(line) }.getOrNull() as? JsonObject
        val posted =
            if (raw == null) {
                Double.NaN
            } else {
                val postTime = raw["postTime"]
                jsNumber(if (postTime == null || postTime is JsonNull) raw["when"] else postTime)
            }
        if (posted.isFinite() && posted > 0.0 && now.toDouble() - posted < delayMs.toDouble()) break
        n++
    }
    return n
}
