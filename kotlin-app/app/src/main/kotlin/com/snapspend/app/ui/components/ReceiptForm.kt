package com.snapspend.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.data.DuplicateProbe
import com.snapspend.app.data.db.ReceiptEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.findDuplicates
import com.snapspend.app.data.newId
import com.snapspend.app.ui.LiveLists
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.items.FALLBACK_CATEGORY
import com.snapspend.core.items.PASS_CATEGORY
import com.snapspend.core.model.AdjustmentType
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.formatFt
import com.snapspend.core.money.formatMoney
import com.snapspend.core.money.parseHuf
import com.snapspend.core.receipt.AdjustmentDraft
import com.snapspend.core.receipt.ItemDraft
import com.snapspend.core.receipt.PASS_CHOICE
import com.snapspend.core.receipt.ReceiptDraft
import com.snapspend.core.receipt.TRANSFER_CHOICE
import com.snapspend.core.receipt.applyStoreAlias
import com.snapspend.core.receipt.blankAdjustment
import com.snapspend.core.receipt.blankItem
import com.snapspend.core.receipt.categoryChoice
import com.snapspend.core.receipt.draftTotals
import com.snapspend.core.receipt.withCategoryChoice
import com.snapspend.core.totals.formatClock
import com.snapspend.core.totals.formatClock12
import com.snapspend.core.totals.parseClock
import com.snapspend.core.totals.parseDisplayDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime

private val ADJ_TYPES = listOf(AdjustmentType.DISCOUNT, AdjustmentType.CHARGE, AdjustmentType.POINTS)
private val UNITS = listOf(ItemUnit.PCS, ItemUnit.KG)
private const val NO_CATEGORY = "(none)"
private const val PICK_CATEGORY = "Pick a category"

