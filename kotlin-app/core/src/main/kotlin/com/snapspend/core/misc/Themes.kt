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
    val onHero: String,
    val ok: String,
    val okBg: String,
    val warn: String,
    val warnBg: String,
    val error: String,
    val errorBg: String,
    val chartColors: List<String>,
)

const val BRAND = "#F5B800"

private val LIGHT_GRADIENT: List<String> = listOf("#24201A", "#12100C")
private val DARK_GRADIENT: List<String> = listOf("#FACC15", "#EAB308")
private val LIGHT_HERO_GRADIENT: List<String> = listOf("#F5B800", "#DC9900")
private val DARK_HERO_GRADIENT: List<String> = listOf("#231F16", "#14120D")

fun paletteFor(dark: Boolean): ThemePalette =
    ThemePalette(
        dark = dark,
        canvas = if (dark) "#090908" else "#F7F5EE",
        card = if (dark) "#141311" else "#FFFFFF",
        field = if (dark) "#1F1D18" else "#EFECE3",
        text = if (dark) "#F7F4EC" else "#15130F",
        muted = if (dark) "#958F83" else "#726C60",
        faint = if (dark) "#6F6A60" else "#9C968A",
        border = if (dark) "rgba(255,232,170,0.09)" else "#E8E3D5",
        inputBorder = if (dark) "rgba(255,232,170,0.18)" else "#D8D1C0",
        ghostBorder = if (dark) "rgba(255,232,170,0.15)" else "#DFD9C9",
        focus = if (dark) "#FACC15" else "#B77900",
        navBg = if (dark) "rgba(20,19,17,0.96)" else "rgba(255,255,255,0.96)",
        primary = if (dark) "#FACC15" else "#15130F",
        onPrimary = if (dark) "#12100B" else "#FACC15",
        primarySoft = if (dark) "rgba(250,204,21,0.15)" else "#FEF3C7",
        onPrimarySoft = if (dark) "#FACC15" else "#925E00",
        link = if (dark) "#FACC15" else "#15130F",
        gradient = if (dark) DARK_GRADIENT else LIGHT_GRADIENT,
        glow = if (dark) "#F5B800" else "#15130F",
        shadow = if (dark) "#000000" else "#2B2518",
        heroGradient = if (dark) DARK_HERO_GRADIENT else LIGHT_HERO_GRADIENT,
        onHero = if (dark) "#FAF7F0" else "#14110B",
        ok = if (dark) "#5FD3AC" else "#15803D",
        okBg = if (dark) "rgba(62,189,147,0.18)" else "#DCFCE7",
        warn = if (dark) "#FACC15" else "#B7791F",
        warnBg = if (dark) "rgba(250,204,21,0.18)" else "#FEF3C7",
        error = if (dark) "#FF7A7A" else "#DC2626",
        errorBg = if (dark) "rgba(239,78,78,0.2)" else "#FEE2E2",
        chartColors =
            if (dark) {
                listOf(
                    "#FACC15",
                    "#5FD3AC",
                    "#FB923C",
                    "#A78BFA",
                    "#F472B6",
                    "#38BDF8",
                    "#94A3B8",
                )
            } else {
                listOf(
                    "#15130F",
                    "#D99400",
                    "#0D9488",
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
    /** Shown instead of the initials when the app has it (D152). */
    val logo: StoreLogo? = null,
)

enum class StoreLogo {
    SPAR,
    ALDI,
    TESCO,
    LIDL,
    PENNY,
    AUCHAN,
    ROSSMANN,
    DM,
    TEDI,
    TELEKOM,
    YETTEL,
    ELEVENLABS,
    GOOGLE_CLOUD,
    GOOGLE_PLAY,
    GOOGLE,
    MCDONALDS,
    UNIDEB,
    MUJEGPALYA,
    KOHINOOR,
    KASHMIRI,
    MIDOS,
    MARKET_POINT,
    JO_ASIA,
    MAV,
    ASIA_MART,
}

private data class KnownStore(
    val match: Regex,
    val color: String,
    val initials: String?,
    val logo: StoreLogo? = null,
)

private val KNOWN_STORES: List<KnownStore> =
    listOf(
        KnownStore(Regex("\\b(spar|interspar)\\b", RegexOption.IGNORE_CASE), "#00843D", "SP", StoreLogo.SPAR),
        KnownStore(Regex("\\baldi\\b", RegexOption.IGNORE_CASE), "#0055A4", "AL", StoreLogo.ALDI),
        KnownStore(Regex("\\btesco\\b", RegexOption.IGNORE_CASE), "#EE1C2E", "TE", StoreLogo.TESCO),
        KnownStore(Regex("\\blidl\\b", RegexOption.IGNORE_CASE), "#0050AA", "LI", StoreLogo.LIDL),
        KnownStore(Regex("\\brossmann\\b", RegexOption.IGNORE_CASE), "#C8102E", "RO", StoreLogo.ROSSMANN),
        KnownStore(Regex("\\bpenny\\b", RegexOption.IGNORE_CASE), "#CD1719", "PE", StoreLogo.PENNY),
        KnownStore(Regex("\\bauchan\\b", RegexOption.IGNORE_CASE), "#E2001A", "AU", StoreLogo.AUCHAN),
        KnownStore(Regex("\\bdm\\b", RegexOption.IGNORE_CASE), "#003C82", "DM", StoreLogo.DM),
        KnownStore(Regex("\\btedi\\b", RegexOption.IGNORE_CASE), "#0F2C59", "TE", StoreLogo.TEDI),
        KnownStore(Regex("\\bpraktiker\\b", RegexOption.IGNORE_CASE), "#1D4ED8", "PR"),
        KnownStore(Regex("\\byettel\\b", RegexOption.IGNORE_CASE), "#16A34A", "YE", StoreLogo.YETTEL),
        // Also "Telekomfelt", as Wallet names a top-up.
        KnownStore(Regex("telekom|\\bt-mobile\\b", RegexOption.IGNORE_CASE), "#E20074", "T", StoreLogo.TELEKOM),
        KnownStore(Regex("\\beleven ?labs\\b", RegexOption.IGNORE_CASE), "#6B7280", "EL", StoreLogo.ELEVENLABS),
        KnownStore(Regex("\\bgoogle play\\b", RegexOption.IGNORE_CASE), "#34A853", "GP", StoreLogo.GOOGLE_PLAY),
        KnownStore(Regex("\\bgoogle (cloud|api)|\\bgcp\\b", RegexOption.IGNORE_CASE), "#4285F4", "GC", StoreLogo.GOOGLE_CLOUD),
        KnownStore(Regex("\\bgoogle\\b", RegexOption.IGNORE_CASE), "#4285F4", "GO", StoreLogo.GOOGLE),
        KnownStore(Regex("\\bmcd\\b|\\bmcdonald", RegexOption.IGNORE_CASE), "#DA291C", "MC", StoreLogo.MCDONALDS),
        // Also the Dallmayr coffee machines at the university, as Wallet names them (owner, D154).
        KnownStore(
            Regex("dallmayr|\\bunideb\\b|debreceni egyetem|university of debrecen|university coffee", RegexOption.IGNORE_CASE),
            "#054434",
            "UD",
            StoreLogo.UNIDEB,
        ),
        // Shops found by their address or Wallet name (D155).
        KnownStore(Regex("műjégpálya|mujegpalya", RegexOption.IGNORE_CASE), "#005895", "MJ", StoreLogo.MUJEGPALYA),
        KnownStore(Regex("\\bkohinoor\\b", RegexOption.IGNORE_CASE), "#D97706", null, StoreLogo.KOHINOOR),
        KnownStore(Regex("\\bkashmiri? baz", RegexOption.IGNORE_CASE), "#D97706", null, StoreLogo.KASHMIRI),
        KnownStore(Regex("\\bmido'?s\\b|\\bmido & adam\\b", RegexOption.IGNORE_CASE), "#B7791F", "MC", StoreLogo.MIDOS),
        KnownStore(Regex("\\bmarket point\\b", RegexOption.IGNORE_CASE), "#E5399B", "MP", StoreLogo.MARKET_POINT),
        KnownStore(Regex("j[óo]j[óo] market|\\bj[óo] asia\\b", RegexOption.IGNORE_CASE), "#B5121F", "JÓ", StoreLogo.JO_ASIA),
        KnownStore(Regex("\\bm[áa]v\\b", RegexOption.IGNORE_CASE), "#0A6BF5", "MÁ", StoreLogo.MAV),
        // Wallet names it after its company (owner, D160).
        KnownStore(Regex("\\basia mart\\b|\\bsmplpay\\W*crown\\b", RegexOption.IGNORE_CASE), "#C84A31", "AM", StoreLogo.ASIA_MART),
    )

private val NON_ALPHANUMERIC = Regex("[^a-zA-Z0-9$JS_SPACE_CHARS]")
private val WHITESPACE = JS_SPACES

/** The logo of a known store, and a brand-colored monogram for the others. */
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
    return StoreVisual(initials = initials, color = color, bgLight = "${color}1C", bgDark = "${color}33", logo = hit?.logo)
}
