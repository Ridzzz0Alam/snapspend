package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snapspend.app.R
import com.snapspend.app.media.CardPhoto
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SnapText
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.ERSTE_ID
import com.snapspend.core.balance.INK_DARK
import com.snapspend.core.balance.INK_LIGHT
import com.snapspend.core.balance.isBuiltInCard
import com.snapspend.core.money.formatMoney

/**
 * The cards as Google Wallet draws them (D130). Sizes are in units of the owner's screenshot, where
 * a card is 516 wide, 324 high and shows 234 when another card lies over it.
 */
internal const val CARD_WIDTH = 516f
internal const val CARD_HEIGHT = 324f
internal const val CARD_STRIP = 234f

/** Where the logos end and the balance may start. */
private const val LOGO_BOTTOM = 80f

/** The least of a covered card that has room for its balance. */
private const val BALANCE_STRIP = 150f

/** Height of the label and the balance under it, at the normal font size. */
private val BALANCE_LINES = 54.dp

private const val SKRILL = "skrill"
private const val WISE = "wise"
private const val REVOLUT = "revolut"
private const val PHOTO = "photo"
private const val WISE_GREEN = "wise-green"

/**
 * The green Wise card (D144). It is saved as this colour, so it needs no database or sync change,
 * and an older version shows a green card with the name.
 */
internal const val WISE_GREEN_COLOR = "#9FE870"
private val WISE_FOREST = Color(0xFF163300)

/** Colours for a card without its bank's design (D134). */
internal val CARD_COLORS =
    listOf(
        "#1D4ED8",
        "#0E7490",
        "#15803D",
        "#B45309",
        "#B91C1C",
        "#BE185D",
        "#6D28D9",
        "#374151",
        "#F5C518",
        "#E5E7EB",
    )

private val DARK_INK = Color(0xFF1C1917)

internal fun cardColor(hex: String): Color = Color(("FF" + hex.drop(1)).toLong(16))

internal fun inkOn(color: Color): Color = if (color.luminance() > 0.4f) DARK_INK else Color.White

/** The built-in design to draw, or null for a plain colour with the card's name. */
private fun design(card: BalanceCard): String? =
    if (card.color == WISE_GREEN_COLOR && card.color2 == null) {
        WISE_GREEN
    } else {
        card.id.takeIf { card.color == null && isBuiltInCard(it) }
    }

private fun background(card: BalanceCard): Brush =
    when (design(card)) {
        SKRILL -> SolidColor(Color(0xFF6E0070))
        WISE -> SolidColor(Color(0xFFE0BD09))
        REVOLUT ->
            Brush.horizontalGradient(
                0f to Color(0xFF00B7B7),
                0.8f to Color(0xFF00D3D5),
                1f to Color(0xFF00C8C8),
            )
        ERSTE_ID -> SolidColor(Color(0xFF017DC7))
        WISE_GREEN -> SolidColor(cardColor(WISE_GREEN_COLOR))
        else -> {
            val color = cardColor(card.color ?: CARD_COLORS.first())
            card.color2?.let { Brush.linearGradient(listOf(color, cardColor(it))) } ?: SolidColor(color)
        }
    }

/** White can't be read on the yellow and teal cards, so their balance is dark. */
private fun ink(
    card: BalanceCard,
    photo: CardPhoto?,
): Color =
    when {
        card.ink == INK_LIGHT -> Color.White
        card.ink == INK_DARK -> DARK_INK
        photo != null -> if (photo.bright) DARK_INK else Color.White
        else ->
            when (design(card)) {
                WISE -> Color(0xFF2B1D00)
                REVOLUT -> Color(0xFF00302F)
                WISE_GREEN -> WISE_FOREST
                null -> {
                    val color = cardColor(card.color ?: CARD_COLORS.first())
                    inkOn(card.color2?.let { lerp(color, cardColor(it), 0.5f) } ?: color)
                }
                else -> Color.White
            }
    }

internal fun balanceText(b: CardBalance): String = b.summary?.let { formatMoney(it.balance, b.currency) } ?: "Not set"

