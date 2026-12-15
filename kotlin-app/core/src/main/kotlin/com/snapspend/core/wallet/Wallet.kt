package com.snapspend.core.wallet

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class MatchableExpense(
    val id: String,
    val store: String,
    val date: String,
    val time: String?,
    val total: Long,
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

private val AMOUNT_SPACE = Regex("[\\s\u00A0\u202F]")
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

private val POST_TIME_KEY =
    Regex("\"postTime\"\\s*:\\s*(null|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?|\"[^\"]*\")")
private val WHEN_KEY =
    Regex("\"when\"\\s*:\\s*(null|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?|\"[^\"]*\")")

const val WALLET_IMPORT_DELAY_MS: Long = 3 * 60_000L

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
    val codeFirst = CODE_FIRST.find(text)
    val amountFirst = AMOUNT_FIRST.find(text)
    val symbolFirst = SYMBOL_FIRST.find(text)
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

    val card = CARD.find(text)
    val refund = REFUND.containsMatchIn("$title $text")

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

fun exactMatches(
    amount: Double,
    date: String,
    candidates: List<MatchableExpense>,
): List<MatchableExpense> = candidates.filter { it.total.toDouble() == amount && daysApart(it.date, date) <= 1L }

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
): List<MatchableExpense> =
    candidates.filter {
        it.total.toDouble() != amount && it.date == date && sameStore(it.store, store)
    }

fun describeWalletMatch(
    c: MatchableExpense,
    formatFt: (Long) -> String,
): String {
    val parts = c.date.split("-")
    val y = parts.getOrElse(0) { "" }
    val m = parts.getOrElse(1) { "" }
    val d = parts.getOrElse(2) { "" }
    val time = c.time?.let { " $it" } ?: ""
    return "${c.store}, $d/$m/$y$time, ${formatFt(c.total)}"
}

private fun numberAfterKey(
    line: String,
    pattern: Regex,
): Pair<Boolean, Double?> {
    val match = pattern.find(line) ?: return false to null
    val token = match.groupValues[1]
    val value =
        when {
            token == "null" -> null
            token.startsWith("\"") -> token.substring(1, token.length - 1).toDoubleOrNull() ?: Double.NaN
            else -> token.toDoubleOrNull() ?: Double.NaN
        }
    return true to value
}

fun readyWalletLines(
    lines: List<String>,
    now: Long,
    delayMs: Long = WALLET_IMPORT_DELAY_MS,
): Int {
    var n = 0
    for (line in lines) {
        val (hasPostTime, postTime) = numberAfterKey(line, POST_TIME_KEY)
        val posted = if (hasPostTime && postTime != null) postTime else numberAfterKey(line, WHEN_KEY).second
        if (posted != null && posted.isFinite() && posted > 0.0 && now.toDouble() - posted < delayMs.toDouble()) break
        n++
    }
    return n
}
