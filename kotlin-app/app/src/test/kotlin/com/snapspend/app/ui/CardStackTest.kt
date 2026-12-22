package com.snapspend.app.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.snapspend.app.media.CardPhoto
import com.snapspend.app.ui.screens.balance.BalanceUiState
import com.snapspend.app.ui.screens.balance.CardStack
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.balance.BUILT_IN_CARDS
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.computeCardBalances
import com.snapspend.core.balance.moneyRecords
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.money.Currency
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Arranging the card stack (D137) with real touches. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w412dp-h720dp-xhdpi")
class CardStackTest {
    private val saved = mutableListOf<List<String>>()
    private val opened = mutableListOf<String>()
    private val holdFirst = mutableListOf<Boolean>()
    private var stackOpen by mutableStateOf(true)

    private fun idle(ms: Long = 1_500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun show(
        cards: List<BalanceCard>,
        arranging: Boolean,
        photos: Map<String, CardPhoto> = emptyMap(),
        entries: List<BalanceEntry> = emptyList(),
    ): View {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val state =
            BalanceUiState(
                cards =
                    if (entries.isEmpty()) {
                        cards.map { CardBalance(it, Currency.HUF, null, emptyMap(), it == cards.last()) }
                    } else {
                        computeCardBalances(entries, emptyList(), cards)
                    },
                entries = emptyList(),
                order = cards.map { it.id },
                removed = emptyList(),
                photos = photos,
                records = moneyRecords(entries, emptyList(), cards),
            )
        activity.setContent {
            SnapSpendTheme(ColorMode.LIGHT) {
                CardStack(
                    state = state,
                    open = stackOpen,
                    arranging = arranging,
                    onOpen = {},
                    onArrange = {},
                    onOpenCard = { opened += it },
                    onOrder = { saved += it },
                    onAddCard = {},
                    onBringBack = {},
                    onHoldFirst = { holdFirst += it },
                )
            }
        }
        idle()
        return activity.window.decorView
    }

    /** From and to in dp from the top. */
    private fun View.drag(
        from: Float,
        to: Float,
    ) {
        val density = resources.displayMetrics.density
        val start = SystemClock.uptimeMillis()

        fun send(
            action: Int,
            y: Float,
        ) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, width / 2f, y * density, 0)
            dispatchTouchEvent(event)
            event.recycle()
            idle(16)
        }
        send(MotionEvent.ACTION_DOWN, from)
        for (step in 1..20) send(MotionEvent.ACTION_MOVE, from + (to - from) * step / 20)
        if (saved.isEmpty()) snapshot("held")
        send(MotionEvent.ACTION_UP, to)
        idle()
    }

    private fun View.snapshot(name: String) {
        val folder = System.getenv("CARD_SNAPSHOTS") ?: return
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aCardIsDraggedDownAndUpWithoutHoldingItFirst() {
        val ids = BUILT_IN_CARDS.map { it.id }
        val view = show(BUILT_IN_CARDS, arranging = true)
        view.snapshot("start")
        view.drag(from = 60f, to = 700f)
        assertEquals(ids.drop(1) + ids.first(), saved.last(), "the back card is in front")
        view.snapshot("dropped")
        view.drag(from = 600f, to = 5f)
        assertEquals(ids, saved.last(), "and at the back again")
        assertTrue(opened.isEmpty(), "arranging opens no card")
    }

    @Test
    fun sevenCardsAreLinedUpOnOneScreen() {
        val cards = (1..3).map { BalanceCard("c$it", "Card $it", "#1D4ED8") } + BUILT_IN_CARDS
        val view = show(cards, arranging = true)
        view.snapshot("seven")
        view.drag(from = 30f, to = 700f)
        assertEquals(cards.drop(1).map { it.id } + "c1", saved.last())
    }

    @Test
    fun aPhotoCardShowsItsNameWhenLinedUp() {
        val cards = (1..3).map { BalanceCard("c$it", "Card $it", "#1D4ED8") } + BUILT_IN_CARDS

        fun plain() = Bitmap.createBitmap(516, 324, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(0, 90, 60)) }
        val view = show(cards, arranging = true, photos = mapOf("c1" to CardPhoto(plain().asImageBitmap(), bright = false)))
        view.snapshot("photo-name")
        val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(drawn))
        val density = view.resources.displayMetrics.density
        // The back card's strip, below the stack's padding: white letters on a plain green picture.
        val white =
            (0 until view.width).any { x ->
                ((20 * density).toInt() until (60 * density).toInt()).any { y -> drawn.getPixel(x, y) == Color.WHITE }
            }
        assertTrue(white, "the name is on the picture")
    }

    @Test
    fun theGreenWiseCardIsDrawnWithItsLogo() {
        val view = show(listOf(BalanceCard("c1", "Wise card", "#9FE870")), arranging = false)
        view.snapshot("wise-green")
        val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(drawn))
        val pixels = IntArray(view.width * view.height)
        drawn.getPixels(pixels, 0, view.width, 0, 0, view.width, view.height)
        assertTrue(pixels.count { it == Color.parseColor("#9FE870") } > pixels.size / 10, "the card is green")
        // The logo is on the right; a plain green card has its name on the left only.
        val logo =
            (0 until view.height / 2).any { y ->
                (view.width * 3 / 4 until view.width).any { x -> drawn.getPixel(x, y) == Color.parseColor("#163300") }
            }
        assertTrue(logo, "the Wise logo is on it")
    }

    @Test
    fun theClosedStackHasTheBalanceDetailsBelowIt() {
        stackOpen = false

        fun entry(
            card: String,
            amount: Long,
            hour: Long,
            kind: BalanceKind = BalanceKind.SET,
            note: String? = null,
        ) = BalanceEntry("$card$hour", kind, amount, note, 1_782_000_000_000 + hour * 3_600_000, null, card)
        val view =
            show(
                BUILT_IN_CARDS,
                arranging = false,
                entries =
                    listOf(
                        entry("erste", 78_000, 1),
                        entry("revolut", 3_867, 2),
                        entry("erste", 1_150_000, 30, BalanceKind.ADD, "Salary"),
                        entry("erste", 1_210_500, 50),
                    ),
            )
        view.snapshot("records")
        val texts = mutableListOf<String>()

        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { texts += it }
            node.children.forEach(::walk)
        }

        fun find(v: View): RootForTest? =
            v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        walk(find(view)!!.semanticsOwner.unmergedRootSemanticsNode)
        assertTrue("1,214,367.00 Ft" in texts, "the main balance: $texts")
        assertTrue(texts.any { "Salary" in it && "New balance 1,228,000.00 Ft" in it }, "money added: $texts")
        assertTrue(texts.any { "Was 1,228,000.00 Ft" in it }, "a corrected balance: $texts")
    }

    @Test
    fun theHintKnowsWhetherACardIsHeldFirst() {
        show(BUILT_IN_CARDS, arranging = true)
        assertEquals(false, holdFirst.last())
        val many = (1..12).map { BalanceCard("c$it", "Card $it", "#1D4ED8") }
        val view = show(many, arranging = true)
        assertEquals(true, holdFirst.last(), "twelve cards don't fit one screen")
        view.drag(from = 30f, to = 400f)
        assertTrue(saved.isEmpty(), "a plain drag scrolls")
    }

    @Test
    fun aCardPickedUpWhileTheStackOpensStillGoesToTheFront() {
        stackOpen = false
        val view = show(BUILT_IN_CARDS, arranging = true)
        stackOpen = true
        idle(48)
        view.drag(from = 20f, to = 700f)
        assertEquals(BUILT_IN_CARDS.drop(1).map { it.id } + BUILT_IN_CARDS.first().id, saved.last())
    }

    @Test
    fun inTheOpenStackAPlainDragMovesNothing() {
        show(BUILT_IN_CARDS, arranging = false).drag(from = 60f, to = 400f)
        assertTrue(saved.isEmpty())
    }
}
