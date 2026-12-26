package com.snapspend.app.ui.screens.home

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.app.data.toReceiptData
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.totals.groupDays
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

/** The days on Home by week (D158). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class DayTimelineTest {
    private var openDate by mutableStateOf<String?>(null)
    private val places = mutableMapOf<String, Offset>()

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))

    private fun expense(
        store: String,
        date: String,
        total: Long,
        currency: String = "HUF",
    ) = StoredReceipt(
        ReceiptEntity(
            id = "$store $date",
            kind = "manual",
            store = store,
            date = date,
            time = null,
            printedTotal = total,
            computedTotal = total,
            cardLast4 = null,
            paymentMethod = null,
            imagePaths = null,
            photos = null,
            walletKey = null,
            walletDescriptor = null,
            walletNoReceipt = null,
            rawGeminiJson = null,
            note = null,
            category = null,
            transferFee = null,
            receivedAmount = null,
            receivedCurrency = null,
            validFrom = null,
            validUntil = null,
            currency = currency,
            createdAt = 1,
            updatedAt = 1,
            deletedAt = null,
        ),
        emptyList(),
        emptyList(),
    )

    private val expenses =
        listOf(
            expense("TEDi", "2026-12-23", 1200),
            expense("ElevenLabs", "2026-12-23", 1822),
            expense("SPAR", "2026-12-22", 4769),
            expense("A shop with a very long name that does not fit", "2026-12-21", 900),
            expense("TESCO-GLOBAL ZRT.", "2026-12-19", 1019),
            expense("Cafe", "2026-12-18", 1250, "EUR"),
            expense("SPAR", "2026-12-18", 5115),
            expense("Tesco", "2026-12-12", 500),
            expense("TESCO", "2026-12-12", 700),
            expense("Lidl", "2026-12-12", 700),
            expense("ALDI", "2026-12-12", 700),
            expense("Penny", "2026-12-12", 700),
            expense("Rossmann", "2026-12-12", 700),
            expense("Rent", "2026-12-12", 89822),
            expense("Tesco", "2026-12-11", 929),
        )

    @Test
    fun drawsTheWeeksAndOpensATappedDay() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        for (mode in listOf(ColorMode.DARK, ColorMode.LIGHT)) {
            openDate = null
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
            activity.setContent {
                SnapSpendTheme(mode) {
                    Box(Modifier.fillMaxSize().background(LocalSnapPalette.current.canvas).padding(20.dp)) {
                        DayTimeline(
                            days = groupDays(expenses) { it.toReceiptData() },
                            today = "2026-12-24",
                            monthTotal = 109_000,
                            openDate = openDate,
                            fresh = null,
                            copied = null,
                            onToggleDay = { openDate = if (openDate == it) null else it },
                            onOpenReceipt = {},
                            onCopyDay = {},
                            onDayLayout = { date, layout -> places[date] = layout.positionInWindow() },
                        )
                    }
                }
            }
            idle()
            val view = activity.window.decorView

            /** Drawing also reports the new places of the days. */
            fun save(name: String) {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val folder = System.getenv("CARD_SNAPSHOTS") ?: return
                File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            save("days-$mode")
            val below = places.getValue("2026-12-22").y
            val day = places.getValue("2026-12-23")
            val start = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, day.x + 200, day.y + 40, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            idle()
            assertEquals("2026-12-23", openDate)
            save("days-open-$mode")
            assertTrue(places.getValue("2026-12-22").y > below, "the open day pushes the next one down")
        }
    }
}
