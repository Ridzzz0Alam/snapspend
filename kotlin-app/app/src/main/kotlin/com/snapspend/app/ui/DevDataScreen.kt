package com.snapspend.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.SEED_NOTE
import com.snapspend.app.data.clearSampleData
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.seedSampleData
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TableCounts(
    val liveExpenses: Int,
    val receipts: Int,
    val items: Int,
    val adjustments: Int,
    val storeAliases: Int,
    val categories: Int,
    val syncState: Int,
    val photoUploads: Int,
    val balanceEntries: Int,
)

private fun loadCounts(db: SnapSpendDatabase): TableCounts =
    TableCounts(
        liveExpenses = db.receiptDao().liveCount(),
        receipts = db.receiptDao().totalCount(),
        items = db.itemDao().count(),
        adjustments = db.adjustmentDao().count(),
        storeAliases = db.storeAliasDao().count(),
        categories = db.categoryDao().count(),
        syncState = db.syncStateDao().count(),
        photoUploads = db.photoUploadDao().count(),
        balanceEntries = db.balanceEntryDao().count(),
    )

@Composable
fun DevDataScreen(
    container: AppContainer,
    onBack: () -> Unit,
    showSecretsNotice: Boolean = false,
) {
    val c = LocalSnapPalette.current
    var counts by remember { mutableStateOf<TableCounts?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh) {
        counts = withContext(Dispatchers.IO) { loadCounts(container.database) }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Developer tools", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showSecretsNotice) {
                Banner(
                    tone = BannerTone.WARN,
                    text = "Please enter your AI key again and sign in to Sync in Settings.",
                )
            }
            SnapText(text = "Developer data", color = c.text, fontSize = 16f, fontWeight = 600)
            val current = counts
            if (current == null) {
                SnapText(text = "Loading", color = c.muted)
            } else {
                SnapText(text = "${current.liveExpenses} expenses stored", color = c.text)
                SnapText(text = "Live, not deleted", color = c.muted, fontSize = 12f)
                SnapText(text = "Table row counts", color = c.text, fontSize = 14f, fontWeight = 600)
                for (
                line in
                listOf(
                    "receipts ${current.receipts}",
                    "items ${current.items}",
                    "adjustments ${current.adjustments}",
                    "store_aliases ${current.storeAliases}",
                    "categories ${current.categories}",
                    "sync_state ${current.syncState}",
                    "photo_uploads ${current.photoUploads}",
                    "balance_entries ${current.balanceEntries}",
                )
                ) {
                    SnapText(text = line, color = c.text, fontFamily = "mono")
                }
            }
            SnapText(text = "Sample data", color = c.text, fontSize = 16f, fontWeight = 600)
            SnapText(
                text =
                    "Sample expenses are the SPEC §6 golden-test data, tagged “$SEED_NOTE”. " +
                        "Clearing never touches real expenses.",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 18f,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SnapButton(
                    label = "Load sample data",
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { seedSampleData(container.database) }
                            refresh++
                        }
                    },
                )
                SnapButton(
                    label = "Clear sample data",
                    kind = ButtonKind.SECONDARY,
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { clearSampleData(container.database) }
                            refresh++
                        }
                    },
                )
            }
        }
    }
}
