package com.snapspend.app.ui.screens.items

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.ItemListRow
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.CategoryBadge
import com.snapspend.app.ui.components.DatePickerOptions
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.EmptyStateGraphic
import com.snapspend.app.ui.components.GhostButton
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.rememberLiveLists
import com.snapspend.app.ui.theme.InterRegular
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.items.effectiveUnitPrice
import com.snapspend.core.money.formatFt
import com.snapspend.core.totals.formatRange
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun ItemsScreen(
    container: AppContainer,
    onBack: (() -> Unit)? = null,
    onOpenHistory: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val vm: ItemsViewModel = appViewModel { ItemsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val searchState by vm.search.collectAsStateWithLifecycle()
    val sortBy by vm.sortBy.collectAsStateWithLifecycle()
    val dir by vm.dir.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val lists = rememberLiveLists(container.database)
    var searchText by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        vm.refreshToday()
        onPauseOrDispose { }
    }
    val current = state
    val activeFilters =
        (if (filters.range != ItemRangeChoice.ALL) 1 else 0) +
            filters.stores.size + filters.categories.size
    val today =
        current?.today ?: java.time.LocalDate
            .now()
            .toString()
    val range = remember(filters, today) { rangeOf(filters, today) }
    val rows = current?.rows ?: emptyList()

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(
            title = "Items",
            onBack = onBack,
            right = {
                GhostButton(
                    icon = "tune",
                    accessibilityLabel =
                        if (activeFilters > 0) "Filters, $activeFilters active" else "Filters",
                    badge = activeFilters,
                    onClick = { showFilters = true },
                )
            },
        )
        Box(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.card)
                        .border(1.dp, c.inputBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MaterialSymbol(name = "search", tint = c.muted, size = 18.dp)
                BasicTextField(
                    value = searchText,
                    onValueChange = {
                        searchText = it
                        vm.setSearch(it)
                    },
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .semantics { contentDescription = "Search items" },
                    singleLine = true,
                    textStyle =
                        TextStyle(
                            color = c.text,
                            fontSize = 14.sp,
                            fontFamily = InterRegular,
                        ),
                    cursorBrush = SolidColor(c.primary),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (searchText.isEmpty()) {
                                SnapText(
                                    text = "Search English or Hungarian name",
                                    color = c.faint,
                                    fontSize = 14f,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (sort in ITEM_SORTS) {
                    val selected = sort.key == sortBy
                    val label =
                        if (selected) "${sort.label}, ${sortDirection(sort.key, dir)}" else sort.label
                    Chip(
                        label = label,
                        selected = selected,
                        accessibilityLabel = "Sort by ${sort.label}",
                        onClick = { vm.chooseSort(sort.key) },
                    )
                }
            }
            if (range != null) {
                SnapText(text = formatRange(range), color = c.muted, fontSize = 12f)
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (rows.isEmpty()) {
                val noItems = current != null && current.rows.isEmpty() && activeFilters == 0 && searchText.isEmpty()
                EmptyStateGraphic(
                    kind = "items",
                    title = if (noItems) "No items yet" else "No items match",
                    subtitle =
                        if (noItems) {
                            "Scan a receipt to build your item tracker and price history."
                        } else {
                            "Try clearing a filter or changing your search."
                        },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        androidx.compose.foundation.layout
                            .PaddingValues(top = 4.dp, bottom = 16.dp),
                ) {
                    items(rows, key = { it.id }) { row ->
                        ItemRow(row = row, onClick = { onOpenHistory(row.normalizedKey) })
                    }
                }
            }
        }
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .cardSurface(c, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SnapText(
                    text = "${rows.size} item${if (rows.size == 1) "" else "s"}",
                    color = c.muted,
                    fontWeight = 500,
                )
                SnapText(
                    text = formatFt(current?.total ?: 0L),
                    color = c.link,
                    fontSize = 15f,
                    fontWeight = 700,
                )
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            filters = filters,
            stores = current?.stores ?: emptyList(),
            categories = lists.categories,
            today =
                current?.today ?: java.time.LocalDate
                    .now()
                    .toString(),
            onClose = { showFilters = false },
            setFilters = { update -> vm.updateFilters(update) },
        )
    }
}

@Composable
private fun ItemRow(
    row: ItemListRow,
    onClick: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val price = effectiveUnitPrice(row.unitPrice, row.lineTotal, row.quantity)
    val qty =
        when {
            row.unit == "kg" -> "${fixed3(row.quantity)} kg × ${formatFt(price)}/kg"
            row.quantity != 1.0 -> "${numberText(row.quantity)} × ${formatFt(price)}"
            else -> null
        }
    val shownName =
        row.nameEn +
            (
                if (!row.sizeLabel.isNullOrEmpty() &&
                    !row.nameEn.lowercase().contains(row.sizeLabel.lowercase())
                ) {
                    " ${row.sizeLabel}"
                } else {
                    ""
                }
            )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 8.dp)
                .heightIn(min = 54.dp)
                .cardSurface(c, RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription =
                        "${row.nameEn}, ${formatFt(row.lineTotal)}, ${row.store}. Price history"
                }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryBadge(category = row.category, size = 34)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SnapText(
                    text = shownName,
                    modifier = Modifier.weight(1f),
                    color = c.text,
                    fontSize = 14f,
                    fontWeight = 600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SnapText(
                    text = formatFt(row.lineTotal),
                    color = c.text,
                    fontSize = 14f,
                    fontWeight = 700,
                )
            }
            val meta =
                "${formatLogDate(row.date)}, ${row.store}, ${row.category}" +
                    (if (qty != null) ", $qty" else "")
            SnapText(
                text = meta,
                color = c.muted,
                fontSize = 12f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accessibilityLabel: String = label,
) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) c.primary else c.card)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = accessibilityLabel }
                .padding(horizontal = 12.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    filters: ItemsFiltersState,
    stores: List<String>,
    categories: List<String>,
    today: String,
    onClose: () -> Unit,
    setFilters: ((ItemsFiltersState) -> ItemsFiltersState) -> Unit,
) {
    val c = LocalSnapPalette.current
    val rangeChoices =
        listOf(
            ItemRangeChoice.ALL to "All time",
            ItemRangeChoice.THIS_WEEK to "This week",
            ItemRangeChoice.THIS_MONTH to "This month",
            ItemRangeChoice.LAST_MONTH to "Last month",
            ItemRangeChoice.CUSTOM to "Custom",
        )
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp

    fun pickDate(which: String) {
        val value = if (which == "from") filters.custom.from else filters.custom.to
        Dialogs.openDatePicker(
            DatePickerOptions(
                value = value,
                max = today,
                title = if (which == "from") "From" else "To",
                onPick = { iso ->
                    setFilters { f ->
                        f.copy(
                            custom =
                                if (which == "from") {
                                    f.custom.copy(from = iso)
                                } else {
                                    f.custom.copy(to = iso)
                                },
                        )
                    }
                },
            ),
        )
    }
    Dialog(
        onDismissRequest = onClose,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Box(
            modifier =
                Modifier.fillMaxSize().background(
                    androidx.compose.ui.graphics
                        .Color(0x73000000),
                ),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource =
                                remember {
                                    androidx.compose.foundation.interaction
                                        .MutableInteractionSource()
                                },
                            indication = null,
                            onClick = onClose,
                        ),
            )
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(c.canvas)
                        .clickable(
                            interactionSource =
                                remember {
                                    androidx.compose.foundation.interaction
                                        .MutableInteractionSource()
                                },
                            indication = null,
                            onClick = {},
                        ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(c.muted.copy(alpha = 0.35f)),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SnapText(text = "Filters", color = c.text, fontSize = 20f, fontWeight = 700)
                    SnapText(
                        text = "Date",
                        modifier = Modifier.padding(top = 6.dp),
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 600,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((key, label) in rangeChoices) {
                            Chip(
                                label = label,
                                selected = filters.range == key,
                                onClick = { setFilters { f -> f.copy(range = key) } },
                            )
                        }
                    }
                    if (filters.range == ItemRangeChoice.CUSTOM) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SnapButton(
                                label = "From ${formatLogDate(filters.custom.from)}",
                                kind = ButtonKind.SECONDARY,
                                onClick = { pickDate("from") },
                                modifier = Modifier.weight(1f),
                            )
                            SnapButton(
                                label = "To ${formatLogDate(filters.custom.to)}",
                                kind = ButtonKind.SECONDARY,
                                onClick = { pickDate("to") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    SnapText(
                        text = "Stores",
                        modifier = Modifier.padding(top = 6.dp),
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 600,
                    )
                    if (stores.isEmpty()) {
                        SnapText(text = "No stores yet.", color = c.muted)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (store in stores) {
                            Chip(
                                label = store,
                                selected = store in filters.stores,
                                onClick = {
                                    setFilters { f ->
                                        f.copy(stores = toggle(f.stores, store))
                                    }
                                },
                            )
                        }
                    }
                    SnapText(
                        text = "Categories",
                        modifier = Modifier.padding(top = 6.dp),
                        color = c.text,
                        fontSize = 15f,
                        fontWeight = 600,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (category in categories) {
                            Chip(
                                label = category,
                                selected = category in filters.categories,
                                onClick = {
                                    setFilters { f ->
                                        f.copy(categories = toggle(f.categories, category))
                                    }
                                },
                            )
                        }
                    }
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(c.card)
                            .border(0.5.dp, c.border)
                            .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SnapButton(
                        label = "Clear all",
                        kind = ButtonKind.SECONDARY,
                        onClick = {
                            setFilters { f ->
                                f.copy(
                                    range = ItemRangeChoice.ALL,
                                    stores = emptyList(),
                                    categories = emptyList(),
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SnapButton(
                        label = "Show items",
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun toggle(
    list: List<String>,
    value: String,
): List<String> = if (value in list) list.filter { it != value } else list + value

private fun fixed3(value: Double): String = BigDecimal(value).setScale(3, RoundingMode.HALF_UP).toPlainString()

private fun numberText(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }
