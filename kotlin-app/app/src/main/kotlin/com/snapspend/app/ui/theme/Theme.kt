package com.snapspend.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.core.view.WindowCompat
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.misc.paletteFor

val LocalSnapPalette =
    compositionLocalOf<SnapPalette> {
        error("SnapSpendTheme is not set up")
    }

@Composable
fun rememberSnapPalette(colorMode: ColorMode): SnapPalette {
    val dark =
        when (colorMode) {
            ColorMode.SYSTEM -> isSystemInDarkTheme()
            ColorMode.LIGHT -> false
            ColorMode.DARK -> true
        }
    return remember(dark) { snapPalette(paletteFor(dark)) }
}

@Composable
fun SnapSpendTheme(
    colorMode: ColorMode,
    content: @Composable () -> Unit,
) {
    val palette = rememberSnapPalette(colorMode)
    val scheme =
        if (palette.dark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primarySoft,
                onPrimaryContainer = palette.onPrimarySoft,
                secondary = palette.link,
                onSecondary = palette.onPrimary,
                background = palette.canvas,
                onBackground = palette.text,
                surface = palette.card,
                onSurface = palette.text,
                surfaceVariant = palette.field,
                onSurfaceVariant = palette.muted,
                outline = palette.inputBorder,
                outlineVariant = palette.border,
                error = palette.error,
                onError = Color.White,
                scrim = Color.Black,
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primarySoft,
                onPrimaryContainer = palette.onPrimarySoft,
                secondary = palette.link,
                onSecondary = palette.onPrimary,
                background = palette.canvas,
                onBackground = palette.text,
                surface = palette.card,
                onSurface = palette.text,
                surfaceVariant = palette.field,
                onSurfaceVariant = palette.muted,
                outline = palette.inputBorder,
                outlineVariant = palette.border,
                error = palette.error,
                onError = Color.White,
                scrim = Color.Black,
            )
        }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !palette.dark
            controller.isAppearanceLightNavigationBars = !palette.dark
        }
    }
    CompositionLocalProvider(LocalSnapPalette provides palette) {
        MaterialTheme(colorScheme = scheme) {
            CompositionLocalProvider(
                LocalTextStyle provides TextStyle(color = palette.text),
            ) {
                content()
            }
        }
    }
}

@Immutable
data class ThemeColors(
    val palette: SnapPalette,
) {
    val primaryArgb: Int get() = palette.primary.toArgb()
}
