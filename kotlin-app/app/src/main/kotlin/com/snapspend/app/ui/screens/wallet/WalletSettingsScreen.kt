package com.snapspend.app.ui.screens.wallet

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.dailytotal.notificationsAllowed
import com.snapspend.app.dailytotal.openNotificationSettings
import com.snapspend.app.data.WalletExpense
import com.snapspend.app.data.WalletImportKind
import com.snapspend.app.data.findWalletDuplicates
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.data.parseStringSet
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.wallet.ReceiptReminder
import com.snapspend.app.wallet.ReceiptReminderNotifier
import com.snapspend.app.wallet.reviewWalletDuplicates
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.formatMoney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun hasNotificationAccess(context: android.content.Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

@Composable
fun WalletSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenReceipt: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    val keepBoth by container.preferences
        .stringFlow(PrefKeys.WALLET_KEEP_BOTH)
        .collectAsStateWithLifecycle(initialValue = null)
    var access by remember { mutableStateOf(hasNotificationAccess(context)) }
    var reminder by remember { mutableStateOf(ReceiptReminder.isEnabled(context)) }
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var message by remember { mutableStateOf<Pair<BannerTone, String>?>(null) }
    val needs by
        produceState<List<WalletExpense>>(initialValue = emptyList(), version) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        listNeedsReceipt(db)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
        }
    val duplicates by
        produceState(initialValue = 0, version, keepBoth) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        findWalletDuplicates(db, parseStringSet(keepBoth)).size
                    } catch (_: Exception) {
                        0
                    }
                }
        }

    LifecycleResumeEffect(Unit) {
        access = hasNotificationAccess(context)
        allowed = notificationsAllowed(context)
        container.walletImport.importAsync()
        onPauseOrDispose { }
    }

    fun openAccessSettings() {
        val intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openAppInfo() {
        val intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun checkNow() {
        scope.launch {
            val out = container.walletImport.importNow(all = true)
            val added = out.count { it.kind == WalletImportKind.ADDED }
            val linked = out.count { it.kind == WalletImportKind.LINKED }
            val text =
                if (added > 0 || linked > 0) {
                    listOfNotNull(
                        if (added > 0) "$added payment${if (added == 1) "" else "s"} added" else null,
                        if (linked > 0) "$linked linked to a scanned receipt" else null,
                    ).joinToString(", ") + "."
                } else {
                    "No new payments."
                }
            message = BannerTone.OK to text
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Google Wallet", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(
                title = "Payments from Google Wallet",
                footer =
                    "Saves tap-to-pay payments as expenses. A receipt scanned later is attached. " +
                        "Only Google Wallet notifications are read.",
            ) {
                SettingsRow(
                    icon = "notifications",
                    title = "Notification access",
                    subtitle = if (access) "On" else "Off, tap to turn on",
                    subtitleTone = if (access) "ok" else "warn",
                    onPress = ::openAccessSettings,
                )
                if (access) {
                    SettingsDivider()
                    SettingsRow(
                        icon = "refresh",
                        title = "Check for payments now",
                        chevron = false,
                        onPress = ::checkNow,
                    )
                }
            }
            if (!access) {
                SettingsGroup(
                    footer = "Turn on Snap Spend in the list. If it is restricted: open App info, tap ⋮, then Allow restricted settings.",
                ) {
                    SettingsRow(
                        icon = "info",
                        title = "Open App info",
                        onPress = ::openAppInfo,
                    )
                }
            }
            val currentMessage = message
            if (currentMessage != null) {
                Banner(tone = currentMessage.first, text = currentMessage.second)
            }
            SettingsGroup(
                title = "Receipt reminder",
                footer = "A notification when a payment has no receipt after 10 minutes, also with the app closed.",
            ) {
                SettingsRow(
                    icon = if (reminder) "notifications_active" else "notifications_off",
                    title = "Remind me of receipts",
                    subtitle = if (reminder) "10 minutes after a payment" else "Off",
                    subtitleTone = if (reminder) "ok" else "muted",
                    switchValue = reminder,
                    onPress = {
                        reminder = !reminder
                        ReceiptReminder.setEnabled(context, reminder)
                    },
                )
                if (reminder && !allowed) {
                    SettingsDivider()
                    SettingsRow(
                        icon = "warning",
                        title = "Notifications are blocked",
                        subtitle = "Tap to allow them",
                        subtitleTone = "warn",
                        onPress = { openNotificationSettings(context) },
                    )
                }
                SettingsDivider()
                SettingsRow(
                    icon = "send",
                    title = "Show an example",
                    chevron = false,
                    onPress = {
                        scope.launch(Dispatchers.IO) { ReceiptReminderNotifier.postExample(context, db) }
                    },
                )
            }
            if (duplicates > 0) {
                SettingsGroup(
                    title = "Counted twice?",
                    footer = "A matching receipt was saved separately. Merge keeps the receipt and links Wallet.",
                ) {
                    SettingsRow(
                        icon = "content_copy",
                        title = "$duplicates payment${if (duplicates == 1) "" else "s"} may be counted twice",
                        subtitle = "Tap to review",
                        subtitleTone = "warn",
                        onPress = {
                            reviewWalletDuplicates(container, scope)
                        },
                    )
                }
            }
            SettingsGroup(
                title = "Needs receipt",
                footer =
                    if (needs.isNotEmpty()) {
                        "Open one to attach a receipt or mark No receipt."
                    } else {
                        "Every Wallet payment has its receipt."
                    },
            ) {
                if (needs.isEmpty()) {
                    SettingsRow(icon = "check_circle", title = "Nothing waiting")
                } else {
                    needs.forEachIndexed { index, w ->
                        if (index > 0) SettingsDivider()
                        SettingsRow(
                            store = w.store,
                            title = "${w.store}, ${formatMoney(w.total, w.currency)}",
                            subtitle =
                                formatLogDate(w.date) +
                                    (if (w.time != null) " at ${w.time}" else ""),
                            onPress = { onOpenReceipt(w.id) },
                        )
                    }
                }
            }
        }
    }
}