@Composable
fun ReceiptForm(
    db: SnapSpendDatabase,
    lists: LiveLists,
    draft: ReceiptDraft,
    onChange: (ReceiptDraft) -> Unit,
    errors: Map<String, String>,
    modifier: Modifier = Modifier,
    showItems: Boolean = true,
    excludeId: String? = null,
) {
    val c = LocalSnapPalette.current
    val categories = lists.categories
    val hasItems = draft.items.isNotEmpty()
    val transfer = draft.kind == ReceiptKind.TRANSFER
    val unitName = if (draft.currency == Currency.HUF) "Ft" else draft.currency.name
    val totals = draftTotals(draft)
    var duplicates by remember { mutableStateOf<List<ReceiptEntity>>(emptyList()) }

    LaunchedEffect(draft.kind, draft.store, draft.date, draft.printedTotal, excludeId, lists.aliases) {
        duplicates =
            withContext(Dispatchers.IO) {
                val date = parseDisplayDate(draft.date)
                val total = parseHuf(draft.printedTotal)
                if (
                    draft.kind == ReceiptKind.TRANSFER ||
                    draft.store.trim().isEmpty() ||
                    date == null ||
                    total == null
                ) {
                    emptyList()
                } else {
                    try {
                        findDuplicates(
                            db,
                            DuplicateProbe(
                                store = applyStoreAlias(draft.store, lists.aliases),
                                date = date,
                                printedTotal = total,
                            ),
                            excludeId,
                        )
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
    }

    fun updateItem(
        key: String,
        patch: (ItemDraft) -> ItemDraft,
    ) {
        onChange(
            draft.copy(
                items = draft.items.map { if (it.key == key) patch(it) else it },
            ),
        )
    }

    fun removeItem(key: String) {
        onChange(draft.copy(items = draft.items.filter { it.key != key }))
    }

    fun updateAdjustment(
        key: String,
        patch: (AdjustmentDraft) -> AdjustmentDraft,
    ) {
        onChange(
            draft.copy(
                adjustments = draft.adjustments.map { if (it.key == key) patch(it) else it },
            ),
        )
    }

    fun removeAdjustment(key: String) {
        onChange(draft.copy(adjustments = draft.adjustments.filter { it.key != key }))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (duplicates.isNotEmpty()) {
            Banner(
                tone = BannerTone.WARN,
                text =
                    "This may be a duplicate. An expense from ${duplicates[0].store} on this date " +
                        "with the same total is already saved. You can still save.",
            )
        }
        if (showItems && hasItems) {
            Banner(
                tone = if (totals.ok) BannerTone.OK else BannerTone.WARN,
                text =
                    if (totals.ok) {
                        "Items add up to the printed total (${formatMoney(totals.printed, draft.currency)})."
                    } else {
                        "Items add up to ${formatMoney(totals.computed, draft.currency)}, receipt says " +
                            "${formatMoney(totals.printed, draft.currency)} (difference " +
                            "${formatMoney(totals.diff, draft.currency)}). Check the rows below."
                    },
            )
        }

        if (draft.simple) {
            FormField(
                label =
                    if (transfer) {
                        "Sent to"
                    } else if (draft.pass) {
                        "Pass name"
                    } else {
                        "Item"
                    },
                placeholder =
                    when {
                        transfer -> "e.g. Mum, Skrill"
                        draft.pass -> "e.g. DKV monthly pass"
                        else -> "e.g. Coffee, phone top-up, T-shirt"
                    },
                value = draft.what,
                onChangeText = { onChange(draft.copy(what = it)) },
                error = errors["what"],
            )
            CategoryField(
                value = categoryChoice(draft),
                onChange = { choice ->
                    onChange(
                        withCategoryChoice(
                            draft,
                            choice,
                            if (lists.categories.contains(PASS_CATEGORY)) PASS_CATEGORY else "",
                        ),
                    )
                },
                categories = categories + TRANSFER_CHOICE + PASS_CHOICE,
                error = errors["category"],
                required = true,
            )
            if (!transfer && !draft.pass) {
                FormField(
                    label = "Store (optional)",
                    placeholder = "e.g. Tesco",
                    value = draft.store,
                    onChangeText = { onChange(draft.copy(store = it)) },
                    error = errors["store"],
                    autoCapitalize = "words",
                )
            }
        } else {
            FormField(
                label =
                    if (transfer) {
                        "Recipient"
                    } else if (draft.pass) {
                        "Pass name"
                    } else {
                        "Store"
                    },
                placeholder =
                    when {
                        transfer -> "e.g. Mum, Skrill"
                        draft.pass -> "e.g. DKV monthly pass"
                        else -> null
                    },
                value = draft.store,
                onChangeText = { onChange(draft.copy(store = it)) },
                error = errors["store"],
                autoCapitalize = "words",
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FormField(
                label = if (transfer) "Amount sent (Ft)" else "Total paid",
                value = draft.printedTotal,
                onChangeText = { onChange(draft.copy(printedTotal = it)) },
                error = errors["printedTotal"],
                keyboardType = "decimal-pad",
                modifier = Modifier.weight(2f),
            )
            if (!transfer) {
                CurrencyField(
                    value = draft.currency,
                    onChange = { onChange(draft.copy(currency = it)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FormField(
                label = "Date (DD/MM/YYYY)",
                value = draft.date,
                onChangeText = { onChange(draft.copy(date = it)) },
                error = errors["date"],
                keyboardType = "numbers-and-punctuation",
                modifier = Modifier.weight(2f),
            )
            TimeField(
                value = draft.time,
                onChange = { onChange(draft.copy(time = it)) },
                error = errors["time"],
                modifier = Modifier.weight(1f),
            )
        }

        if (draft.kind == ReceiptKind.MANUAL || transfer) {
            PaidWithField(db = db, last4 = draft.cardLast4, onChange = { onChange(draft.copy(cardLast4 = it)) })
        } else {
            // A receipt has the number printed; the card it belongs to pays.
            FormField(
                label = "Card last 4 (optional)",
                value = draft.cardLast4,
                onChangeText = { onChange(draft.copy(cardLast4 = it)) },
                error = errors["cardLast4"],
                keyboardType = "number-pad",
            )
        }

        if (showItems) {
            SnapText(
                text = "Items (${draft.items.size})",
                modifier = Modifier.padding(top = 6.dp),
                color = c.text,
                fontSize = 15f,
                fontWeight = 700,
            )
            draft.items.forEachIndexed { index, item ->
                ItemRow(
                    key = item.key,
                    item = item,
                    index = index,
                    errors = errors,
                    onChange = ::updateItem,
                    onRemove = ::removeItem,
                    categories = categories,
                    unitName = unitName,
                )
            }
            SnapButton(
                label = "+ Add item",
                kind = ButtonKind.SECONDARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onChange(
                        draft.copy(
                            items = draft.items + blankItem({ newId() }, FALLBACK_CATEGORY),
                        ),
                    )
                },
            )

            SnapText(
                text = "Discounts, charges, points",
                modifier = Modifier.padding(top = 6.dp),
                color = c.text,
                fontSize = 15f,
                fontWeight = 700,
            )
            if (draft.adjustments.isEmpty()) {
                SnapText(text = "None on this receipt.", color = c.muted)
            }
            for (adjustment in draft.adjustments) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .cardSurface(c, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Segmented(
                        options = ADJ_TYPES,
                        value = adjustment.type,
                        onChange = { type -> updateAdjustment(adjustment.key) { it.copy(type = type) } },
                        label = {
                            when (it) {
                                AdjustmentType.DISCOUNT -> "Discount"
                                AdjustmentType.CHARGE -> "Charge"
                                AdjustmentType.POINTS -> "Points"
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        FormField(
                            placeholder = "Label (e.g. Clubcard)",
                            value = adjustment.label,
                            onChangeText = { label ->
                                updateAdjustment(adjustment.key) { it.copy(label = label) }
                            },
                            error = errors["adjustments.${adjustment.key}.label"],
                            modifier = Modifier.weight(2f),
                            small = true,
                        )
                        FormField(
                            placeholder = unitName,
                            value = adjustment.amount,
                            onChangeText = { amount ->
                                updateAdjustment(adjustment.key) { it.copy(amount = amount) }
                            },
                            error = errors["adjustments.${adjustment.key}.amount"],
                            keyboardType = "numeric",
                            modifier = Modifier.weight(1f),
                            small = true,
                        )
                        RemoveButton(
                            label = "Remove ${adjustment.label.ifEmpty { "adjustment" }}",
                            onPress = { removeAdjustment(adjustment.key) },
                        )
                    }
                }
            }
            SnapButton(
                label = "+ Add discount / charge",
                kind = ButtonKind.SECONDARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onChange(
                        draft.copy(
                            adjustments = draft.adjustments + blankAdjustment({ newId() }),
                        ),
                    )
                },
            )
            SnapText(
                text = "Points (e.g. SPAR Repont) are a way of paying, so they don’t reduce the item total.",
                color = c.muted,
                fontSize = 12f,
            )
        }

        if (transfer) {
            FormField(
                label = "Transfer fee (Ft, optional)",
                value = draft.fee,
                onChangeText = { onChange(draft.copy(fee = it)) },
                error = errors["fee"],
                keyboardType = "numeric",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                FormField(
                    label = "Amount received (optional)",
                    value = draft.receivedAmount,
                    onChangeText = { onChange(draft.copy(receivedAmount = it)) },
                    error = errors["receivedAmount"],
                    keyboardType = "decimal-pad",
                    modifier = Modifier.weight(2f),
                )
                FormField(
                    label = "Currency",
                    value = draft.receivedCurrency,
                    onChangeText = { onChange(draft.copy(receivedCurrency = it.uppercase().take(3))) },
                    error = errors["receivedCurrency"],
                    placeholder = "BDT",
                    autoCapitalize = "characters",
                    modifier = Modifier.weight(1f),
                )
            }
            val sent = parseHuf(draft.printedTotal) ?: 0L
            val fee = parseHuf(draft.fee) ?: 0L
            SnapText(
                text =
                    if (fee > 0) {
                        "${formatFt(sent + fee)} leaves your balance. Transfers aren't counted as spending."
                    } else {
                        "Transfers lower your balance but aren't counted as spending."
                    },
                color = c.muted,
                fontSize = 12f,
            )
        }

        if (draft.pass && !transfer) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                FormField(
                    label = "Valid from",
                    value = draft.validFrom,
                    onChangeText = { onChange(draft.copy(validFrom = it)) },
                    error = errors["validFrom"],
                    placeholder = "DD/MM/YYYY",
                    keyboardType = "numbers-and-punctuation",
                    modifier = Modifier.weight(1f),
                )
                FormField(
                    label = "Valid until",
                    value = draft.validUntil,
                    onChangeText = { onChange(draft.copy(validUntil = it)) },
                    error = errors["validUntil"],
                    placeholder = "DD/MM/YYYY",
                    keyboardType = "numbers-and-punctuation",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!showItems && !transfer && !draft.simple) {
            CategoryField(
                value = draft.category,
                onChange = { onChange(draft.copy(category = it)) },
                categories = categories,
            )
        }

        FormField(
            label = "Note (optional)",
            value = draft.note,
            onChangeText = { onChange(draft.copy(note = it)) },
        )
    }
}

@Composable
private fun ItemRow(
    key: String,
    item: ItemDraft,
    index: Int,
    errors: Map<String, String>,
    onChange: (String, (ItemDraft) -> ItemDraft) -> Unit,
    onRemove: (String) -> Unit,
    categories: List<String>,
    unitName: String,
) {
    val c = LocalSnapPalette.current

    fun err(field: String): String? = errors["items.$key.$field"]
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .cardSurface(c, RoundedCornerShape(16.dp))
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FormField(
                placeholder = "Item ${index + 1} (English name)",
                value = item.nameEn,
                onChangeText = { name -> onChange(key) { it.copy(nameEn = name) } },
                error = err("nameEn"),
                modifier = Modifier.weight(2f),
                small = true,
            )
            RemoveButton(
                label = "Remove ${item.nameEn.ifEmpty { "item ${index + 1}" }}",
                onPress = { onRemove(key) },
            )
        }
        if (item.nameOriginal.isNotEmpty()) {
            SnapText(
                text =
                    item.nameOriginal +
                        (if (item.sizeLabel.isNotEmpty()) ", ${item.sizeLabel}" else ""),
                color = c.muted,
                fontSize = 12f,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FormField(
                label = "Qty",
                value = item.quantity,
                onChangeText = { quantity -> onChange(key) { it.copy(quantity = quantity) } },
                error = err("quantity"),
                keyboardType = "decimal-pad",
                modifier = Modifier.weight(1f),
                small = true,
            )
            Column(
                modifier = Modifier.width(96.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SnapText(text = "Unit", color = c.muted, fontSize = 12f, fontWeight = 500)
                Segmented(
                    options = UNITS,
                    value = item.unit,
                    onChange = { unit -> onChange(key) { it.copy(unit = unit) } },
                    label = { if (it == ItemUnit.KG) "kg" else "pcs" },
                )
            }
            FormField(
                label = if (item.unit == ItemUnit.KG) "$unitName/kg" else "Unit $unitName",
                value = item.unitPrice,
                onChangeText = { price -> onChange(key) { it.copy(unitPrice = price) } },
                error = err("unitPrice"),
                keyboardType = "numeric",
                modifier = Modifier.weight(1f),
                small = true,
            )
            FormField(
                label = "Total $unitName",
                value = item.lineTotal,
                onChangeText = { total -> onChange(key) { it.copy(lineTotal = total) } },
                error = err("lineTotal"),
                keyboardType = "numeric",
                modifier = Modifier.weight(1f),
                small = true,
            )
        }
        Picker(
            label = "Category",
            value = item.category,
            options = categories,
            onChange = { category -> onChange(key) { it.copy(category = category) } },
        )
    }
}

@Composable
private fun CategoryField(
    value: String,
    onChange: (String) -> Unit,
    categories: List<String>,
    error: String? = null,
    required: Boolean = false,
) {
    val c = LocalSnapPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SnapText(
            text = if (required) "Category" else "Category (optional)",
            color = c.muted,
            fontSize = 12f,
            fontWeight = 500,
        )
        Picker(
            label = "Category",
            value = value.ifEmpty { if (required) PICK_CATEGORY else NO_CATEGORY },
            options = if (required) categories else listOf(NO_CATEGORY) + categories,
            onChange = { onChange(if (it == NO_CATEGORY) "" else it) },
        )
        if (error != null) {
            SnapText(text = error, color = c.error, fontSize = 12f)
        }
    }
}

@Composable
private fun CurrencyField(
    value: Currency,
    onChange: (Currency) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SnapText(
            text = "Currency",
            modifier = Modifier.padding(start = 2.dp),
            color = c.muted,
            fontSize = 14f,
            lineHeight = 20f,
        )
        Picker(
            label = "Currency",
            value = value.name,
            options = CURRENCIES.map { it.name },
            onChange = { selected ->
                CURRENCIES.firstOrNull { it.name == selected }?.let(onChange)
            },
        )
    }
}

@Composable
private fun TimeField(
    value: String,
    onChange: (String) -> Unit,
    error: String? = null,
    modifier: Modifier = Modifier,
) {
    val c = LocalSnapPalette.current
    val clock = parseClock(value)
    val shown = if (clock != null) formatClock12(clock.hour, clock.minute) else value.trim().ifEmpty { "Set time" }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SnapText(
            text = "Time",
            modifier = Modifier.padding(start = 2.dp),
            color = c.muted,
            fontSize = 14f,
            lineHeight = 20f,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .background(c.card, RoundedCornerShape(14.dp))
                    .then(
                        Modifier.border(
                            width = 1.dp,
                            color = if (error != null) c.error else c.inputBorder,
                            shape = RoundedCornerShape(14.dp),
                        ),
                    ).clickable(role = Role.Button) {
                        val now = LocalTime.now()
                        Dialogs.openTimePicker(
                            TimePickerOptions(
                                hour = clock?.hour ?: now.hour,
                                minute = clock?.minute ?: now.minute,
                                onPick = { hour, minute -> onChange(formatClock(hour, minute)) },
                            ),
                        )
                    }.semantics { contentDescription = "Time: $shown. Change" }
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SnapText(
                text = shown,
                modifier = Modifier.weight(1f),
                color = if (clock != null) c.text else c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (error != null) {
            SnapText(text = error, color = c.error, fontSize = 12f)
        }
    }
}

@Composable
private fun RemoveButton(
    label: String,
    onPress: () -> Unit,
) {
    val c = LocalSnapPalette.current
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .clickable(role = Role.Button, onClick = onPress)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        MaterialSymbol(name = "close", tint = c.error, size = 22.dp)
    }
}
