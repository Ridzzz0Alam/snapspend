package com.snapspend.app.dailytotal

import android.app.NotificationChannel
import android.app.NotificationManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** D126, D127: the daily total's sound must survive builds and the old app's channel. */
@RunWith(RobolectricTestRunner::class)
class DailyTotalSoundTest {
    private val context = RuntimeEnvironment.getApplication()
    private val nm = context.getSystemService(NotificationManager::class.java)

    @Test
    fun soundUriNamesTheRawFileNotItsNumber() {
        val uri = DailyTotalNotifier.soundUri(context)
        assertEquals("android.resource://${context.packageName}/raw/snapspend_cash_coins", uri.toString())
        assertNotEquals(0, context.resources.getIdentifier("snapspend_cash_coins", "raw", context.packageName))
    }

    @Test
    fun oldAppChannelsAreReplacedByOneWithTheNamedSound() {
        DailyTotalNotifier.OLD_CHANNEL_IDS.forEach {
            nm.createNotificationChannel(NotificationChannel(it, "Daily total", NotificationManager.IMPORTANCE_DEFAULT))
        }
        DailyTotalNotifier.ensureChannel(context)
        DailyTotalNotifier.OLD_CHANNEL_IDS.forEach { assertNull(nm.getNotificationChannel(it)) }
        val channel = assertNotNull(nm.getNotificationChannel(DailyTotalNotifier.CHANNEL_ID))
        assertEquals(DailyTotalNotifier.soundUri(context), channel.sound)
    }
}
