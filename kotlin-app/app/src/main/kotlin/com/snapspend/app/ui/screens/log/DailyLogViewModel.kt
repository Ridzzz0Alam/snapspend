package com.snapspend.app.ui.screens.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.CurrencyFilter
import com.snapspend.app.data.listByDateRange
import com.snapspend.app.data.toReceiptData
import com.snapspend.core.format.DailyLogOptions
import com.snapspend.core.format.formatDailyLog
import com.snapspend.core.money.HOME_CURRENCY
import com.snapspend.core.money.currencyOf
import com.snapspend.core.totals.DateRange
import com.snapspend.core.totals.RANGE_PRESETS
import com.snapspend.core.totals.RangePreset
import com.snapspend.core.totals.defaultGrandTotal
import com.snapspend.core.totals.normalizeRange
import com.snapspend.core.totals.presetRange
import com.snapspend.core.totals.sumTotals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

sealed interface RangeChoice {
    data class Preset(
        val preset: RangePreset,
    ) : RangeChoice

    data object Custom : RangeChoice
}

data class DailyLogUiState(
    val today: String,
    val choice: RangeChoice,
    val custom: DateRange,
    val range: DateRange,
    val grandTotal: Boolean,
    val text: String,
    val receiptCount: Int,
    val total: Long,
)

private data class LogInputs(
    val choice: RangeChoice,
    val custom: DateRange,
    val grandTotal: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DailyLogViewModel(
    container: AppContainer,
) : ViewModel() {
    // Read again on every resume (`refreshToday`), like the old app's `new Date()` per render.
    private val todayFlow = MutableStateFlow(LocalDate.now(ZoneId.systemDefault()).toString())
    private val today: String get() = todayFlow.value
    private val db = container.database

    private val choice = MutableStateFlow<RangeChoice>(RangeChoice.Preset(RangePreset.THIS_WEEK))
    private val custom = MutableStateFlow(presetRange(RangePreset.THIS_WEEK, today))
    private val grandTotal = MutableStateFlow(defaultGrandTotal(presetRange(RangePreset.THIS_WEEK, today)))

    private fun currentRange(
        choice: RangeChoice,
        customRange: DateRange,
    ): DateRange =
        when (choice) {
            is RangeChoice.Preset -> presetRange(choice.preset, today)
            RangeChoice.Custom -> normalizeRange(customRange)
        }

    private val inputs =
        combine(choice, custom, grandTotal, todayFlow) { c, cu, g, _ ->
            LogInputs(c, cu, g)
        }

    private val data =
        combine(db.receiptDao().liveVersionFlow(), inputs) { _, input ->
            input
        }.mapLatest { input ->
            withContext(Dispatchers.IO) {
                val range = currentRange(input.choice, input.custom)
                val list =
                    listByDateRange(db, range.from, range.to, currencies = CurrencyFilter.ALL)
                val text =
                    formatDailyLog(
                        list.map { it.toReceiptData() },
                        DailyLogOptions(grandTotal = input.grandTotal),
                    )
                val huf = list.filter { currencyOf(it.currency) == HOME_CURRENCY }.map { it.toReceiptData() }
                LoadedLog(
                    range = range,
                    grandTotal = input.grandTotal,
                    text = text,
                    receiptCount = list.size,
                    total = sumTotals(huf),
                )
            }
        }

    private data class LoadedLog(
        val range: DateRange,
        val grandTotal: Boolean,
        val text: String,
        val receiptCount: Int,
        val total: Long,
    )

    private val loaded: StateFlow<LoadedLog?> =
        data.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<DailyLogUiState?> =
        combine(choice, custom, loaded, todayFlow) { c, cu, l, _ ->
            val range = currentRange(c, cu)
            if (l == null) {
                DailyLogUiState(
                    today = today,
                    choice = c,
                    custom = cu,
                    range = range,
                    grandTotal = grandTotal.value,
                    text = "",
                    receiptCount = 0,
                    total = 0L,
                )
            } else {
                DailyLogUiState(
                    today = today,
                    choice = c,
                    custom = cu,
                    range = l.range,
                    grandTotal = l.grandTotal,
                    text = l.text,
                    receiptCount = l.receiptCount,
                    total = l.total,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectPreset(preset: RangePreset) {
        changeRange(RangeChoice.Preset(preset), custom.value)
    }

    fun selectCustom(currentRange: DateRange) {
        val nextCustom = if (choice.value is RangeChoice.Custom) custom.value else currentRange
        changeRange(RangeChoice.Custom, nextCustom)
    }

    fun setCustomFrom(iso: String) {
        changeRange(RangeChoice.Custom, custom.value.copy(from = iso))
    }

    fun setCustomTo(iso: String) {
        changeRange(RangeChoice.Custom, custom.value.copy(to = iso))
    }

    private fun changeRange(
        newChoice: RangeChoice,
        newCustom: DateRange,
    ) {
        val oldRange = currentRange(choice.value, custom.value)
        val nextRange = currentRange(newChoice, newCustom)
        choice.value = newChoice
        custom.value = newCustom
        if (oldRange.from != nextRange.from || oldRange.to != nextRange.to) {
            grandTotal.value = defaultGrandTotal(nextRange)
        }
    }

    fun refreshToday() {
        val now = LocalDate.now(ZoneId.systemDefault()).toString()
        if (now == todayFlow.value) return
        val oldRange = currentRange(choice.value, custom.value)
        todayFlow.value = now
        val nextRange = currentRange(choice.value, custom.value)
        if (oldRange != nextRange) grandTotal.value = defaultGrandTotal(nextRange)
    }

    fun setGrandTotal(value: Boolean) {
        grandTotal.value = value
    }

    fun presets(): List<RangePreset> = RANGE_PRESETS.map { it.key }
}
