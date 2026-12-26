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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.snapspend.app.data.toReceiptData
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
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.theme.InterBold
import com.snapspend.app.ui.theme.InterSemiBold
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.formatFt
import com.snapspend.core.money.formatMoney
import com.snapspend.core.totals.HomeDay
import com.snapspend.core.totals.HomeReceiptLine
import com.snapspend.core.totals.LabelTotal
import com.snapspend.core.totals.dayHeadline
import com.snapspend.core.totals.dayTotalLines
import com.snapspend.core.totals.latestEntries
import com.snapspend.core.totals.lineTotalText
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.topCategories
import com.snapspend.core.totals.weekdayShort
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class HomeEntriesMode {
    DATES,
    LATEST,
}

private const val LATEST_PREVIEW_LIMIT = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenReceipt: (String) -> Unit,
    onOpenTransfers: (String) -> Unit,
    onOpenItems: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenBalance: () -> Unit,
    onOpenReview: (String) -> Unit,
) {
    val vm: HomeViewModel = appViewModel { HomeViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val queue by container.scanQueue.state.collectAsStateWithLifecycle()
    val homeOpen by container.homeLaunch.open.collectAsStateWithLifecycle()
    // Saveable, so opening an expense and going back keeps the chosen list.
    var entriesMode by rememberSaveable { mutableStateOf(HomeEntriesMode.DATES) }
    LifecycleResumeEffect(Unit) {
        vm.refreshToday()
        onPauseOrDispose { }
    }
    LaunchedEffect(homeOpen) {
        val target = homeOpen ?: return@LaunchedEffect
        when {
            target.savedId != null && target.date != null -> vm.showSaved(target.savedId, target.date)
            target.day != null -> {
                entriesMode = HomeEntriesMode.DATES
                vm.openDay(target.day)
            }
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
    val dayLayouts = remember { mutableMapOf<String, LayoutCoordinates>() }
    val contentLayout = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var scrolledFor by remember { mutableStateOf<Int?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }

    val current = state
    if (current == null) {
        Box(modifier = Modifier.fillMaxSize().background(c.canvas))
        return
    }

    var showAllLatest by rememberSaveable(current.month) { mutableStateOf(false) }

    fun scrollToFresh() {
        val snapshot = fresh ?: return
        if (scrolledFor == snapshot.at) return
        val day = dayLayouts[snapshot.date]?.takeIf { it.isAttached } ?: return
        val content = contentLayout[0]?.takeIf { it.isAttached } ?: return
        // Measured in the scrolling content, whatever cards are above the days.
        val y = content.localPositionOf(day, Offset.Zero).y
        scrolledFor = snapshot.at
        scope.launch {
            delay(150)
            val target = maxOf(0f, y - screenHeight * 0.15f).coerceAtMost(scrollState.maxValue.toFloat())
            scrollState.animateScrollTo(target.roundToInt())
        }
    }

    LaunchedEffect(fresh?.at) {
        val snapshot = fresh ?: return@LaunchedEffect
        entriesMode = HomeEntriesMode.DATES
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
                dayAmounts = { month -> vm.dayAmounts(month) },
                onPick = { iso ->
                    entriesMode = HomeEntriesMode.DATES
                    vm.openDay(iso)
                },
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
                        .verticalScroll(scrollState)
                        .onGloballyPositioned { contentLayout[0] = it }
                        .padding(bottom = 56.dp),
            ) {
                HomeHero(
                    month = current.month,
                    isThisMonth = current.month == current.thisMonth,
                    atCurrent = current.month >= current.thisMonth,
                    monthTotal = current.monthTotal,
                    monthOthers = current.monthOthers,
                    todayTotal = current.todayTotal,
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
                            .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (queue.jobs.isNotEmpty()) {
                        ScanQueueList(
                            jobs = queue.jobs,
                            onReview = onOpenReview,
                            onRetry = { container.scanQueue.retry(it) },
                            onRemove = { container.scanQueue.remove(it) },
                        )
                    }

                    if (current.categories.isNotEmpty()) {
                        TopCategoriesCard(
                            categories = current.categories,
                            onOpenInsights = onOpenInsights,
                        )
                    }

                    if (current.transfers.count > 0) {
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val transferShape = RoundedCornerShape(20.dp)
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .cardSurface(c, transferShape)
                                    .clip(transferShape)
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
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                    fontSize = 15f,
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
                                fontSize = 15f,
                                fontWeight = 600,
                                lineHeight = 20f,
                            )
                            MaterialSymbol(
                                name = "chevron_right",
                                tint = c.muted,
                                size = 20.dp,
                            )
                        }
                    }

                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SnapText(
                            text = if (entriesMode == HomeEntriesMode.LATEST) "Latest Entries" else "By Date",
                            color = c.text,
                            fontSize = 16f,
                            fontWeight = 700,
                            lineHeight = 20f,
                        )
                        EntriesModeSwitch(
                            mode = entriesMode,
                            onChange = { entriesMode = it },
                        )
                    }

                    if (current.days.isEmpty()) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .cardSurface(c, RoundedCornerShape(20.dp))
                                    .padding(vertical = 12.dp),
                        ) {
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
                    } else if (entriesMode == HomeEntriesMode.LATEST) {
                        val allEntries =
                            remember(current.days) {
                                latestEntries(current.days) { it.toReceiptData() }
                            }
                        val visibleEntries =
                            if (showAllLatest || allEntries.size <= LATEST_PREVIEW_LIMIT) {
                                allEntries
                            } else {
                                allEntries.take(LATEST_PREVIEW_LIMIT)
                            }
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .cardSurface(c, RoundedCornerShape(20.dp))
                                    .clip(RoundedCornerShape(20.dp)),
                        ) {
                            visibleEntries.forEachIndexed { index, (dayDate, line) ->
                                if (index > 0) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                                .height(0.5.dp)
                                                .background(c.border),
                                    )
                                }
                                LatestEntryRow(
                                    dayDate = dayDate,
                                    today = current.today,
                                    line = line,
                                    onClick = { onOpenReceipt(line.receipt.id) },
                                )
                            }
                            if (allEntries.size > LATEST_PREVIEW_LIMIT) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .height(0.5.dp)
                                            .background(c.border),
                                )
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) { showAllLatest = !showAllLatest }
                                            .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SnapText(
                                        text =
                                            if (showAllLatest) {
                                                "Show fewer"
                                            } else {
                                                "Show all (${allEntries.size})"
                                            },
                                        color = c.link,
                                        fontSize = 13f,
                                        fontWeight = 600,
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            current.days.forEach { day ->
                                val open = openDate == day.date
                                val isFreshDay = fresh?.date == day.date
                                val headline = dayHeadline(day, current.monthTotal)
                                val shape = RoundedCornerShape(18.dp)
                                val borderColor =
                                    when {
                                        isFreshDay -> c.warn
                                        open -> c.inputBorder
                                        else -> c.border
                                    }
                                val borderWidth = if (isFreshDay) 1.5.dp else 0.75.dp
                                val containerModifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(c.card)
                                        .border(borderWidth, borderColor, shape)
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
                                        onLayout = { layout ->
                                            dayLayouts[day.date] = layout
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
                                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                val dayBadge = dateBadgeColors(day.date, c.dark)
                                                val badgeBg = if (open) c.primarySoft else dayBadge.bg
                                                val badgeNum = if (open) c.onPrimarySoft else dayBadge.fg
                                                val badgeDay =
                                                    if (open) c.onPrimarySoft else dayBadge.fg.copy(alpha = 0.82f)
                                                IconBox(tint = badgeBg) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center,
                                                    ) {
                                                        SnapText(
                                                            text = day.date.drop(8),
                                                            color = badgeNum,
                                                            fontSize = 16f,
                                                            fontWeight = 700,
                                                            lineHeight = 18f,
                                                        )
                                                        SnapText(
                                                            text = weekdayShort(day.date).uppercase(),
                                                            color = badgeDay,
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
                                                        fontSize = 15f,
                                                        fontWeight = 600,
                                                        lineHeight = 20f,
                                                    )
                                                    SnapText(
                                                        text = day.stores.joinToString(", "),
                                                        color = c.muted,
                                                        fontSize = 13f,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                Column(horizontalAlignment = Alignment.End) {
                                                    SnapText(
                                                        text = headline.main,
                                                        color = c.text,
                                                        fontSize = 15f,
                                                        fontWeight = 600,
                                                        lineHeight = 20f,
                                                    )
                                                    SnapText(
                                                        text = headline.sub,
                                                        color = c.muted,
                                                        fontSize = 13f,
                                                    )
                                                }
                                                MaterialSymbol(
                                                    name =
                                                        if (open) "expand_less" else "expand_more",
                                                    tint = c.muted,
                                                    size = 20.dp,
                                                )
                                            }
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
                                                                .background(c.border),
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
                                                                    val interaction =
                                                                        remember { MutableInteractionSource() }
                                                                    val pressed by interaction.collectIsPressedAsState()
                                                                    Box(
                                                                        modifier =
                                                                            Modifier
                                                                                .fillMaxWidth()
                                                                                .clip(RoundedCornerShape(8.dp))
                                                                                .background(
                                                                                    if (pressed) {
                                                                                        c.field
                                                                                    } else {
                                                                                        Color.Transparent
                                                                                    },
                                                                                ).clickable(
                                                                                    interactionSource = interaction,
                                                                                    indication = null,
                                                                                    role = Role.Button,
                                                                                    onClick = {
                                                                                        onOpenReceipt(receipt.id)
                                                                                    },
                                                                                ).semantics {
                                                                                    contentDescription =
                                                                                        "${receipt.store}, ${
                                                                                            lineTotalText(
                                                                                                line.total,
                                                                                                line.currency,
                                                                                            )
                                                                                        }. Open expense"
                                                                                }.padding(
                                                                                    horizontal = 6.dp,
                                                                                    vertical = 7.dp,
                                                                                ),
                                                                    ) {
                                                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                                            StoreAvatar(store = receipt.store, size = 24)
                                                                            SnapText(
                                                                                text = annotated,
                                                                                modifier = Modifier.weight(1f).padding(top = 2.dp),
                                                                                color = c.text,
                                                                                fontSize = 14f,
                                                                                lineHeight = 20f,
                                                                            )
                                                                        }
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
                                                                fontWeight = 600,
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
            }
        }
        ScrollStatusBarShield(
            scrollY = scrollY,
            threshold = 20f,
            color = c.canvas,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(20f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopCategoriesCard(
    categories: List<LabelTotal>,
    onOpenInsights: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val segments = remember(categories) { topCategories(categories) }
    val total = segments.sumOf { it.total }.coerceAtLeast(1L)
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .cardSurface(c, shape)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onOpenInsights)
                .semantics { contentDescription = "Top categories. Open Analytics" }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SnapText(
                text = "Top Categories",
                color = c.text,
                fontSize = 15f,
                fontWeight = 700,
                lineHeight = 20f,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SnapText(
                    text = "Analytics",
                    color = c.link,
                    fontSize = 12f,
                    fontWeight = 600,
                )
                MaterialSymbol(
                    name = "chevron_right",
                    tint = c.link,
                    size = 16.dp,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(11.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            segments.forEachIndexed { idx, seg ->
                val frac = (seg.total.toFloat() / total.toFloat()).coerceAtLeast(0.05f)
                val barColor = c.chartColors[idx % c.chartColors.size]
                Box(
                    modifier =
                        Modifier
                            .weight(frac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(barColor),
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            segments.forEachIndexed { idx, seg ->
                val dotColor = c.chartColors[idx % c.chartColors.size]
                val pct = ((seg.total * 100.0) / total).roundToInt()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                    )
                    SnapText(
                        text = "${seg.label} $pct%",
                        color = c.muted,
                        fontSize = 12f,
                        fontWeight = 500,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntriesModeSwitch(
    mode: HomeEntriesMode,
    onChange: (HomeEntriesMode) -> Unit,
) {
    val c = LocalSnapPalette.current
    val containerShape = RoundedCornerShape(999.dp)
    Row(
        modifier =
            Modifier
                .background(c.field, containerShape)
                .border(0.5.dp, c.border, containerShape)
                .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ModePill(
            icon = "calendar_month",
            label = "Dates",
            selected = mode == HomeEntriesMode.DATES,
            onClick = { onChange(HomeEntriesMode.DATES) },
        )
        ModePill(
            icon = "receipt_long",
            label = "Latest",
            selected = mode == HomeEntriesMode.LATEST,
            onClick = { onChange(HomeEntriesMode.LATEST) },
        )
    }
}

@Composable
private fun ModePill(
    icon: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val pillShape = RoundedCornerShape(999.dp)
    val fg = if (selected) c.onPrimary else c.muted
    Row(
        modifier =
            Modifier
                .clip(pillShape)
                .background(if (selected) c.primary else Color.Transparent)
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MaterialSymbol(
            name = icon,
            tint = fg,
            size = 14.dp,
        )
        SnapText(
            text = label,
            color = fg,
            fontSize = 12f,
            fontWeight = if (selected) 600 else 500,
            lineHeight = 14f,
            maxLines = 1,
        )
    }
}

@Composable
private fun LatestEntryRow(
    dayDate: String,
    today: String,
    line: HomeReceiptLine<StoredReceipt>,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val receipt = line.receipt
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val amount = formatMoney(line.total, line.currency)
    val subtitle = latestEntrySubtitle(dayDate, today, receipt)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (pressed) c.field else Color.Transparent)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    contentDescription =
                        "${receipt.store}, $subtitle, $amount. Open expense"
                }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StoreAvatar(store = receipt.store, size = 40)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SnapText(
                text = receipt.store,
                color = c.text,
                fontSize = 15f,
                fontWeight = 600,
                lineHeight = 20f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnapText(
                text = subtitle,
                color = c.muted,
                fontSize = 12.5f,
                lineHeight = 16f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SnapText(
            text = amount,
            color = c.text,
            fontSize = 15f,
            fontWeight = 600,
            lineHeight = 20f,
        )
    }
}

private data class DateBadgePalette(
    val fg: Color,
    val bg: Color,
)

private fun dateBadgeColors(
    isoDate: String,
    dark: Boolean,
): DateBadgePalette =
    when (weekdayShort(isoDate).uppercase()) {
        "MON" ->
            if (dark) {
                DateBadgePalette(Color(0xFF2DD4BF), Color(0x2E14B8A6))
            } else {
                DateBadgePalette(Color(0xFF0F766E), Color(0xFFCCFBF1))
            }
        "TUE" ->
            if (dark) {
                DateBadgePalette(Color(0xFF38BDF8), Color(0x2E38BDF8))
            } else {
                DateBadgePalette(Color(0xFF0369A1), Color(0xFFE0F2FE))
            }
        "WED" ->
            if (dark) {
                DateBadgePalette(Color(0xFFA78BFA), Color(0x2EA78BFA))
            } else {
                DateBadgePalette(Color(0xFF6D28D9), Color(0xFFEDE9FE))
            }
        "THU" ->
            if (dark) {
                DateBadgePalette(Color(0xFFFBBF24), Color(0x2EFBBF24))
            } else {
                DateBadgePalette(Color(0xFFB45309), Color(0xFFFEF3C7))
            }
        "FRI" ->
            if (dark) {
                DateBadgePalette(Color(0xFFFB7185), Color(0x2EFB7185))
            } else {
                DateBadgePalette(Color(0xFFBE123C), Color(0xFFFFE4E6))
            }
        "SAT" ->
            if (dark) {
                DateBadgePalette(Color(0xFF34D399), Color(0x2E34D399))
            } else {
                DateBadgePalette(Color(0xFF047857), Color(0xFFDDF5EC))
            }
        else ->
            if (dark) {
                DateBadgePalette(Color(0xFFFB923C), Color(0x2EFB923C))
            } else {
                DateBadgePalette(Color(0xFFC2410C), Color(0xFFFFEDD5))
            }
    }

private fun latestEntrySubtitle(
    dayDate: String,
    today: String,
    receipt: StoredReceipt,
): String {
    val datePart = if (dayDate == today) "Today" else formatLogDate(dayDate)
    val detail =
        when {
            receipt.walletKey != null && receipt.kind == "manual" && receipt.walletNoReceipt != true ->
                "Wallet, no receipt"
            receipt.items.isNotEmpty() ->
                "${receipt.items.size} ${if (receipt.items.size == 1) "item" else "items"}"
            !receipt.category.isNullOrBlank() -> receipt.category
            receipt.walletKey != null -> "Wallet"
            else -> "Expense"
        }
    return "$datePart, $detail"
}

private fun receiptLineText(
    line: HomeReceiptLine<StoredReceipt>,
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
