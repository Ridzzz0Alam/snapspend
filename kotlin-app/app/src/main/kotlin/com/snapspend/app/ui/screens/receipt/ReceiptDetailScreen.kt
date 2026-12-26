package com.snapspend.app.ui.screens.receipt

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.deleteReceipt
import com.snapspend.app.data.getReceipt
import com.snapspend.app.data.receiptKindOf
import com.snapspend.app.data.saveStoreAlias
import com.snapspend.app.data.setWalletNoReceipt
import com.snapspend.app.data.toReceiptData
import com.snapspend.app.data.updateReceipt
import com.snapspend.app.media.localPhotoUris
import com.snapspend.app.media.rememberExpensePhotos
import com.snapspend.app.media.toReceiptInput
import com.snapspend.app.ui.LiveLists
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.ImageViewer
import com.snapspend.app.ui.components.LocalImage
import com.snapspend.app.ui.components.ReceiptForm
import com.snapspend.app.ui.components.Segmented
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.rememberLiveLists
import com.snapspend.app.ui.rememberReceiptMediaController
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.TransferLike
import com.snapspend.core.balance.transferDetail
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.items.PASS_CATEGORY
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMoney
import com.snapspend.core.money.realCard
import com.snapspend.core.receipt.ExpenseMode
import com.snapspend.core.receipt.draftFromStored
import com.snapspend.core.receipt.draftMode
import com.snapspend.core.receipt.validateDraft
import com.snapspend.core.receipt.withMode
import com.snapspend.core.sync.parsePhotoNames
import com.snapspend.core.totals.receiptTotal
import com.snapspend.core.totals.sanityCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReceiptDetailScreen(
    container: AppContainer,
    id: String,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenWalletCloud: (String) -> Unit,
    onOpenWalletMatch: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val lists = rememberLiveLists(db)
    var stored by remember { mutableStateOf<StoredReceipt?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            stored = withContext(Dispatchers.IO) { getReceipt(db, id) }
            loaded = true
        }
    }

    LaunchedEffect(id) { reload() }

    val title =
        when {
            !loaded || stored == null -> "Receipt"
            editing -> if (stored?.kind == "transfer") "Edit transfer" else "Edit expense"
            stored?.kind == "transfer" -> "Transfer"
            else -> "Expense"
        }
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = title, onBack = onBack)
        val current = stored
        when {
            !loaded || !lists.loaded -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.primary)
                }
            }
            current == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SnapText(text = "This expense no longer exists.")
                    SnapButton(label = "Back", onClick = onBack)
                }
            }
            editing -> {
                key(current.updatedAt) {
                    DetailForm(
                        container = container,
                        stored = current,
                        lists = lists,
                        onSaved = {
                            stored = it
                            editing = false
                        },
                        onCancel = { editing = false },
                        onBack = onBack,
                    )
                }
            }
            else -> {
                ReceiptView(
                    container = container,
                    stored = current,
                    onEdit = { editing = true },
                    onReload = ::reload,
                    onBack = onBack,
                    onHome = onHome,
                    onOpenWalletCloud = onOpenWalletCloud,
                    onOpenWalletMatch = onOpenWalletMatch,
                )
            }
        }
    }
}

