package com.snapspend.app.ui.screens.balance

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Haptics
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.moveCard
import com.snapspend.core.balance.rotateCards
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The cards as in Google Wallet (D130, D131): closed at first, with only the edges of the cards
 * behind the front one. A tap or "Show all" opens the stack; then a tap opens a card. "Rotate"
 * sends the front card to the back, and holding a card in the open stack moves it (D133).
 */
@Composable
fun BalanceScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenCard: (String) -> Unit,
    onAddCard: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: BalanceViewModel = appViewModel { BalanceViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state
    // Saved, so the stack is still open after coming back from a card.
    var open by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = open) { open = false }
    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = "Cards", onBack = { if (open) open = false else onBack() })
        if (current == null) {
            Loading()
        } else {
            CardStack(
                state = current,
                open = open,
                onOpen = { open = true },
                onOpenCard = onOpenCard,
                onOrder = vm::saveOrder,
                onAddCard = onAddCard,
                onBringBack = { vm.setRemoved(it, false) },
            )
        }
    }
}

@Composable
private fun CardStack(
    state: BalanceUiState,
    open: Boolean,
    onOpen: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOrder: (List<String>) -> Unit,
    onAddCard: () -> Unit,
    onBringBack: (BalanceCard) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val opened by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "stack",
    )
    // Changed here first, so the cards move at once; the saved order then says the same.
    var order by remember { mutableStateOf(state.order) }
    var saved by remember { mutableStateOf(state.order) }
    var held by remember { mutableStateOf<String?>(null) }
    var heldBy by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    var leaving by remember { mutableStateOf<String?>(null) }
    val aside = remember { Animatable(0f) }
    if (saved != state.order) {
        saved = state.order
        // A save that arrives while a card is held doesn't move it; dropping it saves the new order.
        if (held == null || order.toSet() != saved.toSet()) order = saved
    }

    fun rotate() {
        if (leaving != null) return
        leaving = order.last()
        Haptics.tap()
        scope.launch {
            try {
                // Out to the side, then back in behind the others.
                aside.animateTo(1f, tween(ROTATE_OUT_MS))
                order = rotateCards(order)
                onOrder(order)
                aside.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
            } finally {
                leaving = null
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val u = (maxWidth - STACK_PADDING * 2) / CARD_WIDTH
        val covered = order.size - 1
        // As in the picture, or a little tighter when that lets the whole stack fit the screen.
        val room = (maxHeight - STACK_PADDING * 2 - u * CARD_HEIGHT) / covered.coerceAtLeast(1)
        val openStrip = room.coerceIn(u * MIN_STRIP, u * CARD_STRIP)
        val strip = lerp(u * CLOSED_STRIP, openStrip, opened)
        val stripPx = with(LocalDensity.current) { strip.toPx() }
        val openStripPx = with(LocalDensity.current) { openStrip.toPx() }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(STACK_PADDING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(strip * covered + u * CARD_HEIGHT)) {
                order.forEachIndexed { index, card ->
                    key(card) {
                        val balance = state.cards.first { it.card.id == card }
                        val isHeld = held == card
                        val place by animateFloatAsState(
                            targetValue = index.toFloat(),
                            // A held card follows the finger, so its own place must not lag behind.
                            animationSpec =
                                if (isHeld) snap() else spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                            label = "place",
                        )
                        val tap = { if (open) onOpenCard(card) else onOpen() }
                        val label = "${balance.card.title}, ${balanceText(balance)}. ${if (open) "Open" else "Show all cards"}"
                        CardFace(
                            balance = balance,
                            photo = state.photos[card],
                            visible = if (index < covered) openStrip else null,
                            modifier =
                                Modifier
                                    .zIndex(if (isHeld) 1f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isHeld) index * stripPx + heldBy else place * stripPx
                                        if (leaving == card) translationX = aside.value * size.width * 1.1f
                                        // Closed, the cards further back are a little narrower.
                                        val narrower = 1f - (covered - place) * CLOSED_NARROWER * (1f - opened)
                                        scaleX = if (isHeld) HELD_SCALE else narrower
                                        scaleY = if (isHeld) HELD_SCALE else 1f
                                    }.clip(RoundedCornerShape(u * 26f))
                                    .clickable(role = Role.Button, onClick = tap)
                                    .pointerInput(open, openStripPx) {
                                        if (!open) return@pointerInput
                                        var dragging = false

                                        fun drop() {
                                            dragging = false
                                            onOrder(order)
                                            settling =
                                                scope.launch {
                                                    animate(heldBy, 0f) { value, _ -> heldBy = value }
                                                    held = null
                                                }
                                        }
                                        try {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    dragging = true
                                                    settling?.cancel()
                                                    heldBy = 0f
                                                    held = card
                                                    Haptics.tap()
                                                },
                                                onDragEnd = { drop() },
                                                onDragCancel = { drop() },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    val at = order.indexOf(card)
                                                    val top =
                                                        (at * openStripPx + heldBy + amount.y).coerceIn(
                                                            0f,
                                                            order.lastIndex * openStripPx,
                                                        )
                                                    val to = Math.round(top / openStripPx)
                                                    if (to != at) {
                                                        order = moveCard(order, card, to)
                                                        Haptics.tap()
                                                    }
                                                    heldBy = top - to * openStripPx
                                                },
                                            )
                                        } finally {
                                            // Closing the stack ends the gesture without a drop.
                                            if (dragging) drop()
                                        }
                                    }.clearAndSetSemantics {
                                        role = Role.Button
                                        contentDescription = label
                                        onClick {
                                            tap()
                                            true
                                        }
                                    },
                        )
                    }
                }
            }
            if (!open) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SnapButton(
                        label = "Rotate",
                        kind = ButtonKind.SECONDARY,
                        disabled = covered == 0,
                        onClick = { rotate() },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Show all",
                        kind = ButtonKind.SECONDARY,
                        onClick = onOpen,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                SnapText(
                    text = "To make your own order, show all cards, then hold one and drag it.",
                    color = LocalSnapPalette.current.muted,
                    fontSize = 13f,
                    lineHeight = 19f,
                )
                SnapButton(
                    label = "Add card",
                    onClick = onAddCard,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.removed.isNotEmpty()) {
                    SettingsGroup(title = "Removed cards", footer = "Tap a card to bring it back.") {
                        state.removed.forEachIndexed { index, card ->
                            if (index > 0) SettingsDivider()
                            SettingsRow(
                                icon = "credit_card",
                                title = card.title,
                                chevron = false,
                                onPress = { onBringBack(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** How much of each card shows behind the front one while the stack is closed: no logos yet. */
private const val CLOSED_STRIP = 18f
private const val CLOSED_NARROWER = 0.035f

private const val ROTATE_OUT_MS = 220
private const val HELD_SCALE = 1.03f

private val STACK_PADDING = 16.dp

/** The least of a covered card that still has room for its logo and balance. */
private const val MIN_STRIP = 180f
