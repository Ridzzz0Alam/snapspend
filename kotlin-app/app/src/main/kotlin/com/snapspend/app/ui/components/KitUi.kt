package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snapspend.app.ui.theme.InterMedium
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapPalette

enum class ButtonKind {
    PRIMARY,
    SECONDARY,
    DANGER,
}

enum class ButtonSize {
    NORMAL,
    SMALL,
}

fun Modifier.kitGradient(
    colors: List<Color>,
    shape: Shape,
): Modifier =
    this
        .clip(shape)
        .drawBehind {
            val brush =
                Brush.linearGradient(
                    colors = colors,
                    start =
                        androidx.compose.ui.geometry
                            .Offset(size.width, 0f),
                    end =
                        androidx.compose.ui.geometry
                            .Offset(0f, size.height),
                )
            drawRect(brush)
        }

fun Modifier.cardSurface(
    palette: SnapPalette,
    shape: Shape = RoundedCornerShape(20.dp),
): Modifier =
    if (palette.dark) {
        background(palette.card, shape).border(0.5.dp, palette.border, shape)
    } else {
        this
            .shadow(
                elevation = 6.dp,
                shape = shape,
                ambientColor = palette.shadow.copy(alpha = 0.12f),
                spotColor = palette.shadow.copy(alpha = 0.12f),
            ).background(palette.card, shape)
            .border(0.5.dp, palette.border, shape)
    }

fun Modifier.glowShadow(
    palette: SnapPalette,
    shape: Shape,
): Modifier =
    this.shadow(
        elevation = 6.dp,
        shape = shape,
        ambientColor = palette.glow.copy(alpha = if (palette.dark) 0.45f else 0.24f),
        spotColor = palette.glow.copy(alpha = if (palette.dark) 0.45f else 0.24f),
    )

/** The gold card with a big amount: on Home, in Analytics and above the notifications. */
fun Modifier.heroSurface(
    palette: SnapPalette,
    shape: Shape,
): Modifier {
    val line = palette.heroBorder
    return if (line != null) {
        kitGradient(palette.heroGradient, shape).border(1.25.dp, line, shape)
    } else {
        glowShadow(palette, shape).kitGradient(palette.heroGradient, shape)
    }
}

/**
 * React Native `opacity`: on Android RN fades each thing a view draws on its own (no offscreen
 * layer), so a faded button's label shows its fill through it. Plain `alpha` flattens first.
 */
fun Modifier.rnOpacity(alpha: Float): Modifier =
    graphicsLayer {
        this.alpha = alpha
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

private fun pressedAlpha(
    pressed: Boolean,
    disabled: Boolean,
): Float = if (pressed || disabled) 0.5f else 1f

private val MaxStretchedButton = 280.dp

/** A button told to fill a wide row stays medium sized, in the middle (D151). Long labels may be wider. */
private fun Modifier.notWiderThanNeeded(): Modifier =
    layout { measurable, constraints ->
        val placeable =
            measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, MaxStretchedButton.roundToPx())))
        val width = maxOf(placeable.width, constraints.minWidth)
        layout(width, placeable.height) { placeable.place((width - placeable.width) / 2, 0) }
    }

/** 40 dp high, or 34 dp when [size] is small; the same on every screen (D151). */
@Composable
fun SnapButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    disabled: Boolean = false,
    kind: ButtonKind = ButtonKind.PRIMARY,
    size: ButtonSize = ButtonSize.NORMAL,
) {
    val c = LocalSnapPalette.current
    val small = size == ButtonSize.SMALL
    val shape = RoundedCornerShape(if (small) 10.dp else 12.dp)
    val fg =
        when (kind) {
            ButtonKind.PRIMARY -> c.onPrimary
            ButtonKind.SECONDARY -> c.link
            ButtonKind.DANGER -> Color.White
        }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var base =
        Modifier
            .height(if (small) 34.dp else 40.dp)
            .clip(shape)
    if (kind == ButtonKind.SECONDARY) {
        base = base.background(c.card, shape).border(1.dp, c.inputBorder, shape)
    } else if (kind == ButtonKind.DANGER) {
        base = base.background(c.error, shape)
    } else if (!small && !disabled) {
        base = base.glowShadow(c, shape).kitGradient(c.gradient, shape)
    } else {
        base = base.kitGradient(c.gradient, shape)
    }
    Box(
        modifier =
            modifier
                .notWiderThanNeeded()
                // Old `styles.dim` faded the whole button, fill included, so the alpha goes first.
                .rnOpacity(pressedAlpha(pressed, disabled))
                .then(base)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = !disabled,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = if (small) 12.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnapText(
            text = label.uppercase(),
            color = fg,
            fontSize = if (small) 12f else 14f,
            fontWeight = 600,
            lineHeight = if (small) 16f else 20f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            autoShrink = true,
        )
    }
}

@Composable
fun IconBox(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color? = null,
    content: @Composable () -> Unit,
) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            modifier
                .size(size)
                .background(tint ?: c.field, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun GhostButton(
    icon: String,
    accessibilityLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    dot: Color? = null,
    size: Dp = 40.dp,
    iconTint: Color? = null,
    enabled: Boolean = true,
) {
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(12.dp)
    val iconSize = size * 0.55f
    Box(modifier = modifier) {
        Box(
            modifier =
                Modifier
                    .size(size)
                    .background(c.card, shape)
                    .border(0.5.dp, c.ghostBorder, shape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = accessibilityLabel },
            contentAlignment = Alignment.Center,
        ) {
            MaterialSymbol(
                name = icon,
                tint = iconTint ?: c.text,
                size = iconSize,
            )
        }
        if (badge > 0) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-5).dp)
                        // A ring under the badge, not a border on it: that leaves a thin outline.
                        .background(c.card, CircleShape)
                        .padding(1.5.dp)
                        .height(16.dp)
                        .defaultMinSize(minWidth = 16.dp)
                        .background(c.error, CircleShape)
                        .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                SnapText(
                    text = if (badge > 9) "9+" else badge.toString(),
                    color = Color.White,
                    fontSize = 10f,
                    fontWeight = 700,
                    lineHeight = 13f,
                )
            }
        }
        if (dot != null) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-6).dp, y = 6.dp)
                        .size(9.dp)
                        .background(c.card, CircleShape)
                        .padding(1.5.dp)
                        .background(dot, CircleShape),
            )
        }
    }
}

@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    right: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = LocalSnapPalette.current
    if (onBack != null) {
        StackHeader(title = title, onBack = onBack, modifier = modifier, right = right)
        return
    }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(c.card)
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SnapText(
            text = title,
            modifier =
                Modifier
                    .weight(1f)
                    .semantics { heading() },
            color = c.text,
            fontSize = 24f,
            fontWeight = 700,
            lineHeight = 30f,
            letterSpacing = -0.3f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (right != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(10.dp),
                content = right,
            )
        }
    }
}

/**
 * The old app's stack screens used the native Android header (React Navigation native-stack):
 * a 56 dp toolbar on the card colour, a 56 dp "Navigate up" button at the edge, and the title
 * at the 72 dp keyline in the theme's medium font (Inter Medium) at 20 sp.
 */
@Composable
private fun StackHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    right: (@Composable RowScope.() -> Unit)?,
) {
    val c = LocalSnapPalette.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(c.card)
                .statusBarsPadding()
                .height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(56.dp)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Navigate up" },
            contentAlignment = Alignment.Center,
        ) {
            MaterialSymbol(name = "arrow_back", tint = c.text, size = 24.dp)
        }
        // A plain Text: the native title never went through the old app's text size remap.
        androidx.compose.material3.Text(
            text = title,
            modifier =
                Modifier
                    .padding(start = 16.dp, end = 16.dp)
                    .weight(1f)
                    .semantics { heading() },
            style =
                androidx.compose.ui.text.TextStyle(
                    color = c.text,
                    fontSize = 20.sp,
                    fontFamily = InterMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (right != null) {
            Row(
                modifier = Modifier.padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(10.dp),
                content = right,
            )
        }
    }
}

@Composable
fun IconButton(
    icon: String,
    accessibilityLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val c = LocalSnapPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier =
            modifier
                .size(width = 40.dp, height = 44.dp)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics { contentDescription = accessibilityLabel }
                // Old `styles.faint`: 0.3 while pressed or disabled.
                .rnOpacity(if (pressed || !enabled) 0.3f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        MaterialSymbol(
            name = icon,
            tint = if (danger) c.error else c.text,
            size = 22.dp,
        )
    }
}

@Composable
fun ScrollStatusBarShield(
    scrollY: Float,
    threshold: Float = 80f,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val alpha = (scrollY / threshold).coerceIn(0f, 1f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(color.copy(alpha = color.alpha * alpha)),
    )
}
