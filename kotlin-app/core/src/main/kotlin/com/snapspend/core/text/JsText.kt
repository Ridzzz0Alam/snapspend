package com.snapspend.core.text

/**
 * Every character JavaScript's `\s` matches. Java's `\s` is ASCII only, so ported regexes that
 * used `\s` in TypeScript must use this class instead (thin space U+2009, NBSP U+00A0, BOM ...).
 */
const val JS_SPACE_CHARS = "\t\n\u000B\u000C\r    -     　\uFEFF"

/** One JS whitespace character, as a regex. */
val JS_SPACE: Regex = Regex("[$JS_SPACE_CHARS]")

/** A run of JS whitespace, as a regex. */
val JS_SPACES: Regex = Regex("[$JS_SPACE_CHARS]+")

private val JS_TRIM = Regex("\\A[$JS_SPACE_CHARS]+|[$JS_SPACE_CHARS]+\\z")

/**
 * JS `s.trim()`. Kotlin's `trim()` keeps U+FEFF but drops U+001C..U+001F, which JS does the
 * other way round.
 */
fun String.jsTrim(): String = replace(JS_TRIM, "")

/**
 * JS `a.localeCompare(b)` as the app ran it: the phone's collator (accents and case sort like a
 * dictionary, "apple" before "Banana", "Árkád" before "Banana"), not raw UTF-16 order.
 */
val LOCALE_ORDER: Comparator<String> =
    Comparator { a, b ->
        java.text.Collator
            .getInstance()
            .compare(a, b)
    }
