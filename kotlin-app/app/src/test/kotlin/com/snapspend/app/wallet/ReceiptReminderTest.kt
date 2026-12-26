package com.snapspend.app.wallet

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import com.snapspend.app.createTestDb
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.importWalletPayment
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.data.setWalletNoReceipt
import com.snapspend.core.wallet.RawWalletNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The Android notification for a payment without a receipt (D153). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ReceiptReminderTest {
    private lateinit var db: SnapSpendDatabase
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val paid = 1_798_290_000_000L
    private val minute = 60_000L

    @Before
    fun open() {
        db = createTestDb()
    }

    @After
    fun close() = db.close()

    private fun payment(
        key: String = "wallet|1",
        text: String = "HUF 650.00 with VISA ••8061",
    ) = RawWalletNotification(key = key, `when` = paid, postTime = paid, title = "TEDi 1234", text = text)

    private fun due(
        now: Long,
        vararg saved: RawWalletNotification,
    ): List<WalletExpense> =
        runBlocking {
            ReceiptReminder.takeDue(context, db, emptySet(), now) { saved.forEach { importWalletPayment(db, it) } }
        }

    @Test
    fun `reminds once, ten minutes after the payment`() {
        ReceiptReminder.onWalletNotification(context, payment(), paid)
        assertNotNull(shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm)
        assertEquals(emptyList(), due(paid + 5 * minute, payment()))
        assertEquals(listOf(650L), due(paid + 10 * minute, payment()).map { it.total })
        assertEquals(emptyList(), due(paid + 20 * minute))
        // The listener sees the same Wallet notification again when it reconnects.
        ReceiptReminder.onWalletNotification(context, payment(), paid + 30 * minute)
        assertEquals(emptyMap(), ReceiptReminder.pending(context))
    }

    @Test
    fun `tries again when the import failed`() {
        ReceiptReminder.onWalletNotification(context, payment(), paid)
        assertEquals(emptyList(), due(paid + 10 * minute))
        assertEquals(setOf("wallet|1"), ReceiptReminder.pending(context).keys)
        // Not again at once, or the alarm would go round and round.
        assertEquals(emptyList(), due(paid + 11 * minute, payment()))
        assertEquals(listOf(650L), due(paid + 20 * minute, payment()).map { it.total })
        assertEquals(emptyMap(), ReceiptReminder.pending(context))
    }

    @Test
    fun `gives up on a payment that never arrives`() {
        ReceiptReminder.onWalletNotification(context, payment(), paid)
        due(paid + 13 * 60 * minute)
        assertEquals(emptyMap(), ReceiptReminder.pending(context))
    }

    @Test
    fun `no reminder once the payment is marked`() {
        ReceiptReminder.onWalletNotification(context, payment(), paid)
        importWalletPayment(db, payment())
        setWalletNoReceipt(db, listNeedsReceipt(db).single().id, true)
        assertEquals(emptyList(), due(paid + 10 * minute))
    }

    @Test
    fun `refunds, other notifications and old payments are left alone`() {
        ReceiptReminder.onWalletNotification(context, payment(text = "Refund of HUF 650.00"), paid)
        ReceiptReminder.onWalletNotification(context, payment(text = "Your card was added"), paid)
        ReceiptReminder.onWalletNotification(context, payment(), paid + 24 * 60 * minute)
        ReceiptReminder.setEnabled(context, false)
        ReceiptReminder.onWalletNotification(context, payment(), paid)
        assertEquals(emptyMap(), ReceiptReminder.pending(context))
    }

    @Test
    fun `the notification goes away when the payment is handled in the app`() {
        importWalletPayment(db, payment())
        val waiting = listNeedsReceipt(db).single()
        ReceiptReminderNotifier.post(context, waiting)
        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = manager.activeNotifications.single()
        assertEquals("650 Ft at ${waiting.store}", shown.notification.extras.getString("android.title"))
        assertEquals(
            "No receipt",
            shown.notification.actions
                .single()
                .title,
        )
        ReceiptReminderNotifier.cancelHandled(context, db)
        assertEquals(1, manager.activeNotifications.size)
        setWalletNoReceipt(db, waiting.id, true)
        ReceiptReminderNotifier.cancelHandled(context, db)
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
