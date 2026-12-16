package com.snapspend.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.ColorMode
import com.snapspend.core.misc.parseColorMode
import kotlinx.coroutines.launch

@Composable
fun PlaceholderScreen(title: String) {
    val c = LocalSnapPalette.current
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = title)
        Box(modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenDeveloper: () -> Unit,
    onOpenWallet: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val scope = rememberCoroutineScope()
    val raw by container.preferences.stringFlow(PrefKeys.APP_COLOR_MODE).collectAsStateWithLifecycle(initialValue = null)
    val mode = parseColorMode(raw)
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Settings")
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsGroup(title = "Appearance", plain = true) {
                for ((index, item) in listOf(
                    "System" to ColorMode.SYSTEM,
                    "Light" to ColorMode.LIGHT,
                    "Dark" to ColorMode.DARK,
                ).withIndex()) {
                    if (index > 0) SettingsDivider(plain = true)
                    SettingsRow(
                        title = item.first,
                        selected = mode == item.second,
                        onPress = {
                            scope.launch {
                                container.preferences.setString(PrefKeys.APP_COLOR_MODE, item.second.wire)
                            }
                        },
                    )
                }
            }
            SettingsGroup(title = "Google Wallet") {
                SettingsRow(
                    icon = "wallet",
                    title = "Google Wallet",
                    onPress = onOpenWallet,
                )
            }
            SettingsGroup(title = "Developer") {
                SettingsRow(
                    icon = "code",
                    title = "Developer tools",
                    onPress = onOpenDeveloper,
                )
            }
        }
    }
}
