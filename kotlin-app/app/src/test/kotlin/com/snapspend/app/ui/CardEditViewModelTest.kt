package com.snapspend.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import com.snapspend.app.AppContainer
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.media.CARD_PHOTO_HEIGHT
import com.snapspend.app.media.CARD_PHOTO_WIDTH
import com.snapspend.app.media.CardPhotoDraft
import com.snapspend.app.ui.screens.balance.CardEditViewModel
import com.snapspend.core.money.Currency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Saving a card with a photo (D146). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class CardEditViewModelTest {
    private val container = AppContainer(RuntimeEnvironment.getApplication())

    @After
    fun tearDown() = container.database.close()

    private fun waitFor(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(done(), "not done in time")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun leavingTheScreenWhileSavingKeepsThePhoto() {
        val vm = CardEditViewModel(container, null)
        val store = ViewModelStore().apply { put("card", vm) }
        val teal = Bitmap.createBitmap(CARD_PHOTO_WIDTH, CARD_PHOTO_HEIGHT, Bitmap.Config.ARGB_8888)
        teal.eraseColor(Color.rgb(0, 183, 183))
        vm.draft = CardPhotoDraft(teal, emptyList(), "1111", true)
        var color: String? = null
        vm.useDraft { color = it }
        waitFor { vm.draft == null }
        assertEquals("#00B7B7", color)

        vm.save("OTP", color, "1111", null, null, firstBalance = 5_000, currency = Currency.HUF)
        store.clear()
        // Saving ends on the main thread, so the test looks from another one and never blocks this.
        val kept = CoroutineScope(Dispatchers.IO).async { container.cardPhotos.photos.first { it.isNotEmpty() } }
        waitFor { kept.isCompleted }
        val balances = CoroutineScope(Dispatchers.IO).async { getCardBalances(container.database) }
        waitFor { balances.isCompleted }
        val card = balances.getCompleted().first { it.card.title == "OTP" }
        assertEquals(5_000L, card.summary?.balance)
        assertEquals(setOf(card.card.id), kept.getCompleted().keys)
    }
}
