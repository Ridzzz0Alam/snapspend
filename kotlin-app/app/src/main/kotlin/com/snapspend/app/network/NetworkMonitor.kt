package com.snapspend.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/** Short gaps (Wi-Fi to mobile data, a phone waking up) don't count as offline. */
private const val OFFLINE_AFTER_MS = 3_000L

/** Turning the phone leaves the screen for a moment; the connection stays watched meanwhile. */
private const val KEEP_WATCHING_MS = 5_000L

/**
 * Whether the phone can reach the internet (D149). Kept outside the screens, so turning the phone
 * neither shows a closed notice again nor forgets that it was offline.
 */
class NetworkMonitor(
    context: Context,
) {
    val online: StateFlow<Boolean> =
        onlineFlow(context.applicationContext)
            .steady(OFFLINE_AFTER_MS)
            .stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.WhileSubscribed(KEEP_WATCHING_MS),
                onlineNow(context),
            )

    /** The owner closed the notice; it comes back the next time the phone goes offline. */
    val noticeClosed = MutableStateFlow(false)

    private var wasOffline = false

    /** Call when [online] changes; true when the phone has just come back online. */
    fun cameBack(online: Boolean): Boolean {
        val back = online && wasOffline
        wasOffline = !online
        if (online) noticeClosed.value = false
        return back
    }
}

/** Coming online counts at once, going offline only after [offlineAfterMs] without a connection. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.steady(offlineAfterMs: Long): Flow<Boolean> =
    distinctUntilChanged()
        .transformLatest { online ->
            if (!online) delay(offlineAfterMs)
            emit(online)
        }.distinctUntilChanged()

/** Validated means Android itself reached the internet, so Wi-Fi without internet is offline too. */
internal fun hasInternet(capabilities: NetworkCapabilities?): Boolean =
    capabilities != null &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

private fun onlineNow(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    return hasInternet(manager.getNetworkCapabilities(manager.activeNetwork))
}

private fun onlineFlow(context: Context): Flow<Boolean> =
    callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    trySend(hasInternet(networkCapabilities))
                }

                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
        // Without any network the callback stays silent, so the first value is asked for.
        trySend(onlineNow(context))
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }

enum class OfflineReason {
    AIRPLANE_MODE,
    WIFI_WITHOUT_INTERNET,
    NO_CONNECTION,
}

/** Why the phone is offline, as far as Android can tell. Only meaningful while it is. */
fun offlineReason(context: Context): OfflineReason {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val wifi = manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    return offlineReason(wifi, airplane)
}

/** Wi-Fi can be on in airplane mode, and then the Wi-Fi is what is wrong. */
internal fun offlineReason(
    wifi: Boolean,
    airplane: Boolean,
): OfflineReason =
    when {
        wifi -> OfflineReason.WIFI_WITHOUT_INTERNET
        airplane -> OfflineReason.AIRPLANE_MODE
        else -> OfflineReason.NO_CONNECTION
    }
