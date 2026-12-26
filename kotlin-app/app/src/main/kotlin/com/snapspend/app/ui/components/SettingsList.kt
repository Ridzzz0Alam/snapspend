package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette

@Composable
fun SettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    plain: Boolean = false,
    footerContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = LocalSnapPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) {
            SnapText(
                text = title.uppercase(),
                modifier = Modifier.padding(start = 14.dp),
                color = c.muted,
                fontSize = 11f,
                fontWeight = 600,
                letterSpacing = 0.6f,
            )
        }
        Box(
            modifier = Modifier.fillMaxWidth().cardSurface(c, RoundedCornerShape(16.dp)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
            ) {
                content()
            }
        }
        if (footer != null) {
            SnapText(
                text = footer,
                modifier = Modifier.padding(horizontal = 14.dp),
                color = c.muted,
                fontSize = 12f,
                lineHeight = 16f,
            )
        }
        footerContent?.invoke()
    }
}

@Composable
fun SettingsDivider(plain: Boolean = false) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = if (plain) 14.dp else 60.dp)
                .height(0.5.dp)
                .background(c.border),
    )
}

@Composable
fun SettingsRow(
    title: String,
    icon: String? = null,
    subtitle: String? = null,
    subtitleTone: String = "muted",
    onPress: (() -> Unit)? = null,
    chevron: Boolean = onPress != null,
    busy: Boolean = false,
    disabled: Boolean = false,
    selected: Boolean? = null,
    switchValue: Boolean? = null,
    danger: Boolean = false,
    /** Shows this store's logo instead of [icon]. */
    store: String? = null,
) {
    val c = LocalSnapPalette.current
    val subColor =
        when (subtitleTone) {
            "warn" -> c.warn
            "ok" -> c.ok
            else -> c.muted
        }
    val tint =
        when {
            danger -> c.error
            subtitleTone == "warn" -> c.warn
            subtitleTone == "ok" -> c.ok
            else -> c.onPrimarySoft
        }
    val iconBg =
        when {
            danger -> c.errorBg
            subtitleTone == "warn" -> c.warnBg
            subtitleTone == "ok" -> c.okBg
            else -> c.primarySoft
        }
    val radio = selected != null
    val toggle = switchValue != null
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val enabled = onPress != null && !disabled && !busy
    val role =
        when {
            toggle -> Role.Switch
            radio -> Role.RadioButton
            else -> Role.Button
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                // Old `row`: minHeight 56.
                .defaultMinSize(minHeight = 56.dp)
                .background(if (pressed && enabled) c.field else Color.Transparent)
                .rnOpacity(if (disabled) 0.5f else 1f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = role,
                    onClick = { onPress?.invoke() },
                ).semantics {
                    contentDescription = if (subtitle != null) "$title. $subtitle" else title
                }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (store != null) {
            StoreAvatar(store = store, size = 34)
        } else if (icon != null) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .background(iconBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                MaterialSymbol(
                    name = icon,
                    tint = tint,
                    size = 18.dp,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            SnapText(
                text = title,
                color = if (danger) c.error else c.text,
                fontSize = 15f,
                fontWeight = 500,
            )
            if (subtitle != null) {
                SnapText(
                    text = subtitle,
                    color = subColor,
                    fontSize = 12f,
                    lineHeight = 16f,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            busy -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            toggle -> {
                NativeSwitch(
                    checked = switchValue == true,
                    onCheckedChange = null,
                    enabled = !disabled,
                    trackOn = c.primary,
                    trackOff = c.border,
                )
            }
            radio -> {
                Box(modifier = Modifier.alpha(if (selected == true) 1f else 0f)) {
                    MaterialSymbol(
                        name = "check",
                        tint = c.primary,
                        size = 22.dp,
                    )
                }
            }
            chevron -> {
                MaterialSymbol(
                    name = "chevron_right",
                    tint = c.muted,
                    size = 22.dp,
                )
            }
        }
    }
}
