package com.snapspend.core.misc

import com.snapspend.core.text.JS_SPACES
import com.snapspend.core.text.JS_SPACE_CHARS

enum class ColorMode(
    val wire: String,
) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
}

val DEFAULT_COLOR_MODE: ColorMode = ColorMode.SYSTEM

fun parseColorMode(raw: String?): ColorMode = ColorMode.entries.firstOrNull { it.wire == raw } ?: DEFAULT_COLOR_MODE

data class ThemePalette(
    val dark: Boolean,
    val canvas: String,
    val card: String,
    val field: String,
    val text: String,
    val muted: String,
    val faint: String,
    val border: String,
    val inputBorder: String,
    val ghostBorder: String,
    val focus: String,
    val navBg: String,
    val primary: String,
    val onPrimary: String,
    val primarySoft: String,
    val onPrimarySoft: String,
    val link: String,
    val gradient: List<String>,
    val glow: String,
    val shadow: String,
    val heroGradient: List<String>,
    val ok: String,
    val okBg: String,
    val warn: String,
    val warnBg: String,
    val error: String,
    val errorBg: String,
    val chartColors: List<String>,
)

const val BRAND = "#1C1B1A"

private val LIGHT_GRADIENT: List<String> = listOf("#2B2926", "#171615")
private val DARK_GRADIENT: List<String> = listOf("#F5F3EF", "#E4E0D8")
private val DARK_HERO_GRADIENT: List<String> = listOf("#F5F3EF", "#E5E0D6")

fun paletteFor(dark: Boolean): ThemePalette =
    ThemePalette(
        dark = dark,
        canvas = if (dark) "#0F0E0D" else "#F6F4F0",
        card = if (dark) "#191817" else "#FFFFFF",
        field = if (dark) "#262422" else "#ECE9E2",
        text = if (dark) "#F5F3EF" else "#1C1B1A",
        muted = if (dark) "#9B968F" else "#757069",
        faint = if (dark) "#746F68" else "#9E9990",
        border = if (dark) "rgba(255,248,238,0.09)" else "#E8E4DC",
        inputBorder = if (dark) "rgba(255,248,238,0.16)" else "#D8D3C9",
        ghostBorder = if (dark) "rgba(255,248,238,0.14)" else "#DFDBD2",
        focus = if (dark) "#F5F3EF" else "#1C1B1A",
        navBg = if (dark) "rgba(25,24,23,0.96)" else "rgba(255,255,255,0.95)",
        primary = if (dark) "#F5F3EF" else BRAND,
        onPrimary = if (dark) "#141312" else "#FAF9F6",
        primarySoft = if (dark) "rgba(245,243,239,0.12)" else "#ECE9E2",
        onPrimarySoft = if (dark) "#F5F3EF" else BRAND,
        link = if (dark) "#F5F3EF" else BRAND,
        gradient = if (dark) DARK_GRADIENT else LIGHT_GRADIENT,
        glow = if (dark) "#000000" else "#1C1B1A",
        shadow = if (dark) "#000000" else "#292524",
        heroGradient = if (dark) DARK_HERO_GRADIENT else LIGHT_GRADIENT,
        ok = if (dark) "#5FD3AC" else "#15803D",
        okBg = if (dark) "rgba(62,189,147,0.18)" else "#DCFCE7",
        warn = if (dark) "#FBBE4A" else "#B7791F",
        warnBg = if (dark) "rgba(251,190,74,0.18)" else "#FEF3D9",
        error = if (dark) "#FF7A7A" else "#DC2626",
        errorBg = if (dark) "rgba(239,78,78,0.2)" else "#FEE2E2",
        chartColors =
            if (dark) {
                listOf(
                    "#E7E5E4",
                    "#5FD3AC",
                    "#EAB308",
                    "#F97316",
                    "#A78BFA",
                    "#F472B6",
                    "#94A3B8",
                )
            } else {
                listOf(
                    "#1C1B1A",
                    "#0D9488",
                    "#D97706",
                    "#DC2626",
                    "#7C3AED",
                    "#DB2777",
                    "#64748B",
                )
            },
    )

data class BadgeVisual(
    val icon: String,
    val color: String,
    val bgLight: String,
    val bgDark: String,
)

