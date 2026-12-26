package com.snapspend.app.network

import android.net.NetworkCapabilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the offline notice appears (D149). */
@RunWith(RobolectricTestRunner::class)
class NetworkMonitorTest {
    @Test
    fun `a short gap is not offline`() =
        runBlocking {
            val seen =
                flow {
                    emit(true)
                    delay(20)
                    emit(false)
                    delay(20)
                    emit(true)
                }.steady(2_000).toList()
            assertEquals(listOf(true), seen)
        }

    @Test
    fun `a longer gap is offline, and coming back counts at once`() =
        runBlocking {
            val seen =
                flow {
                    emit(true)
                    delay(20)
                    emit(false)
                    delay(500)
                    emit(true)
                }.steady(50).toList()
            assertEquals(listOf(true, false, true), seen)
        }

    @Test
    fun `wifi without internet is offline`() {
        assertFalse(hasInternet(null))
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(capabilities).removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertFalse(hasInternet(capabilities))
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertTrue(hasInternet(capabilities))
    }

    @Test
    fun `back online is told once, and a closed notice can come back`() {
        val monitor = NetworkMonitor(RuntimeEnvironment.getApplication())
        assertFalse(monitor.cameBack(true))
        assertFalse(monitor.cameBack(false))
        monitor.noticeClosed.value = true
        assertFalse(monitor.cameBack(false))
        assertTrue(monitor.noticeClosed.value)
        assertTrue(monitor.cameBack(true))
        assertFalse(monitor.noticeClosed.value)
        assertFalse(monitor.cameBack(true))
    }

    @Test
    fun `says why the phone is offline`() {
        assertEquals(OfflineReason.NO_CONNECTION, offlineReason(wifi = false, airplane = false))
        assertEquals(OfflineReason.AIRPLANE_MODE, offlineReason(wifi = false, airplane = true))
        assertEquals(OfflineReason.WIFI_WITHOUT_INTERNET, offlineReason(wifi = true, airplane = true))
    }
}
