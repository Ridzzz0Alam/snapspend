package com.snapspend.app.ui.screens.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.listByDateRange
import com.snapspend.core.totals.lastNMonths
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

data class InsightsData(
    val today: String,
    val months: List<String>,
    val all: List<StoredReceipt>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    container: AppContainer,
) : ViewModel() {
    private val db = container.database
    private val todayFlow = MutableStateFlow(LocalDate.now().toString())

    private val trigger =
        combine(db.receiptDao().liveVersionFlow(), todayFlow) { _, today -> today }

    val data: StateFlow<InsightsData?> =
        trigger
            .mapLatest { today ->
                withContext(Dispatchers.IO) {
                    val months = lastNMonths(today, 12)
                    val first = months.firstOrNull() ?: today.take(7)
                    val rows = listByDateRange(db, "$first-01", today)
                    InsightsData(today, months, rows)
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshToday() {
        val now = LocalDate.now().toString()
        if (now != todayFlow.value) todayFlow.value = now
    }
}
