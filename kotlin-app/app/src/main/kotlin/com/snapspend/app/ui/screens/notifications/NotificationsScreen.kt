package com.snapspend.app.ui.screens.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.notifications.rememberWalletNotifications
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.NotificationCard
import com.snapspend.app.ui.components.NotificationSummaryCard
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.rememberReceiptMediaController
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.notificationSummary
import java.time.LocalDate

@Composable
fun NotificationsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenReceipt: (String) -> Unit,
    onHome: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val list = rememberWalletNotifications(container)
    var error by remember { mutableStateOf<String?>(null) }
    val media = rememberReceiptMediaController(container) { onHome() }
    val today = LocalDate.now().toString()
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Notifications", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (error != null) {
                SnapText(text = error!!, color = c.error)
            }
            if (list.isEmpty()) {
                Column(
                    modifier = Modifier.padding(top = 44.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(64.dp)
                                .background(c.primarySoft, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        MaterialSymbol(name = "notifications", tint = c.primary, size = 30.dp)
                    }
                    SnapText(
                        text = "No notifications",
                        color = c.text,
                        fontSize = 18f,
                        fontWeight = 700,
                    )
                    SnapText(
                        text = "Google Wallet payments that need a receipt show up here.",
                        color = c.muted,
                        fontSize = 14f,
                        lineHeight = 20f,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            notificationSummary(list)?.let { NotificationSummaryCard(it) }
            for (notification in list) {
                NotificationCard(
                    container = container,
                    notification = notification,
                    today = today,
                    onOpen = onOpenReceipt,
                    onScan = { id ->
                        error = null
                        media.scan(id) { message -> error = message }
                    },
                )
            }
        }
    }
}
