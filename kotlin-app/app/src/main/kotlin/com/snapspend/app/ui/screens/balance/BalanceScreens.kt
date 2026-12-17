package com.snapspend.app.ui.screens.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.db.BalanceEntryEntity
import com.snapspend.app.data.deleteBalanceEntry
import com.snapspend.app.data.getBalance
import com.snapspend.app.data.listBalanceEntries
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.HeroBackdrop
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TimePickerOptions
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.localMoment
import com.snapspend.core.balance.parseForints
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.formatClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class BalanceUiState(
    val summary: BalanceSummary?,
    val entries: List<BalanceEntryEntity>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BalanceViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val db = container.database
    private val trigger =
        combine(
            db.receiptDao().liveVersionFlow(),
            db.balanceEntryDao().versionFlow(),
        ) { _, _ -> 1 }

    val state: StateFlow<BalanceUiState?> =
        trigger
            .mapLatest {
                withContext(Dispatchers.IO) {
                    BalanceUiState(
                        summary = getBalance(db),
                        entries = listBalanceEntries(db),
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun deleteEntry(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { deleteBalanceEntry(db, id) }
        }
    }
}

private fun pad(n: Int): String = n.toString().padStart(2, '0')

private fun whenText(at: Long): String {
    val dateTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
    return "${formatLogDate(dateTime.toLocalDate().toString())} at ${pad(dateTime.hour)}:${pad(dateTime.minute)}"
}

@Composable
fun BalanceScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onAddMoney: () -> Unit,
    onSetBalance: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: BalanceViewModel = appViewModel { BalanceViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val current = state
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Main balance", onBack = onBack)
        if (current == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        } else {
            val summary = current.summary
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                        .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val shape = RoundedCornerShape(18.dp)
                val borderColor = c.heroBorder
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .drawBehind {
                                drawRect(
                                    Brush.linearGradient(
                                        colors = c.heroGradient,
                                        start = Offset(0f, 0f),
                                        end = Offset(size.width, size.height),
                                    ),
                                )
                            }.then(
                                if (borderColor != null) {
                                    Modifier.border(1.25.dp, borderColor, shape)
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    HeroBackdrop(modifier = Modifier.matchParentSize())
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SnapText(
                            text = "Main balance",
                            modifier = Modifier.fillMaxWidth(),
                            color = c.heroSub,
                            fontSize = 13f,
                            fontWeight = 500,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        if (summary != null) {
                            SnapText(
                                text = formatFt(summary.balance),
                                modifier = Modifier.fillMaxWidth(),
                                color =
                                    if (summary.balance < 0) {
                                        c.heroNegative
                                    } else {
                                        c.heroAccent
                                    },
                                fontSize = 30f,
                                fontWeight = 700,
                                maxLines = 1,
                                autoShrink = true,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp)
                                        .height(0.5.dp)
                                        .background(c.heroDivider),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BreakdownLine(
                                    label = "Set on ${whenText(summary.since.at)}",
                                    value = formatFt(summary.since.amount),
                                )
                                BreakdownLine(
                                    label = "Money added since",
                                    value = "+ ${formatFt(summary.added)}",
                                )
                                BreakdownLine(
                                    label = "Spent and sent since",
                                    value = "- ${formatFt(summary.spent)}",
                                )
                            }
                        } else {
                            SnapText(
                                text =
                                    "Set your balance to the amount in your bank account now. Every expense after that lowers it, and so does every transfer; money you add raises it.",
                                modifier = Modifier.fillMaxWidth(),
                                color = c.heroFg,
                                fontSize = 13f,
                                lineHeight = 19f,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SnapButton(
                        label = "Add money",
                        kind = if (summary != null) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                        disabled = summary == null,
                        onClick = onAddMoney,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Set balance",
                        kind = if (summary != null) ButtonKind.SECONDARY else ButtonKind.PRIMARY,
                        onClick = onSetBalance,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (current.entries.isNotEmpty()) {
                    SettingsGroup(title = "History", footer = "Tap an entry to delete it.") {
                        current.entries.forEachIndexed { index, entry ->
                            if (index > 0) SettingsDivider()
                            val title =
                                if (entry.kind == "set") {
                                    "Balance set to ${formatFt(entry.amount)}"
                                } else {
                                    "Added ${formatFt(entry.amount)}${entry.note?.let { ", $it" } ?: ""}"
                                }
                            SettingsRow(
                                icon = if (entry.kind == "set") "account_balance" else "add_card",
                                title = title,
                                subtitle = whenText(entry.at),
                                chevron = false,
                                onPress = {
                                    Dialogs.showAlert(
                                        title = "Delete this entry?",
                                        message = "$title. The balance is worked out again without it.",
                                        buttons =
                                            listOf(
                                                AlertButton("Cancel", AlertButtonStyle.CANCEL),
                                                AlertButton("Delete", AlertButtonStyle.DESTRUCTIVE) {
                                                    vm.deleteEntry(entry.id)
                                                },
                                            ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownLine(
    label: String,
    value: String,
) {
    val c = LocalSnapPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SnapText(
            text = label,
            modifier = Modifier.weight(1f),
            color = c.heroSub,
            fontSize = 12f,
        )
        SnapText(
            text = value,
            color = c.heroFg,
            fontSize = 13f,
            fontWeight = 600,
        )
    }
}

@Composable
fun BalanceEntryScreen(
    container: AppContainer,
    kindParam: String?,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val kind = if (kindParam == "add") "add" else "set"
    val now = remember { LocalTime.now() }
    val today = remember { LocalDate.now().toString() }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today) }
    var hour by remember { mutableStateOf(now.hour) }
    var minute by remember { mutableStateOf(now.minute) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        val value = parseForints(amount)
        if (value == null) {
            error = "Enter the amount in whole forints, for example 78000."
            return
        }
        if (kind == "add" && value <= 0L) {
            error = "Enter the amount of money that came in."
            return
        }
        val at = localMoment(date, formatClock(hour, minute))
        if (at > System.currentTimeMillis() + 60_000L) {
            error = "The time can’t be in the future."
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                addBalanceEntry(
                    db = db,
                    kind = if (kind == "add") BalanceKind.ADD else BalanceKind.SET,
                    amount = value,
                    note = if (kind == "add") note else null,
                    at = at,
                )
            }
            onBack()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = if (kind == "add") "Add money" else "Set balance", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SnapText(
                text =
                    if (kind == "add") {
                        "Salary, a transfer or a top-up. It raises your balance."
                    } else {
                        "The amount in your bank account right now. Expenses after this moment lower it."
                    },
                color = c.muted,
            )
            FormField(
                label = "Amount in Ft",
                value = amount,
                onChangeText = { amount = it },
                keyboardType = "number-pad",
                placeholder = if (kind == "add") "150000" else "78000",
            )
            if (kind == "add") {
                FormField(
                    label = "Note (optional)",
                    value = note,
                    onChangeText = { note = it },
                    placeholder = "Salary",
                )
            }
            SettingsGroup(title = "When") {
                SettingsRow(
                    icon = "calendar_month",
                    title = "Date",
                    subtitle = formatLogDate(date),
                    onPress = {
                        Dialogs.openDatePicker(
                            DatePickerOptions(
                                value = date,
                                max = LocalDate.now().toString(),
                                onPick = { date = it },
                            ),
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    icon = "schedule",
                    title = "Time",
                    subtitle = formatClock(hour, minute),
                    onPress = {
                        Dialogs.openTimePicker(
                            TimePickerOptions(
                                hour = hour,
                                minute = minute,
                                onPick = { h, m ->
                                    hour = h
                                    minute = m
                                },
                            ),
                        )
                    },
                )
            }
            if (error != null) {
                Banner(tone = BannerTone.ERROR, text = error!!)
            }
            SnapButton(
                label = "Save",
                onClick = ::save,
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
