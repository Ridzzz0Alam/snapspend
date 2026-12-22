package com.snapspend.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.snapspend.core.misc.ThemePalette

private val RGBA =
    Regex("""rgba\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*([0-9.]+)\s*\)""")

fun parseColor(value: String): Color {
    val text = value.trim()
    if (text.startsWith("#")) {
        val hex = text.substring(1)
        if (hex.length == 6) {
            val number = hex.toLongOrNull(16) ?: return Color.Transparent
            return Color(0xFF000000L or number)
        }
        if (hex.length == 8) {
            val number = hex.toLongOrNull(16) ?: return Color.Transparent
            // "#RRGGBBAA" as in CSS and the old app; Color(Long) wants the alpha first.
            return Color(((number and 0xFF) shl 24) or (number shr 8))
        }
        return Color.Transparent
    }
    val match = RGBA.matchEntire(text) ?: return Color.Transparent
    val r = match.groupValues[1].toIntOrNull() ?: return Color.Transparent
    val g = match.groupValues[2].toIntOrNull() ?: return Color.Transparent
    val b = match.groupValues[3].toIntOrNull() ?: return Color.Transparent
    val a = match.groupValues[4].toFloatOrNull() ?: 1f
    return Color(
        red = r.coerceIn(0, 255) / 255f,
        green = g.coerceIn(0, 255) / 255f,
        blue = b.coerceIn(0, 255) / 255f,
        alpha = a.coerceIn(0f, 1f),
    )
}

data class SnapPalette(
    val dark: Boolean,
    val canvas: Color,
    val card: Color,
    val field: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val border: Color,
    val inputBorder: Color,
    val ghostBorder: Color,
    val focus: Color,
    val navBg: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySoft: Color,
    val onPrimarySoft: Color,
    val link: Color,
    val gradient: List<Color>,
    val glow: Color,
    val shadow: Color,
    val heroGradient: List<Color>,
    val heroFg: Color,
    val ok: Color,
    val okBg: Color,
    val warn: Color,
    val warnBg: Color,
    val error: Color,
    val errorBg: Color,
    val chartColors: List<Color>,
) {
    /** Hero card headline/primary figure color (honey gold on smoked dark; jet black on honey light). */
    val heroAccent: Color get() = if (dark) Color(0xFFFACC15) else Color(0xFF14110B)

    /** Hero card secondary label text color. */
    val heroSub: Color get() = if (dark) Color(0xFFB0A894) else Color(0xFF4A380C)

    /** Hero card internal hairline divider color. */
    val heroDivider: Color get() = if (dark) Color(0x30F5B800) else Color(0x2614110B)

    /** Hero card negative balance color. */
    val heroNegative: Color get() = if (dark) Color(0xFFFF8A8A) else Color(0xFF991B1B)

    /** Hero card crisp rim border (gold rim on dark smoked card; null on light honey card). */
    val heroBorder: Color? get() = if (dark) Color(0x96F5B800) else null

    /** Line around each date in Home's calendar: the hero card's gold rim, or its dark gold on white. */
    val dateLine: Color get() = heroBorder ?: heroGradient.last()
}

fun snapPalette(palette: ThemePalette): SnapPalette =
    SnapPalette(
        dark = palette.dark,
        canvas = parseColor(palette.canvas),
        card = parseColor(palette.card),
        field = parseColor(palette.field),
        text = parseColor(palette.text),
        muted = parseColor(palette.muted),
        faint = parseColor(palette.faint),
        border = parseColor(palette.border),
        inputBorder = parseColor(palette.inputBorder),
        ghostBorder = parseColor(palette.ghostBorder),
        focus = parseColor(palette.focus),
        navBg = parseColor(palette.navBg),
        primary = parseColor(palette.primary),
        onPrimary = parseColor(palette.onPrimary),
        primarySoft = parseColor(palette.primarySoft),
        onPrimarySoft = parseColor(palette.onPrimarySoft),
        link = parseColor(palette.link),
        gradient = palette.gradient.map(::parseColor),
        glow = parseColor(palette.glow),
        shadow = parseColor(palette.shadow),
        heroGradient = palette.heroGradient.map(::parseColor),
        heroFg = parseColor(palette.onHero),
        ok = parseColor(palette.ok),
        okBg = parseColor(palette.okBg),
        warn = parseColor(palette.warn),
        warnBg = parseColor(palette.warnBg),
        error = parseColor(palette.error),
        errorBg = parseColor(palette.errorBg),
        chartColors = palette.chartColors.map(::parseColor),
    )
