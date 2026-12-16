package com.snapspend.app.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.snapspend.app.R
import com.snapspend.core.misc.FontFamilyNames

val InterRegular = FontFamily(Font(R.font.inter_regular, FontWeight.Normal))
val InterMedium = FontFamily(Font(R.font.inter_medium, FontWeight.Normal))
val InterSemiBold = FontFamily(Font(R.font.inter_semibold, FontWeight.Normal))
val InterBold = FontFamily(Font(R.font.inter_bold, FontWeight.Normal))
val GoogleSansCode = FontFamily(Font(R.font.google_sans_code_regular, FontWeight.Normal))

fun fontFamilyFor(name: String): FontFamily =
    when (name) {
        FontFamilyNames.MEDIUM -> InterMedium
        FontFamilyNames.SEMIBOLD -> InterSemiBold
        FontFamilyNames.BOLD -> InterBold
        FontFamilyNames.MONO -> GoogleSansCode
        else -> InterRegular
    }
