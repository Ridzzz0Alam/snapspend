package com.snapspend.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.ui.DevDataScreen
import com.snapspend.app.ui.LegacyImportErrorScreen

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
        setTheme(R.style.Theme_SnapSpend)
        super.onCreate(savedInstanceState)
        val container = (application as SnapSpendApp).container
        setContent {
            MaterialTheme {
                var state by remember { mutableStateOf<StartupState>(StartupState.Loading) }
                LaunchedEffect(Unit) {
                    state =
                        when (val result = container.initialize()) {
                            is LegacyImportResult.Failed -> StartupState.Failed(result.detail)
                            is LegacyImportResult.Imported -> StartupState.Ready(showSecretsNotice = true)
                            LegacyImportResult.NotNeeded -> StartupState.Ready(showSecretsNotice = false)
                        }
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    when (val current = state) {
                        StartupState.Loading ->
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Snap Spend")
                            }
                        is StartupState.Ready -> DevDataScreen(container, current.showSecretsNotice)
                        is StartupState.Failed -> LegacyImportErrorScreen(current.detail)
                    }
                }
            }
        }
    }
}
