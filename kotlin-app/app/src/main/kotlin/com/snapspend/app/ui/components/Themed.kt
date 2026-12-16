package com.snapspend.app.ui.components

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.fontFamilyFor
import com.snapspend.core.misc.settingsType
import kotlin.math.roundToInt

private const val MIN_SHRINK_SP = 6f

@Composable
fun SnapText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalSnapPalette.current.text,
    fontSize: Float? = null,
    fontWeight: Any? = null,
    fontFamily: String? = null,
    lineHeight: Float? = null,
    letterSpacing: Float? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
    selectable: Boolean = false,
    autoShrink: Boolean = false,
) {
    SnapText(
        text = AnnotatedString(text),
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        lineHeight = lineHeight,
        letterSpacing = letterSpacing,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
        selectable = selectable,
        autoShrink = autoShrink,
    )
}

@Composable
fun SnapText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = LocalSnapPalette.current.text,
    fontSize: Float? = null,
    fontWeight: Any? = null,
    fontFamily: String? = null,
    lineHeight: Float? = null,
    letterSpacing: Float? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
    selectable: Boolean = false,
    autoShrink: Boolean = false,
) {
    val sourceSize = fontSize
    val scaled = settingsType(sourceSize?.toDouble(), fontWeight, fontFamily)
    val outputSize = scaled.fontSize?.toFloat()
    val size = outputSize ?: 14f
    val scaledLine =
        if (sourceSize != null && lineHeight != null && outputSize != null && outputSize != sourceSize) {
            (lineHeight * (outputSize / sourceSize)).roundToInt().toFloat()
        } else {
            lineHeight
        }
    val spacing = letterSpacing ?: if (fontFamily == null) size * 0.02f else 0f
    val style =
        TextStyle(
            color = color,
            fontSize = size.sp,
            fontFamily = fontFamilyFor(scaled.fontFamily),
            fontWeight = FontWeight.Normal,
            letterSpacing = spacing.sp,
        ).let { base ->
            if (scaledLine != null) base.copy(lineHeight = scaledLine.sp) else base
        }.merge(rnTextBox(hasLineHeight = scaledLine != null))
    val content: @Composable () -> Unit = {
        Text(
            text = text,
            modifier = modifier,
            style = style,
            maxLines = maxLines,
            overflow = overflow,
            textAlign = textAlign ?: TextAlign.Unspecified,
            // RN `adjustsFontSizeToFit`: the biggest size up to the asked one that fits.
            autoSize = if (autoShrink && size > MIN_SHRINK_SP) TextAutoSize.StepBased(MIN_SHRINK_SP.sp, size.sp, 0.25.sp) else null,
        )
    }
    if (selectable) {
        SelectionContainer { content() }
    } else {
        content()
    }
}

/**
 * React Native's Android text box, which the old layouts were measured with: with a `lineHeight`
 * every line is exactly that tall with the glyphs centred (no trimming at the top or bottom);
 * without one the font padding is kept (`includeFontPadding` defaults to true there).
 */
internal fun rnTextBox(hasLineHeight: Boolean): TextStyle =
    if (hasLineHeight) {
        TextStyle(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    } else {
        TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = true))
    }
