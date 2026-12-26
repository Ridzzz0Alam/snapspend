package com.snapspend.app.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.snapspend.app.AppContainer
import com.snapspend.app.dailytotal.exactAlarmsAllowed
import com.snapspend.app.dailytotal.getDailyTotalSettings
import com.snapspend.app.dailytotal.notificationsAllowed
import com.snapspend.app.dailytotal.openNotificationSettings
import com.snapspend.app.dailytotal.setDailyTotalSettings
import com.snapspend.app.dailytotal.showDailyTotalNow
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.TimePickerOptions
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.totals.formatClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class DailyMessage(
    val tone: BannerTone,
    val text: String,
)

@Composable
fun DailyTotalSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(getDailyTotalSettings(context)) }
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var exact by remember { mutableStateOf(exactAlarmsAllowed(context)) }
    var message by remember { mutableStateOf<DailyMessage?>(null) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            allowed = notificationsAllowed(context)
        }

    LifecycleResumeEffect(Unit) {
        settings = getDailyTotalSettings(context)
        allowed = notificationsAllowed(context)
        exact = exactAlarmsAllowed(context)
        onPauseOrDispose { }
    }

    fun toggle() {
        val enabled = !settings.enabled
        settings = setDailyTotalSettings(context, enabled, settings.hour, settings.minute)
        message = null
        if (enabled && !notificationsAllowed(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            allowed = notificationsAllowed(context)
        }
    }

    fun changeTime() {
        Dialogs.openTimePicker(
            TimePickerOptions(
                hour = settings.hour,
                minute = settings.minute,
                title = "Daily total at",
            ) { hour, minute ->
                scope.launch {
                    settings = setDailyTotalSettings(context, settings.enabled, hour, minute)
                    message =
                        DailyMessage(
                            BannerTone.OK,
                            "Daily total set for ${formatClock(hour, minute)}.",
                        )
                }
            },
        )
    }

    fun sendTest() {
        if (!notificationsAllowed(context)) {
            message =
                DailyMessage(
                    BannerTone.ERROR,
                    "Notifications are off. Enable them first.",
                )
            return
        }
        scope.launch {
            message =
                try {
                    showDailyTotalNow(context)
                    DailyMessage(BannerTone.OK, "Sent. Pull down from the top to see it.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    DailyMessage(BannerTone.ERROR, "Could not send it. ${e.message}")
                }
        }
    }

    val time = formatClock(settings.hour, settings.minute)
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Daily total", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(
                title = "Daily total",
                footer = "Shows daily spending at this time even if 0 Ft.",
            ) {
                SettingsRow(
                    icon = if (settings.enabled) "notifications_active" else "notifications_off",
                    title = "Daily total notification",
                    subtitle = if (settings.enabled) "Daily at $time" else "Off",
                    subtitleTone = if (settings.enabled) "ok" else "muted",
                    switchValue = settings.enabled,
                    onPress = ::toggle,
                )
                SettingsDivider()
                SettingsRow(
                    icon = "schedule",
                    title = "Time",
                    subtitle = time,
                    disabled = !settings.enabled,
                    onPress = ::changeTime,
                )
                SettingsDivider()
                SettingsRow(
                    icon = "send",
                    title = "Send a test now",
                    subtitle = "Shows today, or the last day with expenses",
                    chevron = false,
                    onPress = ::sendTest,
                )
            }
            if (settings.enabled && !allowed) {
                SettingsGroup(
                    footer = "Notifications are blocked in Android settings.",
                ) {
                    SettingsRow(
                        icon = "notifications_off",
                        title = "Notifications are off",
                        subtitle = "Tap to switch them on",
                        subtitleTone = "warn",
                        onPress = { openNotificationSettings(context) },
                    )
                }
            }
            if (settings.enabled && allowed && !exact) {
                Banner(
                    tone = BannerTone.WARN,
                    text = "Exact alarms are off so notifications may arrive late.",
                )
            }
            message?.let { Banner(tone = it.tone, text = it.text) }
        }
    }
}
