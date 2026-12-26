package com.snapspend.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.snapspend.app.AppContainer
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.notifications.markShownNotifications
import com.snapspend.app.ui.components.AddSheet
import com.snapspend.app.ui.components.DialogHost
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.ScalePressable
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastHost
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopNotices
import com.snapspend.app.ui.components.glowShadow
import com.snapspend.app.ui.components.kitGradient
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.screens.balance.BalanceCardScreen
import com.snapspend.app.ui.screens.balance.BalanceEntryScreen
import com.snapspend.app.ui.screens.balance.BalanceScreen
import com.snapspend.app.ui.screens.balance.CardEditScreen
import com.snapspend.app.ui.screens.expense.ExpenseNewScreen
import com.snapspend.app.ui.screens.home.HomeScreen
import com.snapspend.app.ui.screens.insights.InsightsScreen
import com.snapspend.app.ui.screens.items.ItemHistoryScreen
import com.snapspend.app.ui.screens.items.ItemsScreen
import com.snapspend.app.ui.screens.log.DailyLogScreen
import com.snapspend.app.ui.screens.notifications.NotificationsScreen
import com.snapspend.app.ui.screens.offline.OfflineScreen
import com.snapspend.app.ui.screens.receipt.ReceiptDetailScreen
import com.snapspend.app.ui.screens.review.ReviewScreen
import com.snapspend.app.ui.screens.settings.BackupSettingsScreen
import com.snapspend.app.ui.screens.settings.CategoriesScreen
import com.snapspend.app.ui.screens.settings.DailyTotalSettingsScreen
import com.snapspend.app.ui.screens.settings.LlmSettingsScreen
import com.snapspend.app.ui.screens.settings.PhotosSettingsScreen
import com.snapspend.app.ui.screens.settings.SettingsHomeScreen
import com.snapspend.app.ui.screens.settings.StoresScreen
import com.snapspend.app.ui.screens.settings.SyncSettingsScreen
import com.snapspend.app.ui.screens.settings.WhatsNewScreen
import com.snapspend.app.ui.screens.transfers.TransfersScreen
import com.snapspend.app.ui.screens.wallet.WalletCloudScreen
import com.snapspend.app.ui.screens.wallet.WalletMatchScreen
import com.snapspend.app.ui.screens.wallet.WalletSettingsScreen
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.misc.needsReceiptKey
import com.snapspend.core.misc.parseColorMode
import com.snapspend.core.receipt.ExpenseMode

private data class TabInfo(
    val route: Any,
    val title: String,
    val icon: String,
)

private val TABS =
    listOf(
        TabInfo(HomeRoute, "Home", "home"),
        TabInfo(LogRoute, "Daily Log", "receipt_long"),
        TabInfo(InsightsRoute, "Analytics", "bar_chart"),
        TabInfo(SettingsRoute, "Settings", "settings"),
    )

