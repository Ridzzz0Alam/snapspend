package com.snapspend.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.BuildConfig
import com.snapspend.app.dailytotal.getDailyTotalSettings
import com.snapspend.app.data.getProvider
import com.snapspend.app.data.getProviderConfig
import com.snapspend.app.data.listNeedsReceipt
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.media.getRetention
import com.snapspend.app.media.photoStorageBytes
import com.snapspend.app.sync.SyncState
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.ScalePressable
import com.snapspend.app.ui.components.Segmented
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.rememberNow
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.wallet.hasNotificationAccess
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.providerInfo
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.misc.Retention
import com.snapspend.core.misc.formatBytes
import com.snapspend.core.misc.parseColorMode
import com.snapspend.core.sync.formatLastSynced
import com.snapspend.core.totals.formatClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SummaryLine(
    val text: String,
    val tone: String,
)

private fun plural(
    n: Int,
    one: String,
    many: String = "${one}s",
): String = "$n ${if (n == 1) one else many}"

@Composable
fun SettingsHomeScreen(
    container: AppContainer,
    onOpenLlm: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenWallet: () -> Unit,
    onOpenDailyTotal: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenStores: () -> Unit,
    onOpenPhotos: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onOpenDeveloper: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = container.database
    val raw by container.preferences.stringFlow(PrefKeys.APP_COLOR_MODE).collectAsStateWithLifecycle(initialValue = null)
    val mode = parseColorMode(raw)
    val categories by db.categoryDao().namesFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val aliases by db.storeAliasDao().allOrderedFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val sync by container.syncService.state.collectAsStateWithLifecycle(initialValue = SyncState())
    val now = rememberNow()

    var gemini by remember { mutableStateOf<SummaryLine?>(null) }
    var photos by remember { mutableStateOf("") }
    var wallet by remember { mutableStateOf(SummaryLine("", "muted")) }
    var dailyTotal by remember { mutableStateOf(SummaryLine("", "muted")) }
    var dailyOn by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            val retention = getRetention(container.preferences)
            val bytes = withContext(Dispatchers.IO) { photoStorageBytes(context) }
            photos =
                "${
                    if (retention == Retention.NEVER) "Keep forever" else "Delete after ${retention.label}"
                }, ${formatBytes(bytes.toDouble())}"
            val needs =
                withContext(Dispatchers.IO) {
                    try {
                        listNeedsReceipt(db).size
                    } catch (_: Exception) {
                        0
                    }
                }
            if (!hasNotificationAccess(context)) {
                wallet = SummaryLine("Off. Tap to switch on", "warn")
            } else if (needs > 0) {
                wallet = SummaryLine("${plural(needs, "payment")} need a receipt", "warn")
            } else {
                wallet = SummaryLine("Every payment has its receipt", "ok")
            }
            val daily = getDailyTotalSettings(context)
            if (daily.enabled) {
                dailyTotal = SummaryLine("Every day at ${formatClock(daily.hour, daily.minute)}", "ok")
                dailyOn = true
            } else {
                dailyTotal = SummaryLine("Off", "muted")
                dailyOn = false
            }
            val provider = getProvider(container.preferences)
            val config = getProviderConfig(container.preferences, container.secretStore, provider)
            val who = providerInfo(provider).label
            val ok = config.apiKey != null || provider == AiProvider.OLLAMA
            gemini =
                if (ok) {
                    SummaryLine("$who, ${config.model}", "ok")
                } else {
                    SummaryLine("$who, no API key", "warn")
                }
        }
    }

    LifecycleResumeEffect(container) {
        refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { refresh() }

    val syncSummary =
        when {
            !sync.signedIn -> "Off. Tap to sign in"
            sync.running -> "Syncing…"
            sync.lastError != null -> "Problem. ${sync.lastError}"
            else -> formatLastSynced(sync.lastSyncedAt, now)
        }
    val syncTone =
        when {
            !sync.signedIn -> "muted"
            sync.lastError != null -> "warn"
            sync.running -> "muted"
            else -> "ok"
        }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(
            title = "Settings",
            right = {
                ScalePressable(
                    onClick = onOpenWhatsNew,
                    haptic = true,
                    modifier =
                        Modifier.semantics {
                            contentDescription = "Version ${BuildConfig.VERSION_NAME}. See what's new"
                        },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .background(c.field, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        SnapText(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = c.muted,
                            fontSize = 12f,
                            fontWeight = 600,
                        )
                    }
                }
            },
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SnapText(
                text = "APPEARANCE",
                modifier = Modifier.padding(start = 4.dp),
                color = c.muted,
                fontSize = 11f,
                fontWeight = 600,
                letterSpacing = 0.6f,
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(c.card, RoundedCornerShape(16.dp))
                        .padding(6.dp),
            ) {
                Segmented(
                    options = listOf(ColorMode.SYSTEM, ColorMode.LIGHT, ColorMode.DARK),
                    value = mode,
                    onChange = { next ->
                        scope.launch {
                            container.preferences.setString(PrefKeys.APP_COLOR_MODE, next.wire)
                            showToast(
                                "${next.wire.replaceFirstChar { it.uppercase() }} mode",
                                ToastTone.OK,
                            )
                        }
                    },
                    label = {
                        when (it) {
                            ColorMode.SYSTEM -> "System"
                            ColorMode.LIGHT -> "Light"
                            ColorMode.DARK -> "Dark"
                        }
                    },
                )
            }

            SnapText(
                text = "SMART FEATURES",
                // Old style: marginTop 4 on top of the 14 dp gap.
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                color = c.muted,
                fontSize = 11f,
                fontWeight = 600,
                letterSpacing = 0.6f,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FeatureTile(
                        icon = "neurology",
                        title = "LLM API",
                        subtitle = gemini?.text ?: "Loading…",
                        tone = gemini?.tone ?: "muted",
                        onPress = onOpenLlm,
                        modifier = Modifier.weight(1f),
                    )
                    FeatureTile(
                        icon = "sync",
                        title = "Cloud sync",
                        subtitle = syncSummary,
                        tone = syncTone,
                        onPress = onOpenSync,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FeatureTile(
                        icon = "contactless",
                        title = "Google Wallet",
                        subtitle = wallet.text.ifEmpty { "Loading…" },
                        tone = wallet.tone,
                        onPress = onOpenWallet,
                        modifier = Modifier.weight(1f),
                    )
                    FeatureTile(
                        icon = "notifications",
                        title = "Daily total",
                        subtitle = dailyTotal.text.ifEmpty { "Off" },
                        tone = if (dailyOn) "ok" else "muted",
                        onPress = onOpenDailyTotal,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            SettingsGroup(title = "Organize") {
                SettingsRow(
                    icon = "category",
                    title = "Categories",
                    subtitle = plural(categories.size, "category", "categories"),
                    onPress = onOpenCategories,
                )
                SettingsDivider()
                SettingsRow(
                    icon = "storefront",
                    title = "Store names",
                    subtitle = plural(aliases.size, "store name"),
                    onPress = onOpenStores,
                )
            }

            SettingsGroup(title = "Data & Storage") {
                SettingsRow(
                    icon = "photo_library",
                    title = "Receipt photos",
                    subtitle = photos,
                    onPress = onOpenPhotos,
                )
                SettingsDivider()
                SettingsRow(
                    icon = "backup",
                    title = "Backup & export",
                    subtitle = "Excel export, backup and import",
                    onPress = onOpenBackup,
                )
            }

            SettingsGroup(title = "About") {
                SettingsRow(
                    icon = "info",
                    title = "Version ${BuildConfig.VERSION_NAME}",
                    subtitle = "See what's new",
                    onPress = onOpenWhatsNew,
                )
            }

            if (BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "preview") {
                SettingsGroup(title = "Developer") {
                    SettingsRow(
                        icon = "code",
                        title = "Developer tools",
                        subtitle = "Sample data (development builds only)",
                        onPress = onOpenDeveloper,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureTile(
    icon: String,
    title: String,
    subtitle: String,
    tone: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    val iconColor =
        when (tone) {
            "warn" -> c.warn
            "ok" -> c.ok
            else -> c.onPrimarySoft
        }
    val iconBg =
        when (tone) {
            "warn" -> c.warnBg
            "ok" -> c.okBg
            else -> c.primarySoft
        }
    val subColor = if (tone == "warn") c.warn else c.muted
    ScalePressable(
        onClick = onPress,
        haptic = true,
        modifier = modifier,
        contentAlignment = Alignment.TopStart,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 110.dp)
                    .cardSurface(c, RoundedCornerShape(18.dp))
                    .semantics { contentDescription = "$title. $subtitle" }
                    .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        // Old `tileIcon`: marginBottom 2.
                        .padding(bottom = 2.dp)
                        .size(36.dp)
                        .background(iconBg, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                MaterialSymbol(name = icon, tint = iconColor, size = 19.dp)
            }
            SnapText(
                text = title,
                color = c.text,
                fontSize = 14f,
                fontWeight = 700,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnapText(
                text = subtitle,
                color = subColor,
                fontSize = 12f,
                lineHeight = 16f,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
