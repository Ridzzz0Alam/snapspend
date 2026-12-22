package com.snapspend.app.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.snapspend.app.BuildConfig
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.misc.RELEASE_NOTES
import com.snapspend.core.misc.ReleaseNote

/** The version of the app, and a drop-down per version with what changed (D148). */
@Composable
fun WhatsNewScreen(onBack: () -> Unit) {
    val c = LocalSnapPalette.current
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "What's new", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(title = "This app") {
                SettingsRow(
                    icon = "info",
                    title = "Version ${BuildConfig.VERSION_NAME}",
                    subtitle = "Build ${BuildConfig.VERSION_CODE}",
                )
            }
            SettingsGroup(title = "Changes") {
                RELEASE_NOTES.forEachIndexed { i, note ->
                    if (i > 0) SettingsDivider(plain = true)
                    VersionDropdown(note, openAtFirst = i == 0)
                }
            }
        }
    }
}

@Composable
private fun VersionDropdown(
    note: ReleaseNote,
    openAtFirst: Boolean,
) {
    val c = LocalSnapPalette.current
    var open by rememberSaveable(note.version, note.date) { mutableStateOf(openAtFirst) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val chevronRotation by animateFloatAsState(targetValue = if (open) 180f else 0f, label = "chevron")
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(if (pressed) c.field else Color.Transparent)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                    ) { open = !open }
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                SnapText(text = "Version ${note.version}", color = c.text, fontSize = 15f, fontWeight = 600)
                SnapText(text = formatLogDate(note.date), color = c.muted, fontSize = 12f, lineHeight = 16f)
            }
            MaterialSymbol(
                name = "expand_more",
                tint = c.muted,
                size = 22.dp,
                modifier = Modifier.rotate(chevronRotation),
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (change in note.changes) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.padding(top = 7.dp).size(5.dp).background(c.primary, CircleShape))
                        SnapText(
                            text = change,
                            modifier = Modifier.weight(1f),
                            color = c.text,
                            fontSize = 14f,
                            lineHeight = 20f,
                        )
                    }
                }
            }
        }
    }
}
