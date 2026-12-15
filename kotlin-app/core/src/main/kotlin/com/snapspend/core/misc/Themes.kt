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

const val BRAND = "#0E33F3"

private val GRADIENT: List<String> = listOf("#2F51FF", "#0E33F3")

fun paletteFor(dark: Boolean): ThemePalette =
    ThemePalette(
        dark = dark,
        canvas = if (dark) "#0B1219" else "#F5F6F7",
        card = if (dark) "#16212C" else "#FFFFFF",
        field = if (dark) "#22303D" else "#EBEEF0",
        text = if (dark) "#F5F6F7" else "#242D35",
        muted = if (dark) "#9EB0BF" else "#6B7580",
        faint = if (dark) "#7E90A0" else "#9BA1A8",
        border = if (dark) "rgba(255,255,255,0.08)" else "#EBEEF0",
        inputBorder = if (dark) "rgba(255,255,255,0.16)" else "#DCDFE3",
        ghostBorder = if (dark) "rgba(255,255,255,0.14)" else "#DCDFE3",
        focus = "#37ABFF",
        navBg = if (dark) "rgba(22,33,44,0.95)" else "rgba(255,255,255,0.94)",
        primary = BRAND,
        onPrimary = "#FFFFFF",
        primarySoft = if (dark) "rgba(57,94,236,0.24)" else "#E7EBFE",
        onPrimarySoft = if (dark) "#9DB0FF" else BRAND,
        link = if (dark) "#7D96FF" else BRAND,
        gradient = GRADIENT,
        glow = "#1D41F9",
        shadow = if (dark) "#000000" else "#1D3A58",
        heroGradient = GRADIENT,
        ok = if (dark) "#5FD3AC" else "#2A9D78",
        okBg = if (dark) "rgba(62,189,147,0.18)" else "#DDF5EC",
        warn = if (dark) "#FBBE4A" else "#B7791F",
        warnBg = if (dark) "rgba(251,190,74,0.18)" else "#FEF3D9",
        error = if (dark) "#FF7A7A" else "#EF4E4E",
        errorBg = if (dark) "rgba(239,78,78,0.2)" else "#FFD7D7",
        chartColors =
            listOf(
                BRAND,
                "#57A4F2",
                "#2DD4BF",
                "#FF8092",
                "#FBBE4A",
                "#38BDF8",
                "#A0CCF8",
            ),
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
        "#0E33F3",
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
