package com.snapspend.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.notifications.markShownNotifications
import com.snapspend.app.notifications.rememberShownKeys
import com.snapspend.app.notifications.rememberWalletNotifications
import com.snapspend.app.ui.ReceiptMediaController
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.notShownYet
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun NotificationPopup(
    container: AppContainer,
    allowed: Boolean,
    media: ReceiptMediaController,
    onOpenReceipt: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val list = rememberWalletNotifications(container)
    val shown = rememberShownKeys(container)
    val dialog by Dialogs.current.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(Unit) {
        active = true
        onPauseOrDispose { active = false }
    }
    val pending = remember(list, shown) { notShownYet(list, shown.toSet()) }
    val visible = pending.isNotEmpty() && active && dialog == null && allowed
    if (!visible) return

    val today = LocalDate.now().toString()
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp

    fun skipAll() {
        val keys = pending.map { it.key }
        scope.launch { markShownNotifications(container.preferences, keys) }
    }

    fun markShown(key: String) {
        scope.launch { markShownNotifications(container.preferences, listOf(key)) }
    }
    BackHandler(enabled = true) { skipAll() }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color(0x8C000000))
                .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .shadow(12.dp, RoundedCornerShape(26.dp))
                    .background(c.canvas, RoundedCornerShape(26.dp))
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(44.dp)
                            .background(c.primarySoft, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    MaterialSymbol(name = "notifications", tint = c.primary, size = 22.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val count = pending.size
                    SnapText(
                        text = if (count == 1) "New notification" else "$count new notifications",
                        modifier = Modifier.semantics { heading() },
                        color = c.text,
                        fontSize = 19f,
                        fontWeight = 700,
                    )
                    SnapText(
                        text = "Anything you skip stays in the bell on Home.",
                        color = c.muted,
                        fontSize = 13f,
                    )
                }
            }
            if (error != null) {
                SnapText(text = error!!, color = c.error)
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (notification in pending) {
                    NotificationCard(
                        container = container,
                        notification = notification,
                        today = today,
                        onOpen = { id ->
                            markShown(notification.key)
                            onOpenReceipt(id)
                        },
                        onScan = { id ->
                            error = null
                            markShown(notification.key)
                            media.scan(id) { message -> error = message }
                        },
                    )
                }
            }
            SnapButton(
                label = "Skip all",
                kind = ButtonKind.SECONDARY,
                onClick = ::skipAll,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Skip all, they stay in the bell" },
            )
        }
    }
}
