package com.snapspend.app.ui.screens.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.getReceipt
import com.snapspend.app.data.matchCandidates
import com.snapspend.app.data.mergeWalletIntoReceipt
import com.snapspend.app.data.toReceiptData
import com.snapspend.app.media.localPhotoUris
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.ImageViewer
import com.snapspend.app.ui.components.LocalImage
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMoney
import com.snapspend.core.totals.receiptTotal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MATCH_RANGES =
    listOf(
        1 to "1 day",
        7 to "1 week",
        31 to "1 month",
    )

private fun whenText(r: StoredReceipt): String = formatLogDate(r.date) + (if (r.time != null) " at ${r.time}" else "")

private fun itemsSummary(r: StoredReceipt): String {
    if (r.items.isEmpty()) return r.category ?: "No items"
    val names = r.items.take(2).map { it.nameEn }
    val more = r.items.size - names.size
    return if (more > 0) "${names.joinToString(", ")} and $more more" else names.joinToString(", ")
}

@Composable
fun WalletMatchScreen(
    container: AppContainer,
    id: String,
    onBack: () -> Unit,
    onMatched: (String, String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val scope = rememberCoroutineScope()
    var loaded by remember(id) { mutableStateOf(false) }
    val wallet by
        produceState<StoredReceipt?>(initialValue = null, id) {
            value = withContext(Dispatchers.IO) { if (id.isEmpty()) null else getReceipt(db, id) }
            loaded = true
        }
    var days by remember { mutableIntStateOf(7) }
    var candidates by remember { mutableStateOf<List<StoredReceipt>?>(null) }
    var viewerUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(id, days) {
        candidates =
            withContext(Dispatchers.IO) {
                if (id.isEmpty()) emptyList() else matchCandidates(db, id, days)
            }
    }
    val currentWallet = wallet
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Match a saved expense", onBack = onBack)
        if (!loaded) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        } else if (currentWallet?.walletKey == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SnapText(text = "This payment no longer exists.")
            }
        } else {
            val list = candidates
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                        .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(c.card, RoundedCornerShape(12.dp))
                            .border(1.dp, c.border, RoundedCornerShape(12.dp))
                            .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SnapText(
                        text = "Google Wallet payment",
                        color = c.muted,
                        fontSize = 13f,
                        fontWeight = 500,
                    )
                    StoreAvatar(store = currentWallet.store, size = 44)
                    SnapText(
                        text = currentWallet.store,
                        color = c.text,
                        fontSize = 18f,
                        fontWeight = 600,
                    )
                    SnapText(
                        text = formatMoney(currentWallet.printedTotal, currencyOf(currentWallet.currency)),
                        color = c.text,
                        fontSize = 28f,
                        fontWeight = 700,
                    )
                    SnapText(text = whenText(currentWallet), color = c.muted)
                }
                SnapText(
                    text = "Pick the matching expense. Tap a photo to zoom.",
                    color = c.muted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((value, label) in MATCH_RANGES) {
                        val selected = value == days
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .background(
                                        if (selected) c.primary else c.field,
                                        RoundedCornerShape(20.dp),
                                    ).clickable(role = Role.RadioButton) { days = value }
                                    .semantics {
                                        contentDescription = "Within $label"
                                    },
                            contentAlignment = Alignment.Center,
                        ) {
                            SnapText(
                                text = "Within $label",
                                color = if (selected) c.onPrimary else c.text,
                                fontSize = 14f,
                                fontWeight = if (selected) 600 else null,
                            )
                        }
                    }
                }
                if (list == null) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = c.primary)
                    }
                } else if (list.isEmpty()) {
                    val label = MATCH_RANGES.firstOrNull { it.first == days }?.second ?: ""
                    SnapText(
                        text = "No matching expense within $label. Try a longer range or scan the receipt.",
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        color = c.muted,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    for (item in list) {
                        val photos = remember(item.imagePaths) { localPhotoUris(item.imagePaths) }
                        val same = item.printedTotal == currentWallet.printedTotal
                        val total = receiptTotal(item.toReceiptData())
                        val currency = currencyOf(item.currency)

                        fun confirm() {
                            val differs = item.printedTotal != currentWallet.printedTotal
                            Dialogs.showAlert(
                                title = "Match this expense?",
                                message =
                                    "${item.store}, ${formatMoney(total, currency)}, ${whenText(item)}\n\n" +
                                        "Merges the ${formatMoney(
                                            currentWallet.printedTotal,
                                            currencyOf(currentWallet.currency),
                                        )} Wallet payment into it." +
                                        (
                                            if (differs) {
                                                "\n\nAmounts differ. Keeps ${formatMoney(total, currency)}."
                                            } else {
                                                ""
                                            }
                                        ),
                                buttons =
                                    listOf(
                                        AlertButton("Cancel", AlertButtonStyle.CANCEL),
                                        AlertButton("Match") {
                                            scope.launch {
                                                val ok =
                                                    withContext(Dispatchers.IO) {
                                                        mergeWalletIntoReceipt(db, currentWallet.id, item.id)
                                                    }
                                                if (!ok) {
                                                    Dialogs.showAlert(
                                                        title = "Could not match",
                                                        message =
                                                            "The payment or the expense has changed. Try again.",
                                                    )
                                                } else {
                                                    onMatched(currentWallet.id, item.id)
                                                }
                                            }
                                        },
                                    ),
                            )
                        }
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(c.card, RoundedCornerShape(12.dp))
                                    .border(
                                        1.dp,
                                        if (same) c.primary else c.border,
                                        RoundedCornerShape(12.dp),
                                    ).clickable(role = Role.Button) { confirm() }
                                    .semantics {
                                        contentDescription =
                                            "${item.store}, ${formatMoney(total, currency)}, ${whenText(item)}. Match"
                                    }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (photos.isNotEmpty()) {
                                Box(
                                    modifier =
                                        Modifier
                                            .clickable(role = Role.Button) {
                                                viewerUris = photos
                                                viewerIndex = 0
                                            }.semantics {
                                                contentDescription = "Receipt photo of ${item.store}"
                                            },
                                ) {
                                    LocalImage(
                                        uri = photos.first(),
                                        modifier = Modifier.size(width = 64.dp, height = 84.dp),
                                        contentScale = ContentScale.Crop,
                                        cornerRadius = 8,
                                        maxEdge = 300,
                                    )
                                }
                            } else {
                                Column(
                                    modifier =
                                        Modifier
                                            .size(width = 64.dp, height = 84.dp)
                                            .background(c.field, RoundedCornerShape(8.dp)),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                                ) {
                                    MaterialSymbol(name = "receipt_long", tint = c.muted, size = 26.dp)
                                    SnapText(text = "No photo", color = c.muted, fontSize = 11f)
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                SnapText(
                                    text = item.store,
                                    color = c.text,
                                    fontSize = 16f,
                                    fontWeight = 600,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                SnapText(
                                    text = whenText(item),
                                    color = c.muted,
                                    fontSize = 13f,
                                )
                                SnapText(
                                    text = itemsSummary(item),
                                    color = c.muted,
                                    fontSize = 13f,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (same) {
                                    SnapText(
                                        text = "Same amount",
                                        modifier = Modifier.padding(top = 2.dp),
                                        color = c.primary,
                                        fontSize = 12f,
                                        fontWeight = 600,
                                    )
                                }
                            }
                            SnapText(
                                text = formatMoney(total, currency),
                                color = c.text,
                                fontSize = 16f,
                                fontWeight = 600,
                            )
                        }
                    }
                }
            }
            ImageViewer(uris = viewerUris, index = viewerIndex, onClose = { viewerIndex = null })
        }
    }
}
