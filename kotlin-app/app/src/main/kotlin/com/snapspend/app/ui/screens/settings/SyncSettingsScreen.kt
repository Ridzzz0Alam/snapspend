package com.snapspend.app.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.sync.SyncState
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.HeroBackdrop
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.kitGradient
import com.snapspend.app.ui.components.rememberNow
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.sync.SignedInDevice
import com.snapspend.core.sync.formatLastSynced
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private fun shortDate(iso: String?): String {
    if (iso == null) return "never"
    val d =
        try {
            Instant.parse(iso).atZone(ZoneId.systemDefault())
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
            } catch (_: Exception) {
                return iso
            }
        }

    fun pad(n: Int) = n.toString().padStart(2, '0')
    return "${pad(d.dayOfMonth)}/${pad(d.monthValue)} ${pad(d.hour)}:${pad(d.minute)}"
}

@Composable
fun SyncSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sync by container.syncService.state.collectAsStateWithLifecycle(initialValue = SyncState())
    val now = rememberNow()
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<SignedInDevice>?>(null) }

    fun refreshDevices() {
        if (!container.syncService.state.value.signedIn) {
            devices = null
            return
        }
        scope.launch {
            devices =
                try {
                    withContext(Dispatchers.IO) { container.syncService.listDevices() }
                } catch (_: Exception) {
                    null
                }
        }
    }

    LifecycleResumeEffect(sync.signedIn) {
        refreshDevices()
        onPauseOrDispose { }
    }

    fun onSignIn() {
        val activity = context.findActivity()
        if (activity == null) {
            message = "Sign-in needs the Snap Spend app."
            return
        }
        busy = "signin"
        message = null
        scope.launch {
            val error = container.syncService.signIn(activity)
            busy = null
            if (error != null) message = error
            refreshDevices()
        }
    }

    fun onSignOut() {
        Dialogs.showAlert(
            title = "Sign out this phone?",
            message =
                "It stops syncing. Everything already on this phone stays here; sign in again any time to catch up.",
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Sign out", AlertButtonStyle.DESTRUCTIVE) {
                        scope.launch {
                            busy = "signout"
                            container.syncService.signOut()
                            busy = null
                        }
                    },
                ),
        )
    }

    fun onRevoke(d: SignedInDevice) {
        Dialogs.showAlert(
            title = "Sign out ${d.device}?",
            message = "That phone stops syncing until it signs in again. Its data stays on it.",
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Sign out", AlertButtonStyle.DESTRUCTIVE) {
                        scope.launch {
                            try {
                                container.syncService.revokeDevice(d.id)
                                refreshDevices()
                            } catch (e: Exception) {
                                message = e.message
                            }
                        }
                    },
                ),
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Sync", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
                    .padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (!sync.signedIn) {
                SettingsGroup(
                    title = "Sync between phones",
                    footer =
                        "Sign in with the same Google account on both phones. Expenses, items, receipt photos, " +
                            "categories and store names then stay the same on both.",
                ) {
                    SettingsRow(
                        icon = "login",
                        title = "Sign in with Google",
                        subtitle = "Only the owner's account is allowed",
                        chevron = false,
                        busy = busy == "signin",
                        onPress = ::onSignIn,
                    )
                }
                val error = message ?: sync.lastError
                if (error != null) Banner(tone = BannerTone.ERROR, text = error)
            } else {
                val status = if (sync.running) "Syncing…" else formatLastSynced(sync.lastSyncedAt, now)
                val shape = RoundedCornerShape(20.dp)
                val borderColor = c.heroBorder
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .kitGradient(c.heroGradient, shape)
                            .then(
                                if (borderColor != null) {
                                    Modifier.border(1.25.dp, borderColor, shape)
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    HeroBackdrop(modifier = Modifier.matchParentSize())
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SnapText(
                            text = "Cloud sync",
                            color = c.heroSub,
                            fontSize = 12f,
                            fontWeight = 600,
                        )
                        SnapText(
                            text = sync.email ?: "Signed in",
                            color = c.heroAccent,
                            fontSize = 18f,
                            fontWeight = 700,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            modifier =
                                Modifier
                                    .padding(top = 8.dp)
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(c.heroDivider),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SnapText(
                                text = sync.device ?: "This phone",
                                color = c.heroFg,
                                fontSize = 12f,
                            )
                            SnapText(
                                text = status,
                                color = c.heroSub,
                                fontSize = 12f,
                            )
                        }
                    }
                }
                SettingsGroup(
                    title = "Status",
                    footer =
                        "Syncs on its own when the app opens, a few seconds after changes, and every 30 seconds " +
                            "while open.",
                ) {
                    SettingsRow(
                        icon = "sync",
                        title = "Sync now",
                        subtitle = status,
                        subtitleTone = if (sync.lastError != null) "warn" else "ok",
                        chevron = false,
                        busy = sync.running,
                        onPress = {
                            scope.launch {
                                container.syncService.syncNow().await()
                                refreshDevices()
                                showToast("Synced", ToastTone.OK)
                            }
                        },
                    )
                }
                sync.lastError?.let { Banner(tone = BannerTone.WARN, text = it) }
                message?.let { Banner(tone = BannerTone.ERROR, text = it) }
                val currentDevices = devices
                if (currentDevices != null && currentDevices.isNotEmpty()) {
                    SettingsGroup(
                        title = "Signed-in phones",
                        footer = "Tap another phone to sign it out (for example a lost phone).",
                    ) {
                        currentDevices.forEachIndexed { index, d ->
                            if (index > 0) SettingsDivider()
                            SettingsRow(
                                icon = "smartphone",
                                title = if (d.current) "${d.device} (this phone)" else d.device,
                                subtitle = "Signed in ${shortDate(d.createdAt)}, last sync ${shortDate(d.lastUsed)}",
                                chevron = false,
                                onPress = if (d.current) null else ({ onRevoke(d) }),
                            )
                        }
                    }
                }
                SettingsGroup {
                    SettingsRow(
                        icon = "logout",
                        title = "Sign out this phone",
                        danger = true,
                        chevron = false,
                        busy = busy == "signout",
                        onPress = ::onSignOut,
                    )
                }
            }
        }
    }
}
