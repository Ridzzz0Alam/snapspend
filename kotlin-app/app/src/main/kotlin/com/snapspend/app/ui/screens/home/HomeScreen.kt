package com.snapspend.app.ui.screens.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.sync.SyncState
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.EmptyStateGraphic
import com.snapspend.app.ui.components.Glow
import com.snapspend.app.ui.components.HomeHero
import com.snapspend.app.ui.components.IconBox
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.Pop
import com.snapspend.app.ui.components.ScanQueueList
import com.snapspend.app.ui.components.ScrollStatusBarShield
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.theme.InterBold
import com.snapspend.app.ui.theme.InterSemiBold
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.HomeDay
import com.snapspend.core.totals.dayHeadline
import com.snapspend.core.totals.dayTotalLines
import com.snapspend.core.totals.lineTotalText
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.weekdayShort
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenReceipt: (String) -> Unit,
    onOpenTransfers: (String) -> Unit,
    onOpenItems: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenBalance: () -> Unit,
    onOpenReview: (String) -> Unit,
) {
    val vm: HomeViewModel = appViewModel { HomeViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val queue by container.scanQueue.state.collectAsStateWithLifecycle()
    val homeOpen by container.homeLaunch.open.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refreshToday()
        onPauseOrDispose { }
    }
    LaunchedEffect(homeOpen) {
        val target = homeOpen ?: return@LaunchedEffect
        when {
            target.savedId != null && target.date != null -> vm.showSaved(target.savedId, target.date)
            target.day != null -> vm.openDay(target.day)
        }
        container.homeLaunch.consume()
    }
    val openDate by vm.openDate.collectAsStateWithLifecycle()
    val fresh by vm.fresh.collectAsStateWithLifecycle()
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val sync by container.syncService.state.collectAsStateWithLifecycle(initialValue = SyncState())
    var refreshing by remember { mutableStateOf(false) }

    fun onRefresh() {
        if (!sync.signedIn) {
            showToast("Sign in to Sync in Settings to sync phones")
            return
        }
        refreshing = true
        scope.launch {
            try {
                container.syncService.syncNow().await()
                showToast("Synced", ToastTone.OK)
            } finally {
                refreshing = false
            }
        }
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val screenHeight = with(LocalDensity.current) { screenHeightDp.toPx() }
    val dayY = remember { mutableStateMapOf<String, Float>() }
    var scrolledFor by remember { mutableStateOf<Int?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }

    val current = state
    if (current == null) {
        Box(modifier = Modifier.fillMaxSize().background(c.canvas))
        return
    }

    fun scrollToFresh() {
        val snapshot = fresh ?: return
        if (scrolledFor == snapshot.at) return
        val y = dayY[snapshot.date] ?: return
        scrolledFor = snapshot.at
        scope.launch {
            delay(150)
            val target = maxOf(0f, y - screenHeight * 0.15f).coerceAtMost(scrollState.maxValue.toFloat())
            scrollState.animateScrollTo(target.roundToInt())
        }
    }

    LaunchedEffect(fresh?.at) {
        val snapshot = fresh ?: return@LaunchedEffect
        delay(400)
        scrollToFresh()
        delay(4000)
        vm.clearFresh(snapshot.at)
    }

    LaunchedEffect(copied) {
        val date = copied ?: return@LaunchedEffect
        delay(2000)
        if (copied == date) copied = null
    }

    fun copyDay(day: HomeDay<StoredReceipt>) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("daily log", day.logText))
        copied = day.date
        showToast("Copied ${formatLogDate(day.date)}", ToastTone.OK)
    }

    fun pickDate() {
        val currentOpen = openDate?.takeIf { it.startsWith(current.month) }
        val value =
            currentOpen
                ?: if (current.month == current.thisMonth) current.today else "${current.month}-01"
        Dialogs.openDatePicker(
            DatePickerOptions(
                value = value,
                max = current.today,
                title = "Go to a day",
                markedDays = { month -> vm.markedDays(month) },
                onPick = { iso -> vm.openDay(iso) },
            ),
        )
    }

    val scrollY by remember {
        androidx.compose.runtime.derivedStateOf { scrollState.value.toFloat() }
    }

    Box(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = ::onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState),
            ) {
                HomeHero(
                    month = current.month,
                    isThisMonth = current.month == current.thisMonth,
                    atCurrent = current.month >= current.thisMonth,
                    monthTotal = current.monthTotal,
                    monthOthers = current.monthOthers,
                    todayTotal = current.todayTotal,
                    count = current.count,
                    dayCount = current.days.size,
                    balance = current.balance,
                    hidden = current.hideBalance,
                    notifications = current.notifications,
                    syncSignedIn = sync.signedIn,
                    syncError = sync.lastError,
                    onPrev = { vm.shiftMonth(-1) },
                    onNext = { vm.shiftMonth(1) },
                    onPickDate = ::pickDate,
                    onBackToThisMonth = { vm.backToThisMonth() },
                    onToggleHidden = { vm.setHideBalance(!current.hideBalance) },
                    onSearch = onOpenItems,
                    onOpenNotifications = onOpenNotifications,
                    onOpenSync = onOpenSync,
                    onOpenBalance = onOpenBalance,
                )
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = screenHeightDp * 0.6f)
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .background(c.card)
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ScanQueueList(
                        jobs = queue.jobs,
                        onReview = onOpenReview,
                        onRetry = { container.scanQueue.retry(it) },
                        onRemove = { container.scanQueue.remove(it) },
                    )
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SnapText(
                            text = "Days",
                            color = c.text,
                            fontSize = 16f,
                            fontWeight = 600,
                            lineHeight = 20f,
                        )
                        SnapText(
                            text = monthLabel(current.month, short = true),
                            color = c.muted,
                            fontSize = 14f,
                        )
                    }
                    if (current.transfers.count > 0) {
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (pressed) c.field else Color.Transparent)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        role = Role.Button,
                                        onClick = { onOpenTransfers(current.month) },
                                    ).semantics {
                                        contentDescription =
                                            "Transfers in ${monthLabel(
                                                current.month,
                                            )}, ${formatFt(current.transfers.total)}. Open transfers"
                                    }.defaultMinSize(minHeight = 64.dp)
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            IconBox(tint = c.primarySoft) {
                                MaterialSymbol(
                                    name = "send_money",
                                    tint = c.onPrimarySoft,
                                    size = 24.dp,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                SnapText(
                                    text = "Transfers",
                                    color = c.text,
                                    fontSize = 16f,
                                    fontWeight = 600,
                                    lineHeight = 20f,
                                )
                                SnapText(
                                    text =
                                        "${current.transfers.count} in ${monthLabel(current.month, short = true)}, not spending",
                                    color = c.muted,
                                    fontSize = 13f,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            SnapText(
                                text = formatFt(current.transfers.total),
                                color = c.text,
                                fontSize = 16f,
                                fontWeight = 600,
                                lineHeight = 20f,
                            )
                            MaterialSymbol(
                                name = "chevron_right",
                                tint = c.muted,
                                size = 22.dp,
                            )
                        }
                    }
                    if (current.days.isEmpty()) {
                        EmptyStateGraphic(
                            kind = "receipts",
                            title =
                                if (current.month == current.thisMonth) {
                                    "No expenses this month yet"
                                } else {
                                    "No expenses in this month"
                                },
                            subtitle =
                                if (current.month == current.thisMonth) {
                                    "Tap + to scan a receipt or add one by hand."
                                } else {
                                    null
                                },
                        )
                    }
                    current.days.forEach { day ->
                        val open = openDate == day.date
                        val isFreshDay = fresh?.date == day.date
                        val headline = dayHeadline(day, current.monthTotal)
                        val shape = RoundedCornerShape(16.dp)
                        val borderColor =
                            when {
                                isFreshDay -> c.warn
                                open -> c.inputBorder
                                else -> Color.Transparent
                            }
                        val borderWidth = if (isFreshDay) 1.5.dp else 1.dp
                        val containerModifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (open) c.canvas else Color.Transparent)
                                .border(borderWidth, borderColor, shape)
                                // A React Native border takes layout space; Compose's only draws.
                                .padding(borderWidth)
                        val enter =
                            isFreshDay &&
                                day.receipts.size == 1 &&
                                day.receipts
                                    .first()
                                    .receipt.id == fresh?.id
                        key(day.date) {
                            Pop(
                                trigger = if (isFreshDay) fresh?.at else null,
                                modifier = containerModifier,
                                enter = enter,
                                onLayout = { y ->
                                    dayY[day.date] = y
                                    if (fresh?.date == day.date) scrollToFresh()
                                },
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val headInteraction = remember { MutableInteractionSource() }
                                    val headPressed by headInteraction.collectIsPressedAsState()
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(shape)
                                                .background(if (headPressed) c.field else Color.Transparent)
                                                .clickable(
                                                    interactionSource = headInteraction,
                                                    indication = null,
                                                    role = Role.Button,
                                                    onClick = { vm.toggleDay(day.date) },
                                                ).semantics {
                                                    contentDescription =
                                                        "${formatLogDate(day.date)}, ${headline.main}"
                                                }.defaultMinSize(minHeight = 64.dp)
                                                .padding(horizontal = 8.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        IconBox(tint = if (open) c.primarySoft else null) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                SnapText(
                                                    text = day.date.drop(8),
                                                    color = if (open) c.onPrimarySoft else c.text,
                                                    fontSize = 16f,
                                                    fontWeight = 600,
                                                    lineHeight = 18f,
                                                )
                                                SnapText(
                                                    text = weekdayShort(day.date).uppercase(),
                                                    color = if (open) c.onPrimarySoft else c.muted,
                                                    fontSize = 10f,
                                                    fontWeight = 600,
                                                    lineHeight = 12f,
                                                )
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            SnapText(
                                                text =
                                                    (if (day.date == current.today) "Today, " else "") +
                                                        formatLogDate(day.date),
                                                color = c.text,
                                                fontSize = 16f,
                                                fontWeight = 600,
                                                lineHeight = 20f,
                                            )
                                            SnapText(
                                                text = day.stores.joinToString(", "),
                                                color = c.muted,
                                                fontSize = 14f,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            SnapText(
                                                text = headline.main,
                                                color = c.text,
                                                fontSize = 16f,
                                                fontWeight = 600,
                                                lineHeight = 20f,
                                            )
                                            SnapText(
                                                text = headline.sub,
                                                color = c.muted,
                                                fontSize = 14f,
                                            )
                                        }
                                        MaterialSymbol(
                                            name =
                                                if (open) "expand_less" else "expand_more",
                                            tint = c.muted,
                                            size = 22.dp,
                                        )
                                    }
                                    // Old app: `entering={FadeIn.duration(180)}`, and the hairline is the
                                    // body's top border, so it spans the whole card.
                                    AnimatedVisibility(
                                        visible = open,
                                        enter = fadeIn(tween(180)),
                                        exit = ExitTransition.None,
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .height(0.5.dp)
                                                        .background(c.inputBorder),
                                            )
                                            Column(
                                                modifier =
                                                    Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                            ) {
                                                day.receipts.forEach { line ->
                                                    val receipt = line.receipt
                                                    val annotated = receiptLineText(line, c)
                                                    val active = fresh?.id == receipt.id
                                                    key(receipt.id, if (active) fresh?.at else 0) {
                                                        Glow(
                                                            active = active,
                                                            color = c.warnBg,
                                                            modifier =
                                                                Modifier
                                                                    .fillMaxWidth()
                                                                    .clip(RoundedCornerShape(8.dp)),
                                                        ) {
                                                            val interaction = remember { MutableInteractionSource() }
                                                            val pressed by interaction.collectIsPressedAsState()
                                                            Box(
                                                                modifier =
                                                                    Modifier
                                                                        .fillMaxWidth()
                                                                        .clip(RoundedCornerShape(8.dp))
                                                                        .background(if (pressed) c.card else Color.Transparent)
                                                                        .clickable(
                                                                            interactionSource = interaction,
                                                                            indication = null,
                                                                            role = Role.Button,
                                                                            onClick = { onOpenReceipt(receipt.id) },
                                                                        ).semantics {
                                                                            contentDescription =
                                                                                "${receipt.store}, ${lineTotalText(
                                                                                    line.total,
                                                                                    line.currency,
                                                                                )}. Open expense"
                                                                        }.padding(horizontal = 6.dp, vertical = 7.dp),
                                                            ) {
                                                                SnapText(
                                                                    text = annotated,
                                                                    color = c.text,
                                                                    fontSize = 14f,
                                                                    lineHeight = 20f,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    SnapText(
                                                        text = dayTotalLines(day).joinToString("\n"),
                                                        color = c.text,
                                                        fontSize = 14f,
                                                        fontWeight = 700,
                                                    )
                                                    SnapText(
                                                        text = if (copied == day.date) "Copied" else "Copy day",
                                                        modifier =
                                                            Modifier
                                                                .clickable(
                                                                    role = Role.Button,
                                                                    onClick = { copyDay(day) },
                                                                ).padding(vertical = 4.dp, horizontal = 4.dp),
                                                        color = c.link,
                                                        fontSize = 14f,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        ScrollStatusBarShield(
            scrollY = scrollY,
            threshold = 20f,
            color = c.card,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(20f),
        )
    }
}

private fun receiptLineText(
    line: com.snapspend.core.totals.HomeReceiptLine<StoredReceipt>,
    c: com.snapspend.app.ui.theme.SnapPalette,
): AnnotatedString {
    val receipt = line.receipt
    return buildAnnotatedString {
        withStyle(SpanStyle(fontFamily = InterBold)) { append(receipt.store) }
        withStyle(SpanStyle(color = c.muted)) { append(" => ") }
        if (line.body.isNotEmpty()) {
            append(line.body)
            withStyle(SpanStyle(color = c.muted)) { append(" = ") }
        }
        withStyle(SpanStyle(fontFamily = InterSemiBold)) {
            append(lineTotalText(line.total, line.currency))
        }
        if (receipt.walletKey != null) {
            val suffix =
                if (receipt.kind == "manual" && receipt.walletNoReceipt != true) {
                    "   Wallet, no receipt yet"
                } else {
                    "   Wallet"
                }
            withStyle(SpanStyle(color = c.muted, fontSize = 12.sp)) { append(suffix) }
        }
    }
}
