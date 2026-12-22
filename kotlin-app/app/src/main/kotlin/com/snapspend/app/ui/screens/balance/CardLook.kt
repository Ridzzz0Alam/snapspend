package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.parseCardColor

/** The colours to pick from, or any other one (D136); a built-in card can also keep its bank's design. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorChoice(
    selected: String?,
    withDesign: Boolean,
    /** Offers the drawn green Wise card (D144); not for a second colour. */
    withWiseGreen: Boolean,
    onSelect: (String?) -> Unit,
) {
    val c = LocalSnapPalette.current
    var picking by rememberSaveable { mutableStateOf(false) }
    val own = selected != null && (picking || (selected !in CARD_COLORS && selected != WISE_GREEN_COLOR))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (withDesign) {
                Swatch(
                    fill = c.card,
                    icon = if (selected == null) "check" else "credit_card",
                    tint = c.text,
                    label = "Bank design",
                    isSelected = selected == null,
                    onSelect = {
                        picking = false
                        onSelect(null)
                    },
                )
            }
            CARD_COLORS.forEachIndexed { index, look ->
                val isSelected = look == selected && !own
                Swatch(
                    fill = cardColor(look),
                    icon = if (isSelected) "check" else null,
                    tint = inkOn(cardColor(look)),
                    label = "Colour ${index + 1}",
                    isSelected = isSelected,
                    onSelect = {
                        picking = false
                        onSelect(look)
                    },
                )
            }
            if (withWiseGreen) {
                val isSelected = selected == WISE_GREEN_COLOR && !own
                Swatch(
                    fill = cardColor(WISE_GREEN_COLOR),
                    icon = if (isSelected) "check" else "credit_card",
                    tint = inkOn(cardColor(WISE_GREEN_COLOR)),
                    label = "Green Wise card",
                    isSelected = isSelected,
                    onSelect = {
                        picking = false
                        onSelect(WISE_GREEN_COLOR)
                    },
                )
            }
            Swatch(
                fill = if (own) cardColor(selected) else c.card,
                icon = "colorize",
                tint = if (own) inkOn(cardColor(selected)) else c.text,
                label = "Your own colour",
                isSelected = own,
                onSelect = {
                    picking = true
                    onSelect(selected ?: CARD_COLORS.first())
                },
            )
        }
        if (own) OwnColor(value = selected, onChange = onSelect)
    }
}

@Composable
private fun Swatch(
    fill: Color,
    icon: String?,
    tint: Color,
    label: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(fill)
                .border(if (isSelected) 3.dp else 1.dp, if (isSelected) c.primary else c.border, CircleShape)
                .clickable(role = Role.RadioButton, onClick = onSelect)
                .semantics {
                    selected = isSelected
                    contentDescription = label
                },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) MaterialSymbol(name = icon, tint = tint, size = 22.dp)
    }
}

private data class Hsv(
    val hue: Float,
    val saturation: Float,
    val value: Float,
) {
    val color: Color get() = Color.hsv(hue, saturation, value)
    val hex: String get() = "#%06X".format(color.toArgb() and 0xFFFFFF)
}

private fun hsvOf(hex: String): Hsv {
    val out = FloatArray(3)
    android.graphics.Color.colorToHSV(cardColor(hex).toArgb(), out)
    return Hsv(out[0].coerceIn(0f, 360f), out[1], out[2])
}

private val HUES = (0..6).map { Color.hsv(it * 60f, 1f, 1f) }

@Composable
private fun OwnColor(
    value: String,
    onChange: (String) -> Unit,
) {
    // Kept beside the colour itself: black and grey have no hue to read back.
    var hsv by remember { mutableStateOf(hsvOf(value)) }
    var text by remember { mutableStateOf(value) }
    if (parseCardColor(value) != hsv.hex) hsv = hsvOf(value)
    if (parseCardColor(text)?.let { it != parseCardColor(value) } == true) text = value

    fun pick(next: Hsv) {
        hsv = next
        text = next.hex
        onChange(next.hex)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ColorSlider("Colour", hsv.hue, 360f, HUES) { pick(hsv.copy(hue = it)) }
        ColorSlider(
            "Strength",
            hsv.saturation,
            1f,
            listOf(hsv.copy(saturation = 0f).color, hsv.copy(saturation = 1f).color),
        ) { pick(hsv.copy(saturation = it)) }
        ColorSlider(
            "Brightness",
            hsv.value,
            1f,
            listOf(Color.Black, hsv.copy(value = 1f).color),
        ) { pick(hsv.copy(value = it)) }
        FormField(
            label = "Colour code",
            value = text,
            onChangeText = { typed ->
                text = typed.take(7)
                parseCardColor(text)?.let {
                    hsv = hsvOf(it)
                    onChange(it)
                }
            },
            placeholder = "#1D4ED8",
            error = if (parseCardColor(text) == null) "Use 6 digits or letters A to F, for example #1D4ED8." else null,
            autoCapitalize = "characters",
        )
    }
}

/** A slider over the colours it goes through. */
@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    max: Float,
    track: List<Color>,
    onChange: (Float) -> Unit,
) {
    val none = Color.Transparent
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .background(Brush.horizontalGradient(track), CircleShape),
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..max,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            colors =
                SliderDefaults.colors(
                    thumbColor = LocalSnapPalette.current.text,
                    activeTrackColor = none,
                    inactiveTrackColor = none,
                    activeTickColor = none,
                    inactiveTickColor = none,
                ),
        )
    }
}
