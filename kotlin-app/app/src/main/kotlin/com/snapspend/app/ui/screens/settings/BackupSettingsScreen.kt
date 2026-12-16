package com.snapspend.app.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.media.FileResult
import com.snapspend.app.media.exportBackup
import com.snapspend.app.media.exportExcel
import com.snapspend.app.media.importBackupFromUri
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
import kotlinx.coroutines.launch

@Composable
fun BackupSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = container.database
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<FileResult?>(null) }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                busy = "import"
                result = null
                scope.launch {
                    try {
                        result =
                            importBackupFromUri(context, db, uri) {
                                container.syncService.syncNow()
                            }
                    } finally {
                        busy = null
                    }
                }
            }
        }

    fun run(
        kind: String,
        task: suspend () -> FileResult,
    ) {
        busy = kind
        result = null
        scope.launch {
            try {
                result = task()
            } finally {
                busy = null
            }
        }
    }

    fun confirmImport() {
        Dialogs.showAlert(
            title = "Import a backup?",
            message =
                "Expenses in the file are merged with the ones on this phone. New ones are added, and an " +
                    "expense is replaced only if the file has a newer version. Nothing on this phone is " +
                    "deleted unless it was deleted in the backup.",
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Choose file") {
                        picker.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                ),
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Backup & export", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(
                title = "Export",
                footer = "An .xlsx file with an Items sheet and a Receipts sheet. Opens in Google Sheets or Excel.",
            ) {
                SettingsRow(
                    icon = "table_chart",
                    title = "Export to Excel",
                    subtitle = "Share or save a spreadsheet",
                    chevron = false,
                    busy = busy == "excel",
                    disabled = busy != null && busy != "excel",
                    onPress = { run("excel") { exportExcel(context, db) } },
                )
            }
            SettingsGroup(
                title = "Backup",
                footer =
                    "The backup holds all receipts, items, categories and store names (not the photos). " +
                        "Save it to Google Drive or your files; import it on this or another phone to merge.",
            ) {
                SettingsRow(
                    icon = "backup",
                    title = "Back up now",
                    subtitle = "Save a JSON backup file",
                    chevron = false,
                    busy = busy == "backup",
                    disabled = busy != null && busy != "backup",
                    onPress = { run("backup") { exportBackup(context, db) } },
                )
                SettingsDivider()
                SettingsRow(
                    icon = "restore",
                    title = "Import backup",
                    subtitle = "Merge a backup file into this phone",
                    chevron = false,
                    busy = busy == "import",
                    disabled = busy != null && busy != "import",
                    onPress = ::confirmImport,
                )
            }
            result?.let { r ->
                Banner(
                    tone = if (r.ok) BannerTone.OK else BannerTone.ERROR,
                    text = r.message,
                )
            }
        }
    }
}
