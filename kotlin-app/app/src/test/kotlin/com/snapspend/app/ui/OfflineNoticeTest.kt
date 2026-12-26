package com.snapspend.app.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.snapspend.app.network.OfflineReason
import com.snapspend.app.ui.components.BanknoteBackdrop
import com.snapspend.app.ui.components.BellButton
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.ButtonSize
import com.snapspend.app.ui.components.GhostButton
import com.snapspend.app.ui.components.NotificationSummaryCard
import com.snapspend.app.ui.components.NotificationTicket
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.TopNotice
import com.snapspend.app.ui.screens.offline.OfflineContent
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.misc.AppNotification
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.misc.NotificationKind
import com.snapspend.core.misc.StoreLogo
import com.snapspend.core.misc.notificationSummary
import com.snapspend.core.misc.storeVisual
import com.snapspend.core.wallet.MatchableExpense
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The cards at the top (D149, D150), the offline page and the button sizes (D151). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineNoticeTest {
    private var visible by mutableStateOf(true)
    private var opened = 0

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))

    private fun show(
        name: String,
        mode: ColorMode,
        content: @Composable () -> Unit,
    ): View {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { SnapSpendTheme(mode) { content() } }
        idle()
        val view = activity.window.decorView
        System.getenv("CARD_SNAPSHOTS")?.let { folder ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return view
    }

    /** In dp from the right and the top. */
    private fun View.tap(
        right: Float,
        top: Float,
    ) {
        val density = resources.displayMetrics.density
        val start = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, width - right * density, top * density, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
        idle()
    }

    @Composable
    private fun Notices() {
        Column {
            TopNotice(
                visible = visible,
                icon = "wifi_off",
                title = "You're offline",
                text = "Reading receipts and sync need internet. Tap for help.",
                onClick = { opened++ },
                onClose = { visible = false },
            )
            TopNotice(
                visible = true,
                icon = "receipt_long",
                title = "Receipt missing",
                text = "TEDi, 650.00 Ft",
                onClick = {},
                onClose = {},
                store = "TEDi",
            )
        }
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun opensWithATapAndClosesWithTheCross() {
        val view = show("notices-dark", ColorMode.DARK) { Notices() }
        view.tap(right = 200f, top = 600f)
        assertEquals(0, opened, "a tap beside the card is not for the card")
        view.tap(right = 200f, top = 50f)
        assertEquals(1, opened)
        assertTrue(visible)
        // 16 beside the card, 6 inside it, then the button, 40 wide.
        view.tap(right = 16f + 6f + 20f, top = 50f)
        assertFalse(visible)
        assertEquals(1, opened)
    }

    @Test
    @Config(application = Application::class, qualifiers = "w320dp-h640dp-xhdpi")
    fun fitsANarrowScreen() {
        show("notices-narrow", ColorMode.LIGHT) { Notices() }
        assertTrue(visible)
    }

    /** The balance card's lines (D157), to look at in the snapshots. */
    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun drawsTheBanknoteLines() {
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            show("banknote-$mode", mode) {
                val c = LocalSnapPalette.current
                Box(Modifier.background(c.canvas).padding(20.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(186.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(c.card),
                    ) {
                        BanknoteBackdrop(Modifier.matchParentSize())
                        SnapText("123,456.00 Ft", Modifier.padding(20.dp), color = c.text, fontSize = 34f, fontWeight = 700)
                    }
                }
            }
        }
    }

    /** The page behind the bell (D162). */
    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun drawsTheNotificationTickets() {
        val tedi = MatchableExpense("1", "TEDi", "2026-12-23", "13:37", 650)
        val coffee = MatchableExpense("2", "Nyx*aloisdallmayrautomat", "2026-12-07", "14:10", 310)
        val spar = MatchableExpense("3", "SPAR", "2026-12-25", "18:02", 4769)
        val tesco = MatchableExpense("5", "TESCO", "2026-12-26", null, 1019)
        val list =
            listOf(
                AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:1", tedi),
                AppNotification(NotificationKind.NEEDS_RECEIPT, "needs:2", coffee),
                AppNotification(NotificationKind.DUPLICATE, "duplicate:3", spar, listOf(spar.copy(id = "4", store = "INTERSPAR"))),
                AppNotification(NotificationKind.DUPLICATE, "duplicate:5", tesco, listOf(tesco.copy(id = "6"), tesco.copy(id = "7"))),
            )
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            val done = mutableListOf<String>()
            val view =
                show("tickets-$mode", mode) {
                    Column(Modifier.background(LocalSnapPalette.current.canvas).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        NotificationSummaryCard(notificationSummary(list)!!)
                        for (n in list) {
                            NotificationTicket(
                                notification = n,
                                today = "2026-12-26",
                                onOpen = { done += "open ${n.key}" },
                                onScan = { done += "scan ${n.key}" },
                                onNoReceipt = { done += "none ${n.key}" },
                                onMerge = { done += "merge $it" },
                                onKeepBoth = { done += "keep ${n.key}" },
                            )
                        }
                    }
                }
            // The first ticket is about 145 to 280 dp from the top.
            view.tap(right = 200f, top = 170f)
            view.tap(right = 100f, top = 242f)
            view.tap(right = 300f, top = 242f)
            assertEquals(listOf("open needs:1", "scan needs:1", "none needs:1"), done)
        }
    }

    /** The header of Home (D161), without and with something behind the bell. */
    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun drawsTheBellWithItsNumber() {
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            val view =
                show("bell-$mode", mode) {
                    Column(Modifier.background(LocalSnapPalette.current.card)) {
                        for (count in listOf(2, 0, 1, 12)) {
                            TopBar(
                                title = "Overview",
                                right = {
                                    GhostButton(icon = "tune", accessibilityLabel = "Filter", badge = count, onClick = {})
                                    BellButton(count = count, onClick = { opened += count })
                                    GhostButton(icon = "sync", accessibilityLabel = "Sync", dot = LocalSnapPalette.current.ok, onClick = {})
                                },
                            )
                        }
                    }
                }
            opened = 0
            view.tap(right = 100f, top = 32f)
            assertEquals(2, opened)
        }
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun theBellSwingsOnceWhenTheNumberGoesUp() {
        var count by mutableStateOf(1)
        val view = show("bell-swing", ColorMode.DARK) { BellButton(count = count, onClick = {}) }

        fun picture(after: Long): Bitmap {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(after))
            return Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        val still = picture(2_000)
        assertTrue(still.sameAs(picture(1_000)), "it rings once")
        // Frame by frame; otherwise the whole swing passes before the next picture.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
        count = 2
        // Looks at the bell itself, left of the number.
        val moving = (1..8).map { picture(150) }.map { Bitmap.createBitmap(it, 0, 0, 62, 80) }
        val bell = Bitmap.createBitmap(still, 0, 0, 62, 80)
        assertTrue(moving.any { !it.sameAs(bell) }, "a higher number rings")
        assertTrue(Bitmap.createBitmap(picture(1_000), 0, 0, 62, 80).sameAs(bell), "it comes to rest")
        count = 1
        assertTrue((1..8).map { picture(150) }.all { Bitmap.createBitmap(it, 0, 0, 62, 80).sameAs(bell) }, "a lower number does not")
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun drawsTheOfflinePage() {
        show("page-dark", ColorMode.DARK) { OfflineContent(OfflineReason.NO_CONNECTION, {}, {}, {}, animate = false) }
        show("page-light", ColorMode.LIGHT) { OfflineContent(OfflineReason.AIRPLANE_MODE, {}, {}, {}, animate = false) }
        show("page-online", ColorMode.DARK) { OfflineContent(null, {}, {}, {}, animate = false) }
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun aStretchedButtonStaysMediumInTheMiddle() {
        val view =
            show("buttons", ColorMode.DARK) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SnapButton(label = "Save", onClick = { opened++ }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SnapButton(label = "Add money", onClick = {}, modifier = Modifier.weight(1f))
                        SnapButton(label = "Set balance", onClick = {}, kind = ButtonKind.SECONDARY, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SnapButton(label = "Scan receipt", onClick = {}, size = ButtonSize.SMALL, modifier = Modifier.weight(1f))
                        SnapButton(label = "Delete", onClick = {}, kind = ButtonKind.DANGER)
                    }
                }
            }
        // 280 wide on a 411 wide screen, so 65 stay free on each side.
        view.tap(right = 20f, top = 20f)
        assertEquals(0, opened, "beside the button")
        view.tap(right = 411f / 2, top = 20f)
        assertEquals(1, opened)
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
    fun drawsEveryStoreLogo() {
        val stores =
            listOf("Tesco", "Lidl", "Aldi", "SPAR", "TEDi", "Telekomfelt", "Yettel", "Eleven Labs") +
                listOf("Google API", "Google Play", "Google", "Auchan", "dm", "Penny", "Rossmann", "Kashmiri Bazar") +
                listOf("Mcd Debrecen", "Nyx*aloisdallmayrautomat", "Kohinoor Bazár Kft.", "Városligeti Műjégpálya") +
                listOf("MIDO & ADAM KFT.", "Market Point Supermarket", "Jójó Market", "MÁV", "Smplpay*crown")
        assertEquals(StoreLogo.entries.toSet(), stores.mapNotNull { storeVisual(it).logo }.toSet())
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            show("logos-$mode", mode) {
                Column(Modifier.background(LocalSnapPalette.current.card)) {
                    for (row in stores.chunked(8)) Row { row.forEach { StoreAvatar(store = it, size = 40) } }
                    Row { stores.forEach { StoreAvatar(store = it, size = 24) } }
                }
            }
        }
    }
}
