package com.snapspend.app.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.encodeStringList
import com.snapspend.app.data.parseStringList
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.core.misc.rememberShown

@Composable
fun rememberShownKeys(container: AppContainer): List<String> {
    val raw by container.preferences
        .stringFlow(PrefKeys.NOTIFICATIONS_SHOWN)
        .collectAsStateWithLifecycle(initialValue = null)
    return parseStringList(raw)
}

suspend fun markShownNotifications(
    prefs: AppPreferences,
    keys: List<String>,
) {
    if (keys.isEmpty()) return
    val previous = parseStringList(prefs.getString(PrefKeys.NOTIFICATIONS_SHOWN))
    val next = rememberShown(previous, keys)
    prefs.setString(PrefKeys.NOTIFICATIONS_SHOWN, encodeStringList(next))
}
