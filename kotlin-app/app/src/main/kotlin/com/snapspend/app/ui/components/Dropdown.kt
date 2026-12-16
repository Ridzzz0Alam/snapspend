package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.snapspend.app.ui.theme.InterRegular
import com.snapspend.app.ui.theme.LocalSnapPalette

data class DropdownOption(
    val value: String,
    val title: String,
    val subtitle: String? = null,
)

private const val SEARCH_FROM = 10

/** A drop-down field (D96): shows the current choice with a ▾, and opens a list to pick from. */
@Composable
fun Dropdown(
    label: String,
    value: String,
    options: List<DropdownOption>,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Choose…",
) {
    val c = LocalSnapPalette.current
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val current = options.firstOrNull { it.value == value }
    val close = {
        open = false
        query = ""
    }
    val shape = RoundedCornerShape(10.dp)
    val shown =
        remember(options, query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                options
            } else {
                options.filter { "${it.title} ${it.subtitle ?: ""}".lowercase().contains(q) }
            }
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(shape)
                .background(c.field, shape)
                .border(1.dp, c.border, shape)
                .clickable(role = Role.Button) { open = true }
                .semantics {
                    contentDescription = "$label: ${current?.title ?: (value.ifEmpty { placeholder })}. Change"
                }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SnapText(
                text = current?.title ?: value.ifEmpty { placeholder },
                color = c.text,
                fontSize = 16f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (current?.subtitle != null) {
                SnapText(
                    text = current.subtitle,
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 18f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MaterialSymbol(name = "expand_more", tint = c.muted, size = 24.dp)
    }
    if (open) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.8f).dp
        Dialog(
            onDismissRequest = close,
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
                            onClick = close,
                        ).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .heightIn(max = maxHeight)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.card)
                            .border(1.dp, c.border, RoundedCornerShape(16.dp))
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
                        fontSize = 17f,
                        fontWeight = 600,
                    )
                    if (options.size >= SEARCH_FROM) {
                        val searchShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier =
                                Modifier
                                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(searchShape)
                                    .background(c.field, searchShape)
                                    .border(1.dp, c.border, searchShape)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .semantics { contentDescription = "Search $label" },
                        ) {
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle =
                                    TextStyle(
                                        color = c.text,
                                        fontFamily = InterRegular,
                                        fontSize = 16.sp,
                                    ),
                                cursorBrush = SolidColor(c.primary),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (query.isEmpty()) {
                                            SnapText(
                                                text = "Search",
                                                color = c.muted,
                                                fontSize = 16f,
                                            )
                                        }
                                        inner()
                                    }
                                },
                            )
                        }
                    }
                    if (shown.isEmpty()) {
                        SnapText(
                            text = "Nothing matches.",
                            modifier = Modifier.padding(16.dp),
                            color = c.muted,
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = maxHeight - 120.dp)) {
                            items(shown, key = { it.value }) { item ->
                                val selected = item.value == value
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 56.dp)
                                            .clickable(role = Role.RadioButton) {
                                                onChange(item.value)
                                                close()
                                            }.semantics {
                                                contentDescription =
                                                    if (item.subtitle != null) "${item.title}. ${item.subtitle}" else item.title
                                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        SnapText(
                                            text = item.title,
                                            color = if (selected) c.link else c.text,
                                            fontSize = 16f,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                        if (item.subtitle != null) {
                                            SnapText(
                                                text = item.subtitle,
                                                color = c.muted,
                                                fontSize = 13f,
                                                lineHeight = 18f,
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.then(if (selected) Modifier else Modifier)) {
                                        if (selected) {
                                            MaterialSymbol(name = "check", tint = c.primary, size = 22.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
