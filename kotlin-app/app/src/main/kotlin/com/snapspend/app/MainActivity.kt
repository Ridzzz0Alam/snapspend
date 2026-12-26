package com.snapspend.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import com.snapspend.app.dailytotal.DailyTotalScheduler
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.media.applyRetention
import com.snapspend.app.sync.SyncWorker
import com.snapspend.app.ui.LegacyImportErrorScreen
import com.snapspend.app.ui.SnapSpendRoot
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.app.wallet.ReceiptReminder
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.receipt.validIsoDate

private sealed interface StartupState {
    data object Loading : StartupState

    data class Ready(
        val showSecretsNotice: Boolean,
    ) : StartupState

    data class Failed(
        val detail: String,
    ) : StartupState
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        setTheme(R.style.Theme_SnapSpend)
        super.onCreate(savedInstanceState)
        val container = (application as SnapSpendApp).container
        // Turning the phone starts the activity again with the same intent.
        if (savedInstanceState == null) handleLaunchIntent(container, intent)
        setContent {
            SnapSpendTheme(colorMode = ColorMode.SYSTEM) {
                var state by remember { mutableStateOf<StartupState>(StartupState.Loading) }
                LaunchedEffect(Unit) {
                    val result = container.initialize()
                    if (result !is LegacyImportResult.Failed) {
                        startDailyTotal(container)
                        SyncWorker.schedule(this@MainActivity)
                        ReceiptReminder.schedule(this@MainActivity)
                        applyRetention(this@MainActivity, container.database, container.preferences)
                    }
                    state =
                        when (result) {
                            is LegacyImportResult.Failed -> StartupState.Failed(result.detail)
                            is LegacyImportResult.Imported -> StartupState.Ready(showSecretsNotice = true)
                            LegacyImportResult.NotNeeded -> StartupState.Ready(showSecretsNotice = false)
                        }
                }
                when (val current = state) {
                    StartupState.Loading -> {
                        val c = LocalSnapPalette.current
                        Box(
                            modifier = Modifier.fillMaxSize().background(c.canvas),
                            contentAlignment = Alignment.Center,
                        ) {
                            SnapText(
                                text = "Snap Spend",
                                color = c.text,
                                fontSize = 24f,
                                fontWeight = 700,
                            )
                        }
                    }
                    is StartupState.Ready ->
                        SnapSpendRoot(container, current.showSecretsNotice)
                    is StartupState.Failed ->
                        LegacyImportErrorScreen(current.detail)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent((application as SnapSpendApp).container, intent)
    }

    private fun handleLaunchIntent(
        container: AppContainer,
        intent: Intent?,
    ) {
        val data = intent?.data ?: return
        if (data.scheme != "snapspend") return
        val receipt = data.getQueryParameter("receipt")
        if (receipt != null && Regex("^[\\w-]{1,64}$").matches(receipt)) {
            container.homeLaunch.openReceipt(receipt)
            return
        }
        val day = data.getQueryParameter("day") ?: return
        if (!validIsoDate(day)) return
        container.homeLaunch.openDay(day)
    }

    private suspend fun startDailyTotal(container: AppContainer) {
        DailyTotalScheduler.schedule(this)
        if (Build.VERSION.SDK_INT < 33) return
        if (!DailyTotalScheduler.read(this).enabled) return
        val asked = container.preferences.getString(PrefKeys.DAILY_TOTAL_PERMISSION_ASKED)
        if (asked != null) return
        container.preferences.setString(PrefKeys.DAILY_TOTAL_PERMISSION_ASKED, "1")
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                2330,
            )
        }
    }
}
