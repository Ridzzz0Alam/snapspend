package com.snapspend.core.misc

object FontFamilyNames {
    const val REGULAR = "Inter_400Regular"
    const val MEDIUM = "Inter_500Medium"
    const val SEMIBOLD = "Inter_600SemiBold"
    const val BOLD = "Inter_700Bold"
    const val MONO = "GoogleSansCode_400Regular"
}

private val INTER_STEPS: List<String> =
    listOf(
        FontFamilyNames.REGULAR,
        FontFamilyNames.MEDIUM,
        FontFamilyNames.SEMIBOLD,
        FontFamilyNames.BOLD,
    )

private fun weightValue(weight: Any?): Double? =
    when (weight) {
        null -> 400.0
        is Number -> weight.toDouble()
        is String ->
            when (weight) {
                "bold" -> 700.0
                "normal" -> 400.0
                else -> weight.toDoubleOrNull()
            }
        else -> null
    }

fun fontForWeight(weight: Any?): String {
    val value = weightValue(weight) ?: return FontFamilyNames.REGULAR
    if (!value.isFinite() || value < 500) return FontFamilyNames.REGULAR
    if (value < 600) return FontFamilyNames.MEDIUM
    if (value < 700) return FontFamilyNames.SEMIBOLD
    return FontFamilyNames.BOLD
}

data class SettingsFont(
    val fontSize: Double?,
    val fontFamily: String,
)

fun settingsType(
    fontSize: Double?,
    fontWeight: Any? = null,
    fontFamily: String? = null,
): SettingsFont {
    val family = fontFamily ?: fontForWeight(fontWeight)
    val step = INTER_STEPS.indexOf(family)

    fun capped(max: Int): String = if (step in 0..max) INTER_STEPS[step] else family
    if (step < 0 || fontSize == null) return SettingsFont(fontSize, family)
    if (fontSize == 16.0 || fontSize == 17.0) {
        return SettingsFont(15.0, if (step <= 1) family else FontFamilyNames.MEDIUM)
    }
    if (fontSize == 15.0) {
        return SettingsFont(fontSize, if (step <= 2) family else FontFamilyNames.SEMIBOLD)
    }
    if (fontSize >= 18.0 && fontSize <= 22.0) {
        return SettingsFont(17.0, if (step <= 2) family else FontFamilyNames.SEMIBOLD)
    }
    return SettingsFont(fontSize, family)
}
