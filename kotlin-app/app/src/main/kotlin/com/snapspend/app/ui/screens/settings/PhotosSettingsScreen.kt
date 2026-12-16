package com.snapspend.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.media.applyRetention
import com.snapspend.app.media.getRetention
import com.snapspend.app.media.photoStorageBytes
import com.snapspend.app.media.previewRetention
import com.snapspend.app.media.setRetention
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.misc.RETENTION_LABELS
import com.snapspend.core.misc.RETENTION_OPTIONS
import com.snapspend.core.misc.Retention
import com.snapspend.core.misc.formatBytes
import com.snapspend.core.misc.isStricter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun receiptsText(n: Int): String = "$n receipt${if (n == 1) "" else "s"}"

private fun subtitleFor(option: Retention): String =
    when (option) {
        Retention.NEVER -> "Keep every photo"
        Retention.ONE_MONTH -> "Delete photos of receipts older than 1 month"
        Retention.THREE_MONTHS -> "Delete photos of receipts older than 3 months"
        Retention.SIX_MONTHS -> "Delete photos of receipts older than 6 months"
        Retention.ONE_YEAR -> "Delete photos of receipts older than 1 year"
    }

@Composable
fun PhotosSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = container.database
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    var option by remember { mutableStateOf<Retention?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { option = getRetention(container.preferences) }
    val bytes by
        produceState(initialValue = 0L, version, tick) {
            value = withContext(Dispatchers.IO) { photoStorageBytes(context) }
        }

    fun commit(to: Retention) {
        scope.launch {
            setRetention(container.preferences, to)
            option = to
            val n = applyRetention(context, db, container.preferences, to)
            tick++
            message = if (n > 0) "Deleted the photos of ${receiptsText(n)}." else null
        }
    }

    fun choose(to: Retention) {
        val current = option ?: return
        if (to == current) return
        message = null
        if (!isStricter(current, to)) {
            commit(to)
            return
        }
        scope.launch {
            val preview = previewRetention(db, to)
            if (preview.receipts == 0) {
                commit(to)
                return@launch
            }
            val cutoff = preview.cutoff ?: return@launch
            Dialogs.showAlert(
                title = "Delete old photos?",
                message =
                    "The photos of ${receiptsText(preview.receipts)} dated before ${formatLogDate(cutoff)} " +
                        "(${formatBytes(preview.bytes.toDouble())}) will be deleted now, and older photos from then on. " +
                        "The receipts, items and totals stay.",
                buttons =
                    listOf(
                        AlertButton("Cancel", AlertButtonStyle.CANCEL),
                        AlertButton("Delete photos", AlertButtonStyle.DESTRUCTIVE) { commit(to) },
                    ),
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Receipt photos", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(title = "Storage") {
                SettingsRow(
                    icon = "photo_library",
                    title = formatBytes(bytes.toDouble()),
                    subtitle = "Used by receipt photos on this phone",
                )
            }
            SettingsGroup(
                plain = true,
                title = "Delete old photos",
                footer =
                    "Age is by the receipt's date. Only photos are deleted; receipts, items and totals are " +
                        "always kept. Photos are not in the backup.",
            ) {
                val selected = option
                RETENTION_OPTIONS.forEachIndexed { index, o ->
                    if (index > 0) SettingsDivider(plain = true)
                    SettingsRow(
                        title = RETENTION_LABELS[o] ?: o.label,
                        subtitle = subtitleFor(o),
                        selected = o == selected,
                        onPress = { choose(o) },
                    )
                }
            }
            message?.let { Banner(tone = BannerTone.OK, text = it) }
        }
    }
}
