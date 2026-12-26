package com.snapspend.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.notifications.markShownNotifications
import com.snapspend.app.notifications.rememberShownKeys
import com.snapspend.app.notifications.rememberWalletNotifications
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.wallet.ReceiptReminderNotifier
import com.snapspend.core.misc.NoticeText
import com.snapspend.core.misc.notShownYet
import com.snapspend.core.misc.notificationNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The cards that slide in at the top of the app: no internet (D149) and new notifications (D150).
 * The screen below stays usable.
 */
@Composable
fun TopNotices(
    container: AppContainer,
    offlineAllowed: Boolean,
    notificationsAllowed: Boolean,
    onOpenOffline: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
        OfflineNotice(container, offlineAllowed, onOpenOffline)
        NewNotificationsNotice(container, notificationsAllowed, onOpenNotifications)
    }
}

@Composable
private fun OfflineNotice(
    container: AppContainer,
    allowed: Boolean,
    onOpen: () -> Unit,
) {
    val monitor = container.network
    val online by monitor.online.collectAsStateWithLifecycle()
    val closed by monitor.noticeClosed.collectAsStateWithLifecycle()
    LaunchedEffect(online) {
        if (monitor.cameBack(online)) {
            container.syncService.syncNow()
            // The offline page says it itself.
            if (allowed) showToast("Back online", ToastTone.OK)
        }
    }
    TopNotice(
        visible = allowed && !online && !closed,
        icon = "wifi_off",
        title = "You're offline",
        text = "Reading receipts and sync need internet. Tap for help.",
        onClick = {
            monitor.noticeClosed.value = true
            onOpen()
        },
        onClose = { monitor.noticeClosed.value = true },
    )
}

/** Each notification shows up here once per phone; after that it waits in the bell (D111). */
@Composable
private fun NewNotificationsNotice(
    container: AppContainer,
    allowed: Boolean,
    onOpen: () -> Unit,
) {
    val list = rememberWalletNotifications(container)
    val shown = rememberShownKeys(container)
    val scope = rememberCoroutineScope()
    val pending = remember(list, shown) { notShownYet(list, shown.toSet()) }
    val current = remember(pending) { notificationNotice(pending) }
    val context = LocalContext.current
    LaunchedEffect(list) {
        withContext(Dispatchers.IO) { ReceiptReminderNotifier.cancelHandled(context, container.database) }
    }
    // Keeps its text while it slides away.
    var last by remember { mutableStateOf<NoticeText?>(null) }
    if (current != null) last = current
    val notice = current ?: last ?: return

    fun markShown() {
        val keys = pending.map { it.key }
        scope.launch { markShownNotifications(container.preferences, keys) }
    }
    TopNotice(
        visible = allowed && current != null,
        icon = if (notice.warn) "warning" else "receipt_long",
        title = notice.title,
        text = notice.text,
        onClick = {
            markShown()
            onOpen()
        },
        onClose = ::markShown,
        store = notice.store,
    )
}

@Composable
internal fun TopNotice(
    visible: Boolean,
    icon: String,
    title: String,
    text: String,
    onClick: () -> Unit,
    onClose: () -> Unit,
    /** Shows this store's logo instead of the icon. */
    store: String? = null,
) {
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(20.dp)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -it } + expandVertically(tween(200), clip = false),
        exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it } + shrinkVertically(tween(160), clip = false),
    ) {
        Row(
            modifier =
                Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    .fillMaxWidth()
                    .shadow(12.dp, shape)
                    .cardSurface(c, shape)
                    .clip(shape)
                    .clickable(role = Role.Button, onClickLabel = "Open", onClick = onClick)
                    .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (store != null) {
                StoreAvatar(store = store, size = 38)
            } else {
                Box(
                    modifier = Modifier.size(38.dp).background(c.warnBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    MaterialSymbol(name = icon, tint = c.warn, size = 20.dp)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SnapText(text = title, color = c.text, fontSize = 16f, fontWeight = 700)
                SnapText(
                    text = text,
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 18f,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(icon = "close", accessibilityLabel = "Close", onClick = onClose)
        }
    }
}
