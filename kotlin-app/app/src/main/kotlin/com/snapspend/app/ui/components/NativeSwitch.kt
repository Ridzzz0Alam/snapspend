package com.snapspend.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * React Native's `Switch` on Android is the platform's compact switch (SwitchCompat): a 34 x 14 dp
 * track and a 20 dp thumb that overhangs it; the view measures 47 x 27 dp (OnePlus 7). This draws the same thing with
 * the old app's colours; Material 3's Switch is a different, larger control.
 */
@Composable
fun NativeSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    trackOn: Color,
    trackOff: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    thumbColor: Color = Color.White,
) {
    val x by animateDpAsState(if (checked) 14.dp else 0.dp, tween(150), label = "thumb")
    val onTrackColor = if (trackOn.luminance() > 0.7f) trackOn.copy(alpha = 0.45f) else trackOn
    val track by animateColorAsState(if (checked) onTrackColor else trackOff, tween(150), label = "track")
    val base =
        if (onCheckedChange == null) {
            modifier
        } else {
            modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            )
        }
    Box(
        modifier = base.size(width = 47.dp, height = 27.dp).alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(width = 34.dp, height = 14.dp).background(track, RoundedCornerShape(7.dp)))
        Box(
            modifier =
                Modifier
                    .offset { IntOffset((x - 7.dp).roundToPx(), 0) }
                    .size(20.dp)
                    .shadow(2.dp, CircleShape)
                    .background(thumbColor, CircleShape),
        )
    }
}
