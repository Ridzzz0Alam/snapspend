package com.snapspend.app.ui.screens.log

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.misc.FontFamilyNames
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.DateRange
import com.snapspend.core.totals.RANGE_PRESETS
import com.snapspend.core.totals.formatRange
import kotlinx.coroutines.delay

@Composable
fun DailyLogScreen(container: AppContainer) {
    val vm: DailyLogViewModel = appViewModel { DailyLogViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(2000)
        copied = false
    }

    if (current == null) {
        Box(modifier = Modifier.fillMaxSize().background(c.canvas))
        return
    }

    fun pickDate(which: String) {
        val value = if (which == "from") current.custom.from else current.custom.to
        Dialogs.openDatePicker(
            DatePickerOptions(
                value = value,
                max = current.today,
                title = if (which == "from") "From" else "To",
                onPick = { iso ->
                    if (which == "from") vm.setCustomFrom(iso) else vm.setCustomTo(iso)
                },
            ),
        )
    }

    fun copy() {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("daily log", current.text))
        copied = true
        showToast("Copied daily log", ToastTone.OK)
    }

    fun share() {
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, current.text)
            }
        context.startActivity(Intent.createChooser(intent, null))
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(
            title = "Daily Log",
            right = {
                SnapText(
                    text = formatFt(current.total),
                    modifier = Modifier.widthIn(max = 150.dp),
                    color = c.link,
                    fontSize = 15f,
                    fontWeight = 600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (preset in RANGE_PRESETS) {
                    val selected = current.choice is RangeChoice.Preset && current.choice.preset == preset.key
                    ChoiceChip(
                        label = preset.label,
                        selected = selected,
                        c = c,
                        onClick = { vm.selectPreset(preset.key) },
                    )
                }
                ChoiceChip(
                    label = "Custom",
                    selected = current.choice is RangeChoice.Custom,
                    c = c,
                    onClick = { vm.selectCustom(current.range) },
                )
            }
            if (current.choice is RangeChoice.Custom) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SnapButton(
                        label = "From ${formatRange(DateRange(current.custom.from, current.custom.from))}",
                        onClick = { pickDate("from") },
                        kind = ButtonKind.SECONDARY,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "To ${formatRange(DateRange(current.custom.to, current.custom.to))}",
                        onClick = { pickDate("to") },
                        kind = ButtonKind.SECONDARY,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SnapText(
                            text = formatRange(current.range),
                            color = c.text,
                            fontSize = 15f,
                            fontWeight = 600,
                        )
                        SnapText(
                            text =
                                "${current.receiptCount} expense${if (current.receiptCount == 1) "" else "s"}",
                            color = c.muted,
                            fontSize = 13f,
                        )
                    }
                    SnapText(
                        text = formatFt(current.total),
                        color = c.link,
                        fontSize = 16f,
                        fontWeight = 700,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(c.border),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SnapText(
                        text = "Include GRAND TOTAL",
                        color = c.text,
                        fontSize = 14f,
                        fontWeight = 500,
                    )
                    Switch(
                        checked = current.grandTotal,
                        onCheckedChange = { vm.setGrandTotal(it) },
                        modifier = Modifier.semantics { contentDescription = "Include GRAND TOTAL" },
                        colors =
                            SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                uncheckedThumbColor = Color.White,
                                checkedTrackColor = c.primary,
                                uncheckedTrackColor = c.border,
                            ),
                    )
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(20.dp))
                        .defaultMinSize(minHeight = 140.dp)
                        .padding(16.dp),
            ) {
                if (current.text.isNotEmpty()) {
                    SnapText(
                        text = current.text,
                        color = c.text,
                        fontSize = 12.5f,
                        fontFamily = FontFamilyNames.MONO,
                        lineHeight = 19f,
                        selectable = true,
                    )
                } else {
                    SnapText(
                        text = "No expenses in this range.",
                        color = c.muted,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SnapButton(
                    label = if (copied) "Copied" else "Copy",
                    onClick = ::copy,
                    disabled = current.text.isEmpty(),
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "Share",
                    onClick = ::share,
                    kind = ButtonKind.SECONDARY,
                    disabled = current.text.isEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    c: com.snapspend.app.ui.theme.SnapPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            Modifier
                .height(38.dp)
                .clip(shape)
                .background(if (selected) c.primary else c.card)
                .let { base ->
                    if (selected) base else base.border(1.dp, c.inputBorder, shape)
                }.clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnapText(
            text = label,
            color = if (selected) c.onPrimary else c.text,
            fontSize = 13f,
            fontWeight = 600,
        )
    }
}
