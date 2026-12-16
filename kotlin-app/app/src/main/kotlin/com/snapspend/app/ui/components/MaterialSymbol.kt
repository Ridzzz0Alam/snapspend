package com.snapspend.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.snapspend.app.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The old app's icons: expo-symbols drew Material Symbols (outlined, weight 400) from
 * `MaterialSymbols_400Regular.ttf`, looking each name up in its `symbols.json`. The same font and
 * table are bundled here, so every icon looks as it did.
 */
private val SymbolsFont = FontFamily(Font(R.font.material_symbols_400_regular))

private object SymbolCodes {
    @Volatile private var codes: Map<String, Int>? = null

    fun of(
        context: Context,
        name: String,
    ): Int? {
        val map =
            codes ?: synchronized(this) {
                codes ?: load(context).also { codes = it }
            }
        return map[name]
    }

    private fun load(context: Context): Map<String, Int> {
        val text =
            context.assets
                .open("material_symbols.json")
                .bufferedReader()
                .use { it.readText() }
        val obj = Json.parseToJsonElement(text) as JsonObject
        return obj.mapValues { (_, value) -> (value as JsonPrimitive).content.toInt() }
    }
}

/** A Material Symbol by its name (`chevron_right`), `size` square, like expo's `SymbolView`. */
@Composable
fun MaterialSymbol(
    name: String,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val code = remember(name) { SymbolCodes.of(context, name) }
    // Icons keep their dp size whatever the system font scale, like a fixed-size view.
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Box(
        modifier =
            modifier
                .size(size)
                .let { base ->
                    if (contentDescription == null) base else base.semantics { this.contentDescription = contentDescription }
                },
        contentAlignment = Alignment.Center,
    ) {
        if (code != null) {
            BasicText(
                text = String(Character.toChars(code)),
                style =
                    TextStyle(
                        fontFamily = SymbolsFont,
                        color = tint,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    ),
            )
        }
    }
}
