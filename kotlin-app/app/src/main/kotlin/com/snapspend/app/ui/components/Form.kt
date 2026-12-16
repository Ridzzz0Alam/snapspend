package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.snapspend.app.ui.theme.InterRegular
import com.snapspend.app.ui.theme.LocalSnapPalette

enum class BannerTone(
    val wire: String,
) {
    OK("ok"),
    WARN("warn"),
    ERROR("error"),
}

@Composable
fun Banner(
    tone: BannerTone,
    text: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    val fg =
        when (tone) {
            BannerTone.OK -> c.ok
            BannerTone.WARN -> c.warn
            BannerTone.ERROR -> c.error
        }
    val bg =
        when (tone) {
            BannerTone.OK -> c.okBg
            BannerTone.WARN -> c.warnBg
            BannerTone.ERROR -> c.errorBg
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(12.dp))
                .padding(12.dp),
    ) {
        SnapText(text = text, color = fg, fontWeight = 500)
    }
}

@Composable
fun Banner(
    tone: BannerTone,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalSnapPalette.current
    val bg =
        when (tone) {
            BannerTone.OK -> c.okBg
            BannerTone.WARN -> c.warnBg
            BannerTone.ERROR -> c.errorBg
        }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(12.dp))
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
fun FormField(
    value: String,
    onChangeText: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    error: String? = null,
    placeholder: String? = null,
    keyboardType: String? = null,
    small: Boolean = false,
    autoCapitalize: String = "sentences",
) {
    val c = LocalSnapPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ringColor =
        if (error != null) {
            c.error
        } else if (focused) {
            c.focus
        } else {
            null
        }
    val shape = RoundedCornerShape(if (small) 12.dp else 14.dp)
    val ringShape = RoundedCornerShape(if (small) 14.dp else 16.dp)
    val inputHeight = if (small) 44.dp else 48.dp
    val horizontal = if (small) 12.dp else 16.dp
    val fontSize = if (small) 14f else 16f
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            SnapText(
                text = label,
                modifier = Modifier.padding(start = 2.dp),
                color = c.muted,
                fontSize = 14f,
                lineHeight = 20f,
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    // Old `ring` (borderWidth 2, margin -2): drawn 2 dp outside the box, no layout space.
                    .drawBehind {
                        val color = ringColor ?: return@drawBehind
                        val w = 2.dp.toPx()
                        val outline =
                            ringShape.createOutline(
                                Size(size.width + 2 * w, size.height + 2 * w),
                                layoutDirection,
                                this,
                            )
                        translate(-w, -w) {
                            clipPath(
                                androidx.compose.ui.graphics
                                    .Path()
                                    .apply { addOutline(outline) },
                            ) {
                                drawOutline(outline, color.copy(alpha = 0.2f), style = Stroke(width = 2 * w))
                            }
                        }
                    },
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChangeText,
                // Without it `focused` never changes and the focus border and ring never show.
                interactionSource = interaction,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(c.card, shape)
                        .border(1.dp, ringColor ?: c.inputBorder, shape)
                        .defaultMinSize(minHeight = inputHeight)
                        .padding(horizontal = horizontal, vertical = 10.dp)
                        .semantics {
                            contentDescription = label ?: placeholder ?: ""
                        },
                singleLine = true,
                textStyle =
                    TextStyle(
                        color = c.text,
                        fontFamily = InterRegular,
                        fontSize = fontSize.sp,
                    ),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions =
                    KeyboardOptions(
                        capitalization =
                            when (autoCapitalize) {
                                "none" -> KeyboardCapitalization.None
                                "words" -> KeyboardCapitalization.Words
                                "characters" -> KeyboardCapitalization.Characters
                                else -> KeyboardCapitalization.Sentences
                            },
                        keyboardType =
                            when (keyboardType) {
                                "decimal-pad" -> KeyboardType.Decimal
                                "number-pad", "numeric" -> KeyboardType.Number
                                else -> KeyboardType.Text
                            },
                        imeAction = ImeAction.Default,
                    ),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder != null) {
                            SnapText(
                                text = placeholder,
                                color = c.faint,
                                fontSize = fontSize,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        if (error != null) {
            SnapText(
                text = error,
                modifier = Modifier.padding(start = 2.dp),
                color = c.error,
                fontSize = 12f,
            )
        }
    }
}

@Composable
fun <T> Segmented(
    options: List<T>,
    value: T,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
) {
    val c = LocalSnapPalette.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(c.field, RoundedCornerShape(14.dp))
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in options) {
            val selected = option == value
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) c.card else Color.Transparent)
                        .clickable(role = Role.Button) { onChange(option) }
                        .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                SnapText(
                    text = label(option),
                    color = if (selected) c.link else c.muted,
                    fontWeight = 600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun Picker(
    label: String,
    value: String,
    options: List<String>,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(c.card, shape)
                .border(1.dp, c.inputBorder, shape)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = "$label: $value. Change" }
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SnapText(
            text = value,
            modifier = Modifier.weight(1f),
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MaterialSymbol(
            name = "expand_more",
            tint = c.text,
            size = 22.dp,
        )
    }
    if (open) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.8f).dp
        Dialog(
            onDismissRequest = { open = false },
            properties =
                DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x80000000))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { open = false },
                        ).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(c.card)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ).padding(vertical = 8.dp),
                ) {
                    SnapText(
                        text = label,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = c.text,
                        fontSize = 16f,
                        fontWeight = 600,
                    )
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxHeight)
                                .verticalScroll(rememberScrollState()),
                    ) {
                        for (option in options) {
                            val selected = option == value
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clickable(role = Role.Button) {
                                            onChange(option)
                                            open = false
                                        }.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                SnapText(
                                    text = option,
                                    color = if (selected) c.link else c.text,
                                    fontWeight = if (selected) 700 else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
