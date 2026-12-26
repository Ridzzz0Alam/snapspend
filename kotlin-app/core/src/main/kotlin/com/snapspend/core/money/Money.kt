package com.snapspend.core.money

enum class Currency {
    HUF,
    EUR,
    USD,
}

val CURRENCIES: List<Currency> = listOf(Currency.HUF, Currency.EUR, Currency.USD)

val HOME_CURRENCY: Currency = Currency.HUF

fun isCurrency(value: String?): Boolean = CURRENCIES.any { it.name == value }

fun currencyOf(currency: String?): Currency = CURRENCIES.firstOrNull { it.name == currency } ?: HOME_CURRENCY

private val SPACES = Regex("[\\s\\p{Zs}]+")
private val DIGITS = Regex("^\\d+$")
private val GROUP = Regex("^\\d{3}$")
private val HEAD = Regex("^\\d{1,3}$")

private fun groupDigits(digits: String): String {
    val out = StringBuilder()
    val first = digits.length % 3
    var index = 0
    if (first > 0) {
        out.append(digits, 0, first)
        index = first
    }
    while (index < digits.length) {
        if (out.isNotEmpty()) out.append(',')
        out.append(digits, index, index + 3)
        index += 3
    }
    return out.toString()
}

private fun centsText(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val abs = Math.abs(cents)
    val whole = abs / 100
    val fraction = abs % 100
    return "$sign${groupDigits(whole.toString())}.${fraction.toString().padStart(2, '0')}"
}

fun formatMoney(
    amount: Long,
    currency: Currency,
): String = if (currency == Currency.HUF) formatFt(amount) else "${centsText(amount)} ${currency.name}"

fun formatLogMoney(
    amount: Long,
    currency: Currency,
): String = if (currency == Currency.HUF) formatAmount(amount) else centsText(amount)

/** The largest amount the database and sync take. */
internal const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L

/** Rounded, or null for more than the database and sync take. */
private fun storable(value: Double): Long? = Math.round(value).takeIf { it in -MAX_SAFE_INTEGER..MAX_SAFE_INTEGER }

fun parseMoney(
    input: String,
    currency: Currency,
): Long? {
    if (currency == Currency.HUF) return parseHuf(input)
    val cleaned =
        input
            .trim()
            .replace(Regex("eur$|usd$|€|\\$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(eur|usd)", RegexOption.IGNORE_CASE), "")
    val value = parseDecimal(cleaned) ?: return null
    return storable(value * 100)
}

fun moneyInputText(
    amount: Long,
    currency: Currency,
): String = if (currency == Currency.HUF) amount.toString() else centsText(amount).replace(",", "")

fun formatAmount(amount: Long): String {
    val sign = if (amount < 0) "-" else ""
    return sign + groupDigits(Math.abs(amount).toString())
}

fun formatFt(amount: Long): String {
    val sign = if (amount < 0) "-" else ""
    return "$sign${groupDigits(Math.abs(amount).toString())}.00 Ft"
}

fun parseHuf(input: String): Long? {
    val value = parseDecimal(input) ?: return null
    return storable(value)
}

private fun parseDecimal(input: String): Double? {
    var text =
        input
            .replace(SPACES, "")
            .replace(Regex("ft\\.?$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^huf", RegexOption.IGNORE_CASE), "")
            .replace(Regex("huf$", RegexOption.IGNORE_CASE), "")
            .replace("\u2212", "-")

    var sign = 1
    if (text.startsWith("-")) {
        sign = -1
        text = text.substring(1)
    }
    if (text.isEmpty()) return null

    var intPart = text
    var decPart = ""

    val lastDot = text.lastIndexOf('.')
    val lastComma = text.lastIndexOf(',')

    if (lastDot != -1 && lastComma != -1) {
        val decIndex = maxOf(lastDot, lastComma)
        val groupSep = if (lastDot > lastComma) ',' else '.'
        intPart = text.substring(0, decIndex)
        decPart = text.substring(decIndex + 1)
        if (!DIGITS.matches(decPart) || !isGrouped(intPart, groupSep)) return null
        intPart = intPart.split(groupSep).joinToString("")
    } else if (lastDot != -1 || lastComma != -1) {
        val sep = if (lastDot != -1) '.' else ','
        val parts = text.split(sep)
        if (parts.size > 1 && isGrouped(text, sep)) {
            intPart = parts.joinToString("")
        } else if (parts.size == 2 && DIGITS.matches(parts[0]) && DIGITS.matches(parts[1])) {
            intPart = parts[0]
            decPart = parts[1]
        } else {
            return null
        }
    }

    if (!DIGITS.matches(intPart)) return null

    val number = if (decPart.isEmpty()) intPart else "$intPart.$decPart"
    return sign * number.toDouble()
}

fun parseMinorUnits(input: String): Long? {
    val value = parseDecimal(input) ?: return null
    if (value < 0) return null
    return storable(value * 100)
}

fun formatMinorUnits(minor: Long): String {
    val whole = minor / 100
    val cents = Math.abs(minor % 100)
    val digits = groupDigits(Math.abs(whole).toString())
    val sign = if (minor < 0) "-" else ""
    return if (cents == 0L) "$sign$digits" else "$sign$digits.${cents.toString().padStart(2, '0')}"
}

private fun isGrouped(
    text: String,
    sep: Char,
): Boolean {
    val parts = text.split(sep)
    val head = parts.firstOrNull() ?: ""
    return HEAD.matches(head) && parts.drop(1).all { GROUP.matches(it) }
}
