package com.snapspend.app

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
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.ui.LegacyImportErrorScreen
import com.snapspend.app.ui.SnapSpendRoot
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapSpendTheme
import com.snapspend.core.misc.ColorMode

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
        setContent {
            SnapSpendTheme(colorMode = ColorMode.SYSTEM) {
                var state by remember { mutableStateOf<StartupState>(StartupState.Loading) }
                LaunchedEffect(Unit) {
                    state =
                        when (val result = container.initialize()) {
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
}