private val CATEGORY_MAP: Map<String, BadgeVisual> =
    mapOf(
        "dairy & eggs" to BadgeVisual("egg_alt", "#0284C7", "#E0F2FE", "rgba(2,132,199,0.22)"),
        "bakery" to BadgeVisual("bakery_dining", "#D97706", "#FEF3C7", "rgba(217,119,6,0.22)"),
        "fruit & veg" to BadgeVisual("eco", "#16A34A", "#DCFCE7", "rgba(22,163,74,0.22)"),
        "meat & fish" to BadgeVisual("set_meal", "#DC2626", "#FEE2E2", "rgba(220,38,38,0.22)"),
        "pantry" to BadgeVisual("kitchen", "#B45309", "#FFEDD5", "rgba(180,83,9,0.22)"),
        "snacks & sweets" to BadgeVisual("cookie", "#DB2777", "#FCE7F3", "rgba(219,39,119,0.22)"),
        "drinks & coffee" to BadgeVisual("local_cafe", "#7C3AED", "#EDE9FE", "rgba(124,58,237,0.22)"),
        "frozen" to BadgeVisual("ac_unit", "#0891B2", "#CFFAFE", "rgba(8,145,178,0.22)"),
        "household & cleaning" to
            BadgeVisual("cleaning_services", "#2563EB", "#DBEAFE", "rgba(37,99,235,0.22)"),
        "personal care" to BadgeVisual("spa", "#0D9488", "#CCFBF1", "rgba(13,148,136,0.22)"),
        "eating out" to BadgeVisual("restaurant", "#EA580C", "#FFEDD5", "rgba(234,88,12,0.22)"),
        "phone & top-ups" to BadgeVisual("smartphone", "#4F46E5", "#E0E7FF", "rgba(79,70,229,0.22)"),
        "other" to BadgeVisual("shopping_bag", "#64748B", "#F1F5F9", "rgba(100,116,139,0.22)"),
    )

private val FALLBACK_COLORS: List<String> =
    listOf(
        "#0D9488",
        "#16A34A",
        "#D97706",
        "#7C3AED",
        "#DB2777",
        "#0891B2",
        "#EA580C",
    )

private fun hashIndex(
    text: String,
    mod: Int,
): Int {
    var h = 0L
    for (ch in text) {
        h = (h * 31 + ch.code) and 0xFFFFFFFFL
    }
    return (h % mod).toInt()
}

/** Material icon + accent colors for any category (known SPEC §3 categories or custom ones). */
fun categoryVisual(category: String?): BadgeVisual {
    val key = (category ?: "").trim().lowercase()
    CATEGORY_MAP[key]?.let { return it }
    val color = FALLBACK_COLORS[hashIndex(key.ifEmpty { "other" }, FALLBACK_COLORS.size)]
    return BadgeVisual(icon = "label", color = color, bgLight = "${color}1C", bgDark = "${color}30")
}

data class StoreVisual(
    val initials: String,
    val color: String,
    val bgLight: String,
    val bgDark: String,
)

private data class KnownStore(
    val match: Regex,
    val color: String,
    val initials: String?,
)

private val KNOWN_STORES: List<KnownStore> =
    listOf(
        KnownStore(Regex("\\b(spar|interspar)\\b", RegexOption.IGNORE_CASE), "#00843D", "SP"),
        KnownStore(Regex("\\baldi\\b", RegexOption.IGNORE_CASE), "#0055A4", "AL"),
        KnownStore(Regex("\\btesco\\b", RegexOption.IGNORE_CASE), "#EE1C2E", "TE"),
        KnownStore(Regex("\\blidl\\b", RegexOption.IGNORE_CASE), "#0050AA", "LI"),
        KnownStore(Regex("\\brossmann\\b", RegexOption.IGNORE_CASE), "#C8102E", "RO"),
        KnownStore(Regex("\\bpenny\\b", RegexOption.IGNORE_CASE), "#CD1719", "PE"),
        KnownStore(Regex("\\bauchan\\b", RegexOption.IGNORE_CASE), "#E2001A", "AU"),
        KnownStore(Regex("\\bdm\\b", RegexOption.IGNORE_CASE), "#003C82", "DM"),
        KnownStore(Regex("\\btedi\\b", RegexOption.IGNORE_CASE), "#0F2C59", "TE"),
        KnownStore(Regex("\\bpraktiker\\b", RegexOption.IGNORE_CASE), "#1D4ED8", "PR"),
        KnownStore(Regex("\\byettel\\b", RegexOption.IGNORE_CASE), "#16A34A", "YE"),
        KnownStore(Regex("\\b(kashmiri|kohinoor)\\b", RegexOption.IGNORE_CASE), "#D97706", null),
    )

private val NON_ALPHANUMERIC = Regex("[^a-zA-Z0-9$JS_SPACE_CHARS]")
private val WHITESPACE = JS_SPACES

/** Recognizable brand-colored monogram for a store name. */
fun storeVisual(store: String): StoreVisual {
    val clean = store.trim()
    val hit = KNOWN_STORES.firstOrNull { it.match.containsMatchIn(clean) }
    val words = clean.replace(NON_ALPHANUMERIC, " ").split(WHITESPACE).filter { it.isNotEmpty() }
    val initials =
        hit?.initials
            ?: if (words.size >= 2) {
                (words[0].take(1) + words[1].take(1)).uppercase()
            } else {
                (words.getOrNull(0) ?: "?").take(2).uppercase()
            }
    val color = hit?.color ?: FALLBACK_COLORS[hashIndex(clean.lowercase(), FALLBACK_COLORS.size)]
    return StoreVisual(initials = initials, color = color, bgLight = "${color}1C", bgDark = "${color}33")
}
