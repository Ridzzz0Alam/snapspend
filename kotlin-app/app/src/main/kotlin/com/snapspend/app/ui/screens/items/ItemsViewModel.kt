package com.snapspend.app.ui.screens.items

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.ItemFilters
import com.snapspend.app.data.ItemListRow
import com.snapspend.app.data.ItemSort
import com.snapspend.app.data.ItemSortKey
import com.snapspend.app.data.listItems
import com.snapspend.app.data.listStores
import com.snapspend.core.items.matchesSearch
import com.snapspend.core.totals.DateRange
import com.snapspend.core.totals.RangePreset
import com.snapspend.core.totals.normalizeRange
import com.snapspend.core.totals.presetRange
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

enum class ItemRangeChoice {
    ALL,
    THIS_WEEK,
    THIS_MONTH,
    LAST_MONTH,
    CUSTOM,
}

data class ItemsFiltersState(
    val range: ItemRangeChoice = ItemRangeChoice.ALL,
    val custom: DateRange,
    val stores: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
)

data class ItemsSortKey(
    val key: ItemSortKey,
    val label: String,
)

val ITEM_SORTS =
    listOf(
        ItemsSortKey(ItemSortKey.DATE, "Date"),
        ItemsSortKey(ItemSortKey.AMOUNT, "Amount"),
        ItemsSortKey(ItemSortKey.NAME, "Name"),
        ItemsSortKey(ItemSortKey.STORE, "Store"),
        ItemsSortKey(ItemSortKey.CATEGORY, "Category"),
    )

fun defaultDirFor(key: ItemSortKey): String =
    when (key) {
        ItemSortKey.DATE, ItemSortKey.AMOUNT -> "desc"
        else -> "asc"
    }

fun sortDirection(
    key: ItemSortKey,
    dir: String,
): String =
    when (key) {
        ItemSortKey.DATE -> if (dir == "asc") "oldest first" else "newest first"
        ItemSortKey.AMOUNT -> if (dir == "asc") "lowest first" else "highest first"
        else -> if (dir == "asc") "A to Z" else "Z to A"
    }

fun rangeOf(
    filters: ItemsFiltersState,
    today: String,
): DateRange? =
    when (filters.range) {
        ItemRangeChoice.ALL -> null
        ItemRangeChoice.CUSTOM -> normalizeRange(filters.custom)
        ItemRangeChoice.THIS_WEEK -> presetRange(RangePreset.THIS_WEEK, today)
        ItemRangeChoice.THIS_MONTH -> presetRange(RangePreset.THIS_MONTH, today)
        ItemRangeChoice.LAST_MONTH -> presetRange(RangePreset.LAST_MONTH, today)
    }

private fun currentToday(): String = LocalDate.now().toString()

data class ItemsUiState(
    val rows: List<ItemListRow>,
    val total: Long,
    val stores: List<String>,
    val range: DateRange?,
    val today: String,
)

private data class ItemsQuery(
    val search: String,
    val sortBy: ItemSortKey,
    val dir: String,
    val filters: ItemsFiltersState,
    val today: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ItemsViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val db = container.database
    private val todayFlow = MutableStateFlow(currentToday())
    val search = MutableStateFlow("")
    val sortBy = MutableStateFlow(ItemSortKey.DATE)
    val dir = MutableStateFlow("desc")
    val filters =
        MutableStateFlow(
            ItemsFiltersState(
                custom = presetRange(RangePreset.THIS_MONTH, todayFlow.value),
            ),
        )

    private val query =
        combine(search, sortBy, dir, filters, todayFlow) { s, by, d, f, t ->
            ItemsQuery(s, by, d, f, t)
        }.let { inputs ->
            combine(db.receiptDao().liveVersionFlow(), inputs) { _, q -> q }
        }

    val state: StateFlow<ItemsUiState?> =
        query
            .mapLatest { q ->
                withContext(Dispatchers.IO) {
                    val range = rangeOf(q.filters, q.today)
                    val queried =
                        listItems(
                            db,
                            ItemFilters(
                                from = range?.from,
                                to = range?.to,
                                stores = q.filters.stores.ifEmpty { null },
                                categories = q.filters.categories.ifEmpty { null },
                            ),
                            ItemSort(q.sortBy, q.dir),
                        )
                    val trimmed = q.search.trim()
                    val rows =
                        if (trimmed.isNotEmpty()) {
                            queried.filter { matchesSearch(listOf(it.nameEn, it.nameOriginal), trimmed) }
                        } else {
                            queried
                        }
                    ItemsUiState(
                        rows = rows,
                        total = rows.sumOf { it.lineTotal },
                        stores = listStores(db),
                        range = range,
                        today = q.today,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setSearch(value: String) {
        search.value = value
    }

    fun chooseSort(key: ItemSortKey) {
        if (key == sortBy.value) {
            dir.value = if (dir.value == "asc") "desc" else "asc"
        } else {
            sortBy.value = key
            dir.value = defaultDirFor(key)
        }
    }

    fun updateFilters(update: (ItemsFiltersState) -> ItemsFiltersState) {
        filters.value = update(filters.value)
    }

    fun refreshToday() {
        val now = currentToday()
        if (now != todayFlow.value) todayFlow.value = now
    }
}
