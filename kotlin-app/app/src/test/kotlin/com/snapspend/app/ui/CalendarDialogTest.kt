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
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.DialogHost
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.totals.CalendarAmount
import com.snapspend.core.totals.monthGrid
import org.junit.After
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
import kotlin.test.assertNull

/** Home's calendar with amounts (D138) on screens that are low or narrow. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CalendarDialogTest {
    private val asked = mutableListOf<String>()

    private var screen: ComponentActivity? = null

    /** The dialogs are shared by the whole app, so a screen left open would show the next test's too. */
    @After
    fun closeScreen() {
        Dialogs.current.value?.let { Dialogs.close(it.id) }
        screen?.setContent {}
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_000))

    private fun show(name: String): View {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        screen = activity
        activity.setContent { SnapSpendTheme(ColorMode.LIGHT) { DialogHost() } }
        Dialogs.openDatePicker(
            DatePickerOptions(
                value = "2026-12-10",
                title = "Go to a day",
                dayAmounts = { month ->
                    asked += month
                    monthGrid(month).flatten().associate { it.iso to CalendarAmount("5,244 Ft", "5,244 Ft") }
                },
                onPick = {},
            ),
        )
        idle()
        val view = activity.window.decorView
        System.getenv("CARD_SNAPSHOTS")?.let { folder ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return view
    }

    /** In dp from the right and the bottom. */
    private fun View.tapFromCorner(
        right: Float,
        bottom: Float,
    ) {
        val density = resources.displayMetrics.density
        val start = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event =
                MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, width - right * density, height - bottom * density, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
        idle()
    }

    @Test
    @Config(application = Application::class, qualifiers = "w800dp-h360dp-land-xhdpi")
    fun cancelCanBeTappedInLandscape() {
        val view = show("calendar-landscape")
        assertEquals(listOf("2026-12"), asked)
        // The dialog is at most 420 wide, in the middle, and ends 24 above the edge.
        view.tapFromCorner(right = 190f + 55f, bottom = 24f + 20f + 20f)
        assertNull(Dialogs.current.value, "Cancel closes it")
    }

    @Test
    @Config(application = Application::class, qualifiers = "w320dp-h640dp-xhdpi")
    fun opensOnANarrowScreen() {
        show("calendar-narrow")
        assertEquals(listOf("2026-12"), asked)
    }
}