@Composable
fun SnapSpendRoot(
    container: AppContainer,
    showSecretsNotice: Boolean,
) {
    val rawMode by container.preferences.stringFlow(PrefKeys.APP_COLOR_MODE).collectAsStateWithLifecycle(initialValue = null)
    val colorMode = parseColorMode(rawMode)
    SnapSpendTheme(colorMode = colorMode) {
        val c = LocalSnapPalette.current
        val navController = rememberNavController()
        var addOpen by remember { mutableStateOf(false) }
        val rootMedia = rememberReceiptMediaController(container)
        LaunchedEffect(container) {
            container.syncService.start()
        }
        LifecycleResumeEffect(container) {
            container.walletImport.setForeground(true)
            container.syncService.setForeground(true)
            onPauseOrDispose {
                container.walletImport.setForeground(false)
                container.syncService.setForeground(false)
            }
        }

        fun dismissToHome() {
            navController.popBackStack(HomeRoute, inclusive = false)
        }

        fun goHome() {
            dismissToHome()
        }

        fun goHomeSaved(
            id: String,
            date: String,
        ) {
            container.homeLaunch.openSaved(id, date)
            dismissToHome()
        }

        fun backOrHome() {
            navController.popBackStack()
        }

        fun showMergedReceipt(receiptId: String) {
            navController.popBackStack()
            navController.popBackStack()
            navController.navigate(ReceiptRoute(receiptId))
        }
        val backStack by navController.currentBackStackEntryAsState()
        val destination = backStack?.destination
        val showBar =
            destination?.hasRoute(HomeRoute::class) == true ||
                destination?.hasRoute(LogRoute::class) == true ||
                destination?.hasRoute(InsightsRoute::class) == true ||
                destination?.hasRoute(SettingsRoute::class) == true ||
                destination?.hasRoute(ItemsRoute::class) == true

        LaunchedEffect(showSecretsNotice) {
            if (container.consumeSecretsNotice(showSecretsNotice)) {
                Dialogs.showAlert("Please enter your AI key again and sign in to Sync in Settings.")
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(c.canvas)) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = c.canvas,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    if (showBar) {
                        BottomBar(
                            navController = navController,
                            onAddClick = { addOpen = true },
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = innerPadding.calculateBottomPadding()),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        enterTransition = { snapEnter() },
                        exitTransition = { snapExit() },
                        popEnterTransition = { snapPopEnter() },
                        popExitTransition = { snapPopExit() },
                    ) {
                        screen<HomeRoute> {
                            HomeScreen(
                                container = container,
                                onOpenReceipt = { id -> navController.navigate(ReceiptRoute(id)) },
                                onOpenTransfers = { month -> navController.navigate(TransfersRoute(month)) },
                                onOpenItems = { navigateTab(navController, ItemsRoute) },
                                onOpenInsights = { navigateTab(navController, InsightsRoute) },
                                onOpenNotifications = { navController.navigate(NotificationsRoute) },
                                onOpenSync = { navController.navigate(SyncSettingsRoute) },
                                onOpenBalance = { navController.navigate(BalanceRoute) },
                                onOpenReview = { jobId -> navController.navigate(ReviewRoute(jobId)) },
                            )
                        }
                        screen<LogRoute> { DailyLogScreen(container) }
                        screen<InsightsRoute> {
                            InsightsScreen(
                                container = container,
                                onOpenHistory = { key -> navController.navigate(ItemHistoryRoute(key)) },
                            )
                        }
                        screen<SettingsRoute> {
                            SettingsHomeScreen(
                                container = container,
                                onOpenLlm = { navController.navigate(SettingsLlmRoute) },
                                onOpenSync = { navController.navigate(SyncSettingsRoute) },
                                onOpenWallet = { navController.navigate(SettingsWalletRoute) },
                                onOpenDailyTotal = { navController.navigate(SettingsDailyTotalRoute) },
                                onOpenCategories = { navController.navigate(SettingsCategoriesRoute) },
                                onOpenStores = { navController.navigate(SettingsStoresRoute) },
                                onOpenPhotos = { navController.navigate(SettingsPhotosRoute) },
                                onOpenBackup = { navController.navigate(SettingsBackupRoute) },
                                onOpenWhatsNew = { navController.navigate(SettingsWhatsNewRoute) },
                                onOpenDeveloper = { navController.navigate(DeveloperRoute) },
                            )
                        }
                        screen<ItemsRoute> {
                            ItemsScreen(
                                container = container,
                                onOpenHistory = { key -> navController.navigate(ItemHistoryRoute(key)) },
                            )
                        }
                        screen<ItemHistoryRoute> { entry ->
                            val route = entry.toRoute<ItemHistoryRoute>()
                            ItemHistoryScreen(
                                container = container,
                                key = route.key,
                                onBack = { backOrHome() },
                            )
                        }
                        screen<NotificationsRoute> {
                            NotificationsScreen(
                                container = container,
                                onBack = { backOrHome() },
                                onOpenReceipt = { id -> navController.navigate(ReceiptRoute(id)) },
                                onHome = { goHome() },
                            )
                        }
                        screen<OfflineRoute> { OfflineScreen(monitor = container.network, onBack = { backOrHome() }) }
                        screen<BalanceRoute> {
                            BalanceScreen(
                                container = container,
                                onBack = { backOrHome() },
                                onOpenCard = { card -> navController.navigate(BalanceCardRoute(card)) },
                                onAddCard = { navController.navigate(CardEditRoute()) },
                                onAddMoney = { navController.navigate(BalanceEntryRoute("add")) },
                            )
                        }
                        screen<BalanceCardRoute> { entry ->
                            BalanceCardScreen(
                                container = container,
                                cardParam = entry.toRoute<BalanceCardRoute>().card,
                                onBack = { backOrHome() },
                                onAddMoney = { card -> navController.navigate(BalanceEntryRoute("add", card)) },
                                onSetBalance = { card, currency ->
                                    navController.navigate(BalanceEntryRoute("set", card, currency?.name))
                                },
                                onEdit = { card -> navController.navigate(CardEditRoute(card)) },
                            )
                        }
                        screen<CardEditRoute> { entry ->
                            CardEditScreen(
                                container = container,
                                cardParam = entry.toRoute<CardEditRoute>().card,
                                onBack = { backOrHome() },
                            )
                        }
                        screen<BalanceEntryRoute> { entry ->
                            val route = entry.toRoute<BalanceEntryRoute>()
                            BalanceEntryScreen(
                                container = container,
                                kindParam = route.kind,
                                cardParam = route.card,
                                currencyParam = route.currency,
                                onBack = { backOrHome() },
                            )
                        }
                        screen<TransfersRoute> { entry ->
                            val route = entry.toRoute<TransfersRoute>()
                            TransfersScreen(
                                container = container,
                                initialMonth = route.month,
                                onBack = { backOrHome() },
                                onOpenReceipt = { id -> navController.navigate(ReceiptRoute(id)) },
                                onAddTransfer = { navController.navigate(ExpenseNewRoute("transfer")) },
                            )
                        }
                        screen<ExpenseNewRoute> { entry ->
                            val route = entry.toRoute<ExpenseNewRoute>()
                            ExpenseNewScreen(
                                container = container,
                                modeParam = route.mode,
                                onBack = { backOrHome() },
                                onSaved = { id, date, mode ->
                                    if (mode == ExpenseMode.TRANSFER) {
                                        navController.navigate(TransfersRoute(date.take(7))) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                inclusive = false
                                            }
                                            launchSingleTop = true
                                        }
                                    } else {
                                        goHomeSaved(id, date)
                                    }
                                },
                            )
                        }
                        screen<ReceiptRoute> { entry ->
                            val route = entry.toRoute<ReceiptRoute>()
                            ReceiptDetailScreen(
                                container = container,
                                id = route.id,
                                onBack = { backOrHome() },
                                onHome = { goHome() },
                                onOpenWalletCloud = { id -> navController.navigate(WalletCloudRoute(id)) },
                                onOpenWalletMatch = { id -> navController.navigate(WalletMatchRoute(id)) },
                            )
                        }
                        screen<ReviewRoute> { entry ->
                            val route = entry.toRoute<ReviewRoute>()
                            ReviewScreen(
                                container = container,
                                jobId = route.jobId,
                                onBack = { backOrHome() },
                                onSaved = { id, date -> goHomeSaved(id, date) },
                            )
                        }
                        screen<SettingsLlmRoute> {
                            LlmSettingsScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsCategoriesRoute> {
                            CategoriesScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsStoresRoute> {
                            StoresScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsPhotosRoute> {
                            PhotosSettingsScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsWhatsNewRoute> {
                            WhatsNewScreen(onBack = { backOrHome() })
                        }
                        screen<SettingsBackupRoute> {
                            BackupSettingsScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsDailyTotalRoute> {
                            DailyTotalSettingsScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SyncSettingsRoute> {
                            SyncSettingsScreen(container = container, onBack = { backOrHome() })
                        }
                        screen<SettingsWalletRoute> {
                            WalletSettingsScreen(
                                container = container,
                                onBack = { backOrHome() },
                                onOpenReceipt = { id -> navController.navigate(ReceiptRoute(id)) },
                            )
                        }
                        screen<WalletCloudRoute> { entry ->
                            val route = entry.toRoute<WalletCloudRoute>()
                            WalletCloudScreen(
                                container = container,
                                id = route.id,
                                onBack = { backOrHome() },
                                onMatched = { _, receiptId -> showMergedReceipt(receiptId) },
                            )
                        }
                        screen<WalletMatchRoute> { entry ->
                            val route = entry.toRoute<WalletMatchRoute>()
                            WalletMatchScreen(
                                container = container,
                                id = route.id,
                                onBack = { backOrHome() },
                                onMatched = { _, receiptId -> showMergedReceipt(receiptId) },
                            )
                        }
                        screen<DeveloperRoute> {
                            DevDataScreen(container = container, onBack = { backOrHome() })
                        }
                    }
                    // Below the NavHost, which must exist before it can open a screen.
                    val tapped by container.homeLaunch.receipt.collectAsStateWithLifecycle()
                    LaunchedEffect(tapped) {
                        val id = tapped ?: return@LaunchedEffect
                        container.homeLaunch.consumeReceipt()
                        navController.navigate(ReceiptRoute(id)) { launchSingleTop = true }
                        markShownNotifications(container.preferences, listOf(needsReceiptKey(id)))
                    }
                }
            }
            AddSheet(
                visible = addOpen,
                onClose = { addOpen = false },
                onScan = {
                    navigateTab(navController, HomeRoute)
                    rootMedia.scan(null) { message -> showToast(message, ToastTone.WARN) }
                },
                onGallery = {
                    navigateTab(navController, HomeRoute)
                    rootMedia.galleryBatch()
                },
                onAddExpense = { navController.navigate(ExpenseNewRoute()) },
                onAddMoney = { navController.navigate(BalanceEntryRoute("add")) },
            )
            TopNotices(
                container = container,
                offlineAllowed = destination?.hasRoute(OfflineRoute::class) != true,
                notificationsAllowed = showBar,
                onOpenOffline = { navController.navigate(OfflineRoute) { launchSingleTop = true } },
                onOpenNotifications = { navController.navigate(NotificationsRoute) { launchSingleTop = true } },
            )
            DialogHost()
            ToastHost()
        }
    }
}

private fun navigateTab(
    navController: NavHostController,
    route: Any,
) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(
    navController: NavHostController,
    onAddClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxWidth().background(c.navBg)) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(c.border)
                    .align(Alignment.TopCenter),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .padding(bottom = 6.dp + bottomInset)
                    .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TABS.take(2).forEach { tab ->
                BottomTab(
                    tab = tab,
                    focused = destination?.hasRoute(tab.route::class) == true,
                    modifier = Modifier.weight(1f),
                    onClick = { navigateTab(navController, tab.route) },
                )
            }
            Box(
                modifier = Modifier.width(76.dp).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                val shape = CircleShape
                ScalePressable(
                    onClick = onAddClick,
                    scaleTo = 0.92f,
                    haptic = true,
                    role = Role.Button,
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            // RN `marginTop: -26` on a centred item in the 56 dp row: the margin
                            // shrinks the box being centred, so the button rises by half of it.
                            .offset(y = (-13).dp)
                            .size(54.dp)
                            .semantics {
                                contentDescription = "Add. Scan receipt, from gallery, add expense or add money"
                            },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(54.dp)
                                .glowShadow(c, shape)
                                .kitGradient(c.gradient, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        MaterialSymbol(
                            name = "add",
                            tint = c.onPrimary,
                            size = 26.dp,
                        )
                    }
                }
            }
            TABS.drop(2).forEach { tab ->
                BottomTab(
                    tab = tab,
                    focused = destination?.hasRoute(tab.route::class) == true,
                    modifier = Modifier.weight(1f),
                    onClick = { navigateTab(navController, tab.route) },
                )
            }
        }
    }
}

@Composable
private fun BottomTab(
    tab: TabInfo,
    focused: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val color = if (focused) c.link else c.faint
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clickable(role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = tab.title },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MaterialSymbol(
            name = tab.icon,
            tint = color,
            size = 26.dp,
        )
        SnapText(
            text = tab.title,
            modifier = Modifier.padding(top = 2.dp),
            color = color,
            fontSize = 11f,
            fontWeight = 500,
            lineHeight = 14f,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
