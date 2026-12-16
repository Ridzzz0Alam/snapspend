package com.snapspend.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
    showSecretsNotice: Boolean = false,
) {
    var counts by remember { mutableStateOf<TableCounts?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh) {
        counts = withContext(Dispatchers.IO) { loadCounts(container.database) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
        ) {
            Text("Snap Spend", style = MaterialTheme.typography.headlineMedium)
            if (showSecretsNotice) {
                Text("Please enter your AI key again and sign in to Sync in Settings.")
            }
            Text("Developer data", style = MaterialTheme.typography.titleMedium)
            val current = counts
            if (current == null) {
                Text("Loading")
            } else {
                Text("${current.liveExpenses} expenses stored")
                Text("Live, not deleted")
                Text("Table row counts")
                Text("receipts ${current.receipts}")
                Text("items ${current.items}")
                Text("adjustments ${current.adjustments}")
                Text("store_aliases ${current.storeAliases}")
                Text("categories ${current.categories}")
                Text("sync_state ${current.syncState}")
                Text("photo_uploads ${current.photoUploads}")
                Text("balance_entries ${current.balanceEntries}")
            }
            Text("Sample data")
            Text(
                "Sample expenses are the SPEC §6 golden-test data, tagged “$SEED_NOTE”. " +
                    "Clearing never touches real expenses.",
            )
            Button(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { seedSampleData(container.database) }
                        refresh++
                    }
                },
            ) {
                Text("Load sample data")
            }
            Button(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { clearSampleData(container.database) }
                        refresh++
                    }
                },
            ) {
                Text("Clear sample data")
            }
        }
    }
}