@Composable
private fun ReceiptView(
    container: AppContainer,
    stored: StoredReceipt,
    onEdit: () -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenWalletCloud: (String) -> Unit,
    onOpenWalletMatch: (String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val db = container.database
    val scope = rememberCoroutineScope()
    val images = rememberExpensePhotos(container, stored.id, stored.imagePaths, stored.photos)
    var viewer by remember { mutableStateOf<Int?>(null) }
    var attachError by remember { mutableStateOf<String?>(null) }
    val media =
        rememberReceiptMediaController(container) {
            onHome()
        }
    val data = stored.toReceiptData()
    val total = receiptTotal(data)
    val currency = currencyOf(stored.currency)

    fun money(value: Long): String = formatMoney(value, currency)
    val check = if (stored.kind == "scanned") sanityCheck(data) else null
    val method = stored.paymentMethod?.replaceFirstChar { it.uppercaseChar() }
    val payment =
        if (stored.cardLast4 != null) {
            "${method ?: "Card"} •••• ${realCard(stored.cardLast4)}"
        } else {
            method ?: ""
        }
    val walletOnly = stored.walletKey != null && stored.kind == "manual"
    val needsReceipt = walletOnly && stored.walletNoReceipt != true
    val markedNoReceipt = walletOnly && stored.walletNoReceipt == true
    val validFrom = stored.validFrom
    val validUntil = stored.validUntil
    val category = stored.category
    val note = stored.note
    val walletDescriptor = stored.walletDescriptor

    fun receiptAvailable() {
        val reopen = { then: () -> Unit ->
            {
                if (markedNoReceipt) {
                    scope.launch {
                        withContext(Dispatchers.IO) { setWalletNoReceipt(db, stored.id, false) }
                        onReload()
                        then()
                    }
                } else {
                    then()
                }
            }
        }
        Dialogs.showAlert(
            title = "Add receipt",
            message = "Choose how to add the receipt.",
            buttons =
                listOf(
                    AlertButton("Scan receipt") {
                        reopen {
                            attachError = null
                            media.scan(stored.id) { attachError = it }
                        }()
                    },
                    AlertButton("From Cloud") { onOpenWalletCloud(stored.id) },
                    AlertButton("From gallery") {
                        reopen {
                            attachError = null
                            media.galleryAttach(stored.id)
                        }()
                    },
                    AlertButton("Match a saved expense") { onOpenWalletMatch(stored.id) },
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                ),
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
                .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .cardSurface(c, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StoreAvatar(store = stored.store, size = 46)
            SnapText(text = stored.store, color = c.text, fontSize = 19f, fontWeight = 700)
            val kindSuffix =
                when {
                    stored.kind == "transfer" -> ", transfer"
                    stored.kind != "scanned" -> ", ${if (stored.kind == "manual") "manual" else "total only"}"
                    else -> ""
                }
            SnapText(
                text =
                    formatLogDate(stored.date) +
                        (if (stored.time != null) " at ${stored.time}" else "") +
                        kindSuffix,
                color = c.muted,
            )
            SnapText(
                text = money(total),
                modifier = Modifier.padding(top = 2.dp),
                color = c.link,
                fontSize = 26f,
                fontWeight = 700,
            )
            if (stored.kind == "transfer") {
                SnapText(
                    text =
                        transferDetail(
                            TransferLike(
                                printedTotal = stored.printedTotal,
                                transferFee = stored.transferFee,
                                receivedAmount = stored.receivedAmount,
                                receivedCurrency = stored.receivedCurrency,
                            ),
                            currency,
                        ) + ". Not counted as spending.",
                    color = c.muted,
                    textAlign = TextAlign.Center,
                )
            }
            if (!validFrom.isNullOrEmpty() && !validUntil.isNullOrEmpty()) {
                SnapText(
                    text = "Valid ${formatLogDate(validFrom)} to ${formatLogDate(validUntil)}",
                    color = c.muted,
                    textAlign = TextAlign.Center,
                )
            }
            if (payment.isNotEmpty()) {
                SnapText(text = payment, color = c.muted)
            }
            if (!category.isNullOrEmpty()) {
                Box(
                    modifier =
                        Modifier
                            .padding(top = 2.dp)
                            .background(c.field, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    SnapText(text = category, color = c.text, fontSize = 12f, fontWeight = 600)
                }
            }
            if (stored.walletKey != null) {
                Box(
                    modifier =
                        Modifier
                            .padding(top = 2.dp)
                            .background(c.primarySoft, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    SnapText(
                        text =
                            "Paid with Google Wallet" +
                                (
                                    if (!stored.walletDescriptor.isNullOrEmpty()) {
                                        "  (${stored.walletDescriptor})"
                                    } else {
                                        ""
                                    }
                                ),
                        color = c.onPrimarySoft,
                        fontSize = 12f,
                        fontWeight = 600,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        if (check != null && !check.ok) {
            Banner(
                tone = BannerTone.WARN,
                text = "Items total ${money(check.computed)} vs receipt ${money(check.printed)}.",
            )
        }

        if (stored.items.isNotEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                SnapText(
                    text = "${stored.items.size} item${if (stored.items.size == 1) "" else "s"}".uppercase(),
                    modifier = Modifier.padding(bottom = 4.dp),
                    color = c.muted,
                    fontSize = 11f,
                    fontWeight = 600,
                    letterSpacing = 0.5f,
                )
                for (item in stored.items) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawLine(
                                        color = c.border,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 0.5.dp.toPx(),
                                    )
                                }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            SnapText(
                                text =
                                    item.nameEn +
                                        (if (!item.sizeLabel.isNullOrEmpty()) " ${item.sizeLabel}" else ""),
                                color = c.text,
                                fontSize = 14f,
                                fontWeight = 600,
                            )
                            SnapText(
                                text =
                                    quantityText(item.unit, item.quantity, item.unitPrice, ::money) +
                                        (if (!item.nameOriginal.isNullOrEmpty()) ", ${item.nameOriginal}" else ""),
                                color = c.muted,
                                fontSize = 13f,
                            )
                            SnapText(text = item.category, color = c.muted, fontSize = 12f)
                        }
                        SnapText(
                            text = money(item.lineTotal),
                            color = c.text,
                            fontSize = 14f,
                            fontWeight = 700,
                        )
                    }
                }
                for (adjustment in stored.adjustments) {
                    val type = adjustment.type
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawLine(
                                        color = c.border,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 0.5.dp.toPx(),
                                    )
                                }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SnapText(
                            text =
                                adjustment.label + (if (type == "points") " (points)" else ""),
                            modifier = Modifier.weight(1f),
                            color = c.text,
                        )
                        val prefix =
                            if (type == "discount") {
                                "−"
                            } else if (type == "charge") {
                                "+"
                            } else {
                                ""
                            }
                        SnapText(
                            text = "$prefix${money(adjustment.amount)}",
                            color = if (type == "discount") c.ok else c.text,
                            fontSize = 14f,
                            fontWeight = 700,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SnapText(text = "TOTAL", color = c.text, fontSize = 15f, fontWeight = 700)
                    SnapText(text = money(total), color = c.text, fontSize = 15f, fontWeight = 700)
                }
            }
        }

        if (!note.isNullOrEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                SnapText(
                    text = "Note".uppercase(),
                    modifier = Modifier.padding(bottom = 4.dp),
                    color = c.muted,
                    fontSize = 11f,
                    fontWeight = 600,
                    letterSpacing = 0.5f,
                )
                SnapText(text = note, color = c.text)
            }
        }

        if (images.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                images.forEachIndexed { index, uri ->
                    LocalImage(
                        uri = uri,
                        modifier =
                            Modifier
                                .width(126.dp)
                                .height(168.dp)
                                .clickable(role = Role.Button) { viewer = index }
                                .semantics {
                                    contentDescription = "Receipt page ${index + 1}, open full screen"
                                },
                        contentScale = ContentScale.Crop,
                        cornerRadius = 12,
                        maxEdge = 600,
                    )
                }
            }
            SnapText(text = "Tap a page to zoom.", color = c.muted, fontSize = 12f)
        }

        if (attachError != null) {
            SnapText(text = attachError!!, color = c.error)
        }

        if (walletOnly) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SnapButton(
                    label = "Receipt available",
                    kind = if (needsReceipt) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                    onClick = ::receiptAvailable,
                    modifier = Modifier.fillMaxWidth(),
                )
                SnapButton(
                    label = "Receipt not available",
                    kind = if (markedNoReceipt) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val wasMarked = markedNoReceipt
                        scope.launch {
                            if (!wasMarked) {
                                withContext(Dispatchers.IO) {
                                    setWalletNoReceipt(db, stored.id, true)
                                }
                            }
                            onBack()
                            showToast(
                                if (wasMarked) {
                                    "Already marked as no receipt"
                                } else {
                                    "Marked as no receipt"
                                },
                                ToastTone.OK,
                            )
                        }
                    },
                )
                SnapButton(
                    label = "Edit expense",
                    kind = ButtonKind.SECONDARY,
                    onClick = onEdit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            SnapButton(
                label = "Edit expense",
                kind = ButtonKind.SECONDARY,
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
    ImageViewer(uris = images, index = viewer, onClose = { viewer = null })
}

private fun fixed3(value: Double): String = BigDecimal(value).setScale(3, RoundingMode.HALF_UP).toPlainString()

private fun numberText(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }

private fun quantityText(
    unit: String,
    quantity: Double,
    unitPrice: Long?,
    money: (Long) -> String,
): String {
    if (unit == "kg") {
        val price = unitPrice?.let { " × ${money(it)}/kg" } ?: ""
        return "${fixed3(quantity)} kg$price"
    }
    if (quantity == 1.0) return "1 pcs"
    val price = unitPrice?.let { money(it) } ?: ""
    return "${numberText(quantity)} × $price".trim()
}

private sealed interface EditOutcome {
    data class Saved(
        val stored: StoredReceipt,
    ) : EditOutcome

    data class Error(
        val text: String,
    ) : EditOutcome
}

@Composable
private fun DetailForm(
    container: AppContainer,
    stored: StoredReceipt,
    lists: LiveLists,
    onSaved: (StoredReceipt) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    // Shown: also pages only the server has. Saved: only the files on this phone.
    val images = rememberExpensePhotos(container, stored.id, stored.imagePaths, stored.photos)
    val localImages = remember(stored.imagePaths) { localPhotoUris(stored.imagePaths) }
    val hasPhotos = localImages.isNotEmpty() || parsePhotoNames(stored.photos).isNotEmpty()
    var viewer by remember { mutableStateOf<Int?>(null) }
    var draft by remember {
        mutableStateOf(
            draftFromStored(stored.toReceiptData()) {
                com.snapspend.app.data
                    .newId()
            },
        )
    }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var message by remember { mutableStateOf<Pair<BannerTone, String>?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val canChangeType = stored.items.isEmpty() && stored.kind != "scanned"
    val walletDescriptor = stored.walletDescriptor
    val mode = draftMode(draft)
    val expenseKind =
        if (stored.kind == "transfer") {
            if (hasPhotos) ReceiptKind.TOTAL_ONLY else ReceiptKind.MANUAL
        } else {
            receiptKindOf(stored.kind) ?: ReceiptKind.SCANNED
        }

    fun save() {
        if (saving) return
        val result =
            validateDraft(
                draft.copy(
                    kind = if (mode == ExpenseMode.TRANSFER) ReceiptKind.TRANSFER else expenseKind,
                ),
                lists.aliases,
                lists.categories,
            )
        if (!result.ok) {
            errors = result.errors
            message = BannerTone.ERROR to "Fix ${result.errors.size} highlighted field(s) first."
            return
        }
        errors = emptyMap()
        val input = requireNotNull(result.input)
        val descriptor = walletDescriptor
        saving = true
        scope.launch {
            val outcome =
                withContext(Dispatchers.IO) {
                    try {
                        val ok =
                            updateReceipt(
                                db,
                                stored.id,
                                input.toReceiptInput(localImages.ifEmpty { null }),
                            )
                        val newStore = input.store.trim()
                        if (ok && descriptor != null && newStore.isNotEmpty() && newStore != stored.store) {
                            saveStoreAlias(
                                db,
                                com.snapspend.core.receipt
                                    .StoreAlias(descriptor, newStore),
                            )
                        }
                        val fresh = if (ok) getReceipt(db, stored.id) else null
                        if (fresh == null) {
                            EditOutcome.Error("This receipt was deleted. Nothing saved.")
                        } else {
                            EditOutcome.Saved(fresh)
                        }
                    } catch (e: Exception) {
                        EditOutcome.Error(
                            "Could not save." + (e.message?.let { "\n($it)" } ?: ""),
                        )
                    }
                }
            saving = false
            when (outcome) {
                is EditOutcome.Error -> message = BannerTone.ERROR to outcome.text
                is EditOutcome.Saved -> {
                    val fresh = outcome.stored
                    draft =
                        draftFromStored(fresh.toReceiptData()) {
                            com.snapspend.app.data
                                .newId()
                        }
                    dirty = false
                    message = null
                    onSaved(fresh)
                }
            }
        }
    }

    fun cancel() {
        if (!dirty) {
            onCancel()
            return
        }
        Dialogs.showAlert(
            title = "Discard changes?",
            message = "Your edits to this expense will be lost.",
            buttons =
                listOf(
                    AlertButton("Keep editing", AlertButtonStyle.CANCEL),
                    AlertButton("Discard", AlertButtonStyle.DESTRUCTIVE) { onCancel() },
                ),
        )
    }

    fun confirmDelete() {
        Dialogs.showAlert(
            title = "Delete expense?",
            message =
                "${stored.store}, ${formatLogDate(stored.date)}, " +
                    "${formatMoney(receiptTotal(stored.toReceiptData()), currencyOf(stored.currency))}. " +
                    "This removes it from all totals.",
            buttons =
                listOf(
                    AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    AlertButton("Delete", AlertButtonStyle.DESTRUCTIVE) {
                        scope.launch {
                            withContext(Dispatchers.IO) { deleteReceipt(db, stored.id) }
                            onBack()
                        }
                    },
                ),
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
                .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (images.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                images.forEachIndexed { index, uri ->
                    LocalImage(
                        uri = uri,
                        modifier =
                            Modifier
                                .width(126.dp)
                                .height(168.dp)
                                .clickable(role = Role.Button) { viewer = index }
                                .semantics {
                                    contentDescription = "Receipt page ${index + 1}, open full screen"
                                },
                        contentScale = ContentScale.Crop,
                        cornerRadius = 12,
                        maxEdge = 600,
                    )
                }
            }
            SnapText(text = "Tap a page to zoom.", color = c.muted, fontSize = 12f)
        } else {
            SnapText(
                text = if (hasPhotos) "The photo isn't on this phone yet." else "No photo for this receipt.",
                color = c.muted,
            )
        }

        if (canChangeType && !draft.simple) {
            Segmented(
                options = listOf(ExpenseMode.EXPENSE, ExpenseMode.TRANSFER, ExpenseMode.PASS),
                value = mode,
                onChange = { next ->
                    errors = emptyMap()
                    draft =
                        withMode(
                            draft,
                            next,
                            if (lists.categories.contains(PASS_CATEGORY)) PASS_CATEGORY else "",
                        )
                    dirty = true
                    message = null
                },
                label = {
                    when (it) {
                        ExpenseMode.EXPENSE -> "Expense"
                        ExpenseMode.TRANSFER -> "Transfer"
                        ExpenseMode.PASS -> "Pass"
                    }
                },
            )
        }
        if ((canChangeType || draft.simple) && mode == ExpenseMode.TRANSFER && stored.kind != "transfer") {
            Banner(
                tone = BannerTone.OK,
                text = "Transfers leave spending totals. Your balance stays the same.",
            )
        }

        ReceiptForm(
            db = db,
            lists = lists,
            draft = draft,
            onChange = {
                draft = it
                dirty = true
                message = null
            },
            errors = errors,
            showItems = !draft.simple && (stored.kind == "scanned" || stored.items.isNotEmpty()),
            excludeId = stored.id,
        )

        if (message != null) {
            Banner(tone = message!!.first, text = message!!.second)
        }
        if (!dirty && message == null) {
            SnapText(
                text = "Saved ${savedAtText(stored.updatedAt)}",
                color = c.muted,
                fontSize = 12f,
            )
        }
        SnapButton(
            label = "Save changes",
            onClick = ::save,
            disabled = !dirty || saving,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        SnapButton(
            label = "Cancel",
            kind = ButtonKind.SECONDARY,
            onClick = ::cancel,
            disabled = saving,
            modifier = Modifier.fillMaxWidth(),
        )
        SnapButton(
            label = "Delete receipt",
            kind = ButtonKind.DANGER,
            onClick = ::confirmDelete,
            disabled = saving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    ImageViewer(uris = images, index = viewer, onClose = { viewer = null })
}

private fun savedAtText(ms: Long): String {
    val locale = Locale.getDefault()
    val pattern = DateFormat.getBestDateTimePattern(locale, "yMdjms")
    return SimpleDateFormat(pattern, locale).format(Date(ms))
}