/** One card, full height. [visible] is how much of it isn't covered: the balance is centred in that. */
@Composable
internal fun CardFace(
    balance: CardBalance,
    modifier: Modifier = Modifier,
    visible: Dp? = null,
    /** The card's own picture, instead of its colours and logo (D135). */
    photo: CardPhoto? = null,
) {
    val card = balance.card
    val ink = ink(card, photo)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val u = maxWidth / CARD_WIDTH
        val shown = visible ?: (u * CARD_STRIP)
        val hasBalance = shown >= u * BALANCE_STRIP
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(u * CARD_HEIGHT)
                    .clip(RoundedCornerShape(u * 26f))
                    .background(background(card)),
        ) {
            if (photo != null) {
                Image(
                    bitmap = photo.image,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            when (if (photo != null) PHOTO else design(card)) {
                // Lined up to be arranged (D137) there is no balance to tell a photo by, so it says its name.
                PHOTO -> if (!hasBalance) PhotoName(card.title, ink, u)
                SKRILL -> {
                    Logo(R.drawable.card_logo_skrill, u, x = 28f, y = 25f, height = 33f, ratio = 4.49f)
                    MaterialSymbol(
                        name = "cloud",
                        tint = Color.White,
                        size = u * 62f,
                        modifier = Modifier.offset(x = u * 428f, y = u * 12f),
                    )
                    Mark("VIRTUAL", u, y = 68f, right = 26f, size = 14f)
                }
                WISE -> {
                    Image(
                        painter = painterResource(R.drawable.card_art_wise),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopStart,
                    )
                    Logo(R.drawable.card_logo_wise, u, x = 275f, y = 31f, height = 47f, ratio = 4.4f)
                }
                REVOLUT -> {
                    Logo(R.drawable.card_logo_revolut, u, x = 29f, y = 31f, height = 38f, ratio = 4.3f)
                    Mark("VIRTUAL", u, y = 40f, right = 30f, size = 16f, alpha = 0.6f)
                }
                ERSTE_ID -> {
                    Logo(R.drawable.card_logo_erste, u, x = 28f, y = 19f, height = 46f, ratio = 3.4f)
                    Mark("Debit", u, y = 44f, right = 18f, size = 20f)
                    Logo(R.drawable.card_tap_to_pay, u, x = 421f, y = 143f, height = 28f, ratio = 2.75f)
                    Logo(R.drawable.card_logo_visa, u, x = 383f, y = 271f, height = 37f, ratio = 3.1f)
                }
                WISE_GREEN -> {
                    Logo(R.drawable.card_logo_wise, u, x = 275f, y = 31f, height = 47f, ratio = 4.4f, tint = WISE_FOREST)
                    Logo(R.drawable.card_tap_to_pay, u, x = 421f, y = 143f, height = 28f, ratio = 2.75f, tint = WISE_FOREST)
                    Logo(R.drawable.card_logo_visa, u, x = 383f, y = 249f, height = 37f, ratio = 3.1f)
                    Mark("Infinite", u, y = 288f, right = 18f, size = 16f)
                }
                else ->
                    SnapText(
                        text = card.title,
                        modifier = Modifier.fillMaxWidth().padding(start = u * 28f, top = u * 22f, end = u * 28f),
                        color = ink,
                        fontSize = 22f,
                        fontWeight = 700,
                        maxLines = 1,
                        autoShrink = true,
                    )
            }
            // Many cards lined up to be arranged (D137): the logo or name only, not half a balance.
            if (!hasBalance) return@Box
            // With a large font setting the two lines grow only as far as the card has room for them.
            val fontScale = LocalDensity.current.fontScale
            val fit = ((shown - u * LOGO_BOTTOM) / (BALANCE_LINES * fontScale)).coerceAtMost(1f)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = u * LOGO_BOTTOM)
                        .height(shown - u * LOGO_BOTTOM)
                        .padding(horizontal = u * 98f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        if (photo == null) {
                            Modifier
                        } else {
                            Modifier
                                .background(plate(ink), RoundedCornerShape(u * 20f))
                                .padding(horizontal = u * 22f, vertical = u * 6f)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SnapText(
                        // Each card its own; the main balance on Home is all of them together (D142).
                        text = "Available balance",
                        color = ink,
                        fontSize = 12f * fit,
                        fontWeight = 500,
                        maxLines = 1,
                    )
                    SnapText(
                        text = balanceText(balance),
                        color = ink,
                        fontSize = 26f * fit,
                        fontWeight = 700,
                        maxLines = 1,
                        autoShrink = true,
                    )
                }
            }
        }
    }
}

/** Behind text on a picture, which can have any pattern. */
private fun plate(ink: Color): Color = (if (ink.luminance() > 0.5f) Color.Black else Color.White).copy(alpha = 0.45f)

@Composable
private fun PhotoName(
    title: String,
    ink: Color,
    u: Dp,
) {
    Box(modifier = Modifier.fillMaxWidth().padding(start = u * 14f, top = u * 14f, end = u * 14f)) {
        SnapText(
            text = title,
            modifier =
                Modifier
                    .background(plate(ink), RoundedCornerShape(u * 16f))
                    .padding(horizontal = u * 14f, vertical = u * 4f),
            color = ink,
            fontSize = 20f,
            fontWeight = 700,
            maxLines = 1,
            autoShrink = true,
        )
    }
}

@Composable
private fun Logo(
    drawable: Int,
    u: Dp,
    x: Float,
    y: Float,
    height: Float,
    ratio: Float,
    tint: Color? = null,
) {
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        modifier =
            Modifier
                .offset(x = u * x, y = u * y)
                .width(u * (height * ratio))
                .height(u * height),
        colorFilter = tint?.let { ColorFilter.tint(it) },
    )
}

/** Small print at the right edge; scales with the card, not with the font setting. */
@Composable
private fun Mark(
    text: String,
    u: Dp,
    y: Float,
    right: Float,
    size: Float,
    alpha: Float = 1f,
) {
    val fontScale = LocalDensity.current.fontScale
    Box(modifier = Modifier.fillMaxWidth().padding(top = u * y, end = u * right)) {
        SnapText(
            text = text,
            modifier = Modifier.align(Alignment.TopEnd),
            color = Color.White.copy(alpha = alpha),
            fontSize = (u * size / 1.dp) / fontScale,
            fontWeight = 600,
            maxLines = 1,
        )
    }
}
