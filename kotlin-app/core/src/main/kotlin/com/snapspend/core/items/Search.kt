package com.snapspend.core.items

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("[\\u0300-\\u036f]")
private val SPACES = Regex("[\\s\\p{Zs}]+")

/**
 * Case- and accent-insensitive folding for the Items search, so `banan` finds `BANÁN`
 * and `tej` finds `TEJ`. (SQLite's LIKE/lower() only fold ASCII, so this runs in Kotlin.)
 */
fun foldForSearch(value: String): String =
    Normalizer
        .normalize(value, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(SPACES, " ")
        .trim()

/** True if every word of `query` appears in at least one of `fields`. Empty query matches all. */
fun matchesSearch(
    fields: List<String?>,
    query: String,
): Boolean {
    val words = foldForSearch(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val haystack =
        fields
            .filterNotNull()
            .filter { it.isNotEmpty() }
            .joinToString("\n") { foldForSearch(it) }
    return words.all { haystack.contains(it) }
}
