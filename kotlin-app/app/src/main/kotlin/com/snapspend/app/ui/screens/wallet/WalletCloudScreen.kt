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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.StoredReceipt
import com.snapspend.app.data.fitsCurrency
import com.snapspend.app.data.getReceipt
import com.snapspend.app.data.listGalleryRows
import com.snapspend.app.data.mergeWalletIntoReceipt
import com.snapspend.app.data.toReceiptData
import com.snapspend.app.media.PhotoState
import com.snapspend.app.media.fileExists
import com.snapspend.app.media.rememberPhoto
import com.snapspend.app.ui.components.AlertButton
import com.snapspend.app.ui.components.AlertButtonStyle
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.EmptyStateGraphic
import com.snapspend.app.ui.components.ImageViewer
import com.snapspend.app.ui.components.MaterialSymbol
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.StoreAvatar
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.format.formatLogDate
import com.snapspend.core.misc.GalleryMonth
import com.snapspend.core.misc.GalleryTile
import com.snapspend.core.misc.buildGallery
import com.snapspend.core.misc.photoCountLabel
import com.snapspend.core.money.currencyOf
import com.snapspend.core.money.formatMoney
import com.snapspend.core.totals.monthLabel
import com.snapspend.core.totals.receiptTotal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun whenText(r: StoredReceipt): String = formatLogDate(r.date) + (if (r.time != null) " at ${r.time}" else "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletCloudScreen(
    container: AppContainer,
    id: String,
    onBack: () -> Unit,
    onMatched: (String, String) -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val cache = container.photoCache
    val scope = rememberCoroutineScope()
    val version by db.receiptDao().liveVersionFlow().collectAsStateWithLifecycle(initialValue = "")
    var attempt by remember { mutableStateOf(0) }
    var loaded by remember(id) { mutableStateOf(false) }
    val wallet by
        produceState<StoredReceipt?>(initialValue = null, id) {
            value = withContext(Dispatchers.IO) { if (id.isEmpty()) null else getReceipt(db, id) }
            loaded = true
        }
    val months by
        produceState<List<GalleryMonth>>(initialValue = emptyList(), version, attempt) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        buildGallery(listGalleryRows(db), ::fileExists)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
        }
    var viewerUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val width = LocalConfiguration.current.screenWidthDp.dp
    val tileWidth = (width - 24.dp - 12.dp) / 3

    fun viewable(tile: GalleryTile): List<String> = tile.pages.mapNotNull { it.localUri ?: cache.cachedPhotoUri(it.key) }

    val currentWallet = wallet
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "From Cloud", onBack = onBack)
        if (!loaded) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        } else if (currentWallet?.walletKey == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SnapText(text = "This payment no longer exists.")
            }
        } else {
            fun pick(tile: GalleryTile) {
                val pages = viewable(tile)
                val viewButtons =
                    if (pages.isNotEmpty()) {
                        listOf(
                            AlertButton("View photo") {
                                viewerUris = pages
                                viewerIndex = 0
                            },
                        )
                    } else {
                        emptyList()
                    }
                if (tile.linked) {
                    Dialogs.showAlert(
                        title = "Already linked",
                        message = "${tile.store} (${formatLogDate(tile.date)}) is already linked to a Wallet payment.",
                        buttons = viewButtons + AlertButton("OK", AlertButtonStyle.CANCEL),
                    )
                    return
                }
                scope.launch {
                    val r = withContext(Dispatchers.IO) { getReceipt(db, tile.receiptId) } ?: return@launch
                    val total = receiptTotal(r.toReceiptData())
                    val currency = currencyOf(r.currency)
                    if (!fitsCurrency(currentWallet, r)) {
                        Dialogs.showAlert(
                            title = "Different currency",
                            message =
                                "This expense is in ${currency.name}, the payment in ${currentWallet.currency}. " +
                                    "They can't be the same purchase.",
                            buttons = viewButtons + AlertButton("OK", AlertButtonStyle.CANCEL),
                        )
                        return@launch
                    }
                    val differs = r.printedTotal != currentWallet.printedTotal
                    Dialogs.showAlert(
                        title = "Use this receipt?",
                        message =
                            "${r.store}, ${formatMoney(total, currency)}, ${whenText(r)}\n\n" +
                                "Merges the ${formatMoney(
                                    currentWallet.printedTotal,
                                    currencyOf(currentWallet.currency),
                                )} Wallet payment into this expense." +
                                (
                                    if (differs) {
                                        "\n\nAmounts differ. Keeps ${formatMoney(total, currency)}."
                                    } else {
                                        ""
                                    }
                                ),
                        buttons =
                            listOf(
                                AlertButton("Use this receipt") {
                                    scope.launch {
                                        val ok =
                                            withContext(Dispatchers.IO) {
                                                mergeWalletIntoReceipt(db, currentWallet.id, r.id)
                                            }
                                        if (!ok) {
                                            Dialogs.showAlert(
                                                title = "Could not add",
                                                message =
                                                    "The payment or the expense has changed. Try again.",
                                            )
                                        } else {
                                            onMatched(currentWallet.id, r.id)
                                        }
                                    }
                                },
                            ) + viewButtons + AlertButton("Cancel", AlertButtonStyle.CANCEL),
                    )
                }
            }
            PullToRefreshBox(
                isRefreshing = false,
                onRefresh = { attempt += 1 },
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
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
                        text = "Tap a receipt photo to match this payment.",
                        color = c.muted,
                    )
                    if (months.isEmpty()) {
                        EmptyStateGraphic(
                            kind = "receipts",
                            title = "No receipt photos yet",
                            subtitle = "Scanned receipt photos appear here.",
                        )
                    } else {
                        for (month in months) {
                            val photoCount = month.tiles.sumOf { it.pages.size }
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                SnapText(
                                    text = monthLabel(month.month),
                                    color = c.text,
                                    fontSize = 16f,
                                    fontWeight = 700,
                                )
                                SnapText(
                                    text = photoCountLabel(photoCount),
                                    color = c.muted,
                                    fontSize = 13f,
                                )
                            }
                            month.tiles.chunked(3).forEach { rowTiles ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (tile in rowTiles) {
                                        CloudTile(
                                            tile = tile,
                                            cache = cache,
                                            attempt = attempt,
                                            size = tileWidth,
                                            onPress = { pick(tile) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            ImageViewer(uris = viewerUris, index = viewerIndex, onClose = { viewerIndex = null })
        }
    }
}

@Composable
private fun CloudTile(
    tile: GalleryTile,
    cache: com.snapspend.app.media.PhotoCache,
    attempt: Int,
    size: androidx.compose.ui.unit.Dp,
    onPress: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val first = tile.pages.first()
    val photo = rememberPhoto(first.localUri, first.key, attempt, cache)
    val day = "${tile.date.drop(8).take(2)}/${tile.date.drop(5).take(2)}"
    val pages = tile.pages.size
    val label =
        "${tile.store}, $day${if (pages > 1) ", $pages pages" else ""}" +
            (if (tile.linked) ", already has a payment" else "") +
            ". Use this receipt"
    Box(
        modifier =
            Modifier
                .width(size)
                .height(size * 1.3f)
                .clip(RoundedCornerShape(12.dp))
                .background(c.field)
                .alpha(if (tile.linked) 0.45f else 1f)
                .clickable(role = Role.Button, onClick = onPress)
                .semantics { contentDescription = label },
    ) {
        when (photo) {
            is PhotoState.Ready -> {
                com.snapspend.app.ui.components.LocalImage(
                    uri = photo.uri,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    maxEdge = 600,
                )
            }
            is PhotoState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.muted, strokeWidth = 2.dp)
                }
            }
            PhotoState.Missing, PhotoState.Error -> {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(start = 6.dp, end = 6.dp, bottom = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    MaterialSymbol(name = "cloud_off", tint = c.muted, size = 24.dp)
                    SnapText(
                        text = if (photo == PhotoState.Missing) "Not on the server" else "Could not load",
                        color = c.muted,
                        fontSize = 11f,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (pages > 1) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0x8C000000), RoundedCornerShape(11.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                SnapText(
                    text = pages.toString(),
                    color = Color.White,
                    fontSize = 11f,
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0x8C000000))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            SnapText(
                text = tile.store,
                color = Color.White,
                fontSize = 11f,
                fontWeight = 700,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SnapText(
                text = if (tile.linked) "$day, paid" else day,
                color = Color.White,
                fontSize = 11f,
            )
        }
    }
}
