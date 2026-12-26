package com.snapspend.app.ui.screens.balance

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.snapspend.app.AppContainer
import com.snapspend.app.data.addBalanceEntry
import com.snapspend.app.data.getCardBalances
import com.snapspend.app.data.inTx
import com.snapspend.app.data.listCards
import com.snapspend.app.data.saveCard
import com.snapspend.app.media.CardPhoto
import com.snapspend.app.media.CardPhotoDraft
import com.snapspend.app.media.cardPhotoColor
import com.snapspend.app.media.cardPhotoOf
import com.snapspend.app.media.cardScannerOptions
import com.snapspend.app.media.coveredCardPhoto
import com.snapspend.app.media.findActivity
import com.snapspend.app.media.loadPickedPicture
import com.snapspend.app.media.parseScannerResult
import com.snapspend.app.media.readCardPhoto
import com.snapspend.app.media.readPickedCard
import com.snapspend.app.media.startDocumentScanIntent
import com.snapspend.app.media.turnedCardPhoto
import com.snapspend.app.ui.appViewModel
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Dialogs
import com.snapspend.app.ui.components.FormField
import com.snapspend.app.ui.components.Picker
import com.snapspend.app.ui.components.Segmented
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.balance.BalanceCard
import com.snapspend.core.balance.BalanceEntry
import com.snapspend.core.balance.BalanceKind
import com.snapspend.core.balance.BalanceSummary
import com.snapspend.core.balance.CardBalance
import com.snapspend.core.balance.CropFrame
import com.snapspend.core.balance.INK_DARK
import com.snapspend.core.balance.INK_LIGHT
import com.snapspend.core.balance.MAX_CARD_NAME
import com.snapspend.core.balance.addCardNumber
import com.snapspend.core.balance.cardProblem
import com.snapspend.core.balance.firstCrop
import com.snapspend.core.balance.isBuiltInCard
import com.snapspend.core.money.CURRENCIES
import com.snapspend.core.money.Currency
import com.snapspend.core.money.currencyOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Adds a card, or changes the name, look and numbers of one (D134). */
@Composable
fun CardEditScreen(
    container: AppContainer,
    cardParam: String?,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val db = container.database
    val vm: CardEditViewModel = appViewModel { CardEditViewModel(container, cardParam) }
    val isNew = cardParam == null
    var cards by remember { mutableStateOf<List<BalanceCard>?>(null) }
    var balance by remember { mutableStateOf<CardBalance?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf<String?>(CARD_COLORS.first()) }
    var color2 by rememberSaveable { mutableStateOf<String?>(null) }
    var ink by rememberSaveable { mutableStateOf<String?>(null) }
    var numbers by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(Currency.HUF) }
    var amount by rememberSaveable { mutableStateOf("") }
    var filled by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Until the owner picks a colour for a new card, it takes the photo's (D146).
    var colorPicked by rememberSaveable { mutableStateOf(!isNew) }
    LaunchedEffect(cardParam) {
        val (all, own) =
            withContext(Dispatchers.IO) { listCards(db) to getCardBalances(db).firstOrNull { it.card.id == cardParam } }
        if (own != null) {
            balance = own
        }
        // Coming back from the scanner can start the screen again; what was typed stays.
        if (own != null && !filled) {
            filled = true
            name = own.card.title
            color = own.card.color
            color2 = own.card.color2
            ink = own.card.ink
            numbers = own.card.numbers.joinToString(", ")
            currency = own.currency
        }
        cards = all
    }

    fun save(all: List<BalanceCard>) {
        val value = if (isNew) parseAmount(amount, currency) else 0L
        error = cardProblem(cardParam, name, numbers, all) ?: if (value == null) amountProblem(currency) else null
        if (error != null || value == null) return
        vm.save(name, color, numbers, color2, ink, firstBalance = if (isNew) value else null, currency = currency)
    }
    // Only while this screen is open: when the owner already left, there is nothing to close.
    LaunchedEffect(vm.saved) { if (vm.saved) onBack() }

    val scan = rememberCardScan(onScanned = vm::read, onError = { vm.problem = it })
    val gallery =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) vm.pick(uri.toString())
        }
    val draft = vm.draft
    if (draft != null) {
        CardPhotoReview(
            draft = draft,
            busy = vm.reading,
            onCovers = { vm.draft = draft.copy(covers = it) },
            onTurn = vm::turnDraft,
            onCancel = { vm.draft = null },
            onUse = {
                vm.useDraft { photoColor ->
                    draft.last4?.let { numbers = addCardNumber(numbers, it) }
                    if (!colorPicked) {
                        color = photoColor
                        color2 = null
                    }
                }
            },
        )
        return
    }
    val picked = vm.picked
    if (picked != null) {
        CardCropScreen(
            picture = picked,
            frame = vm.frame,
            busy = vm.reading,
            onFrame = { vm.frame = it },
            onCancel = vm::dropPicked,
            onUse = vm::cropPicked,
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas).navigationBarsPadding()) {
        TopBar(title = if (isNew) "Add card" else "Edit card", onBack = onBack)
        val all = cards ?: return@Column
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val card = BalanceCard(cardParam ?: "", name.ifBlank { "Card name" }, color, color2 = color2, ink = ink)
            CardFace(
                balance = balance?.copy(card = card) ?: previewBalance(card, currency, parseAmount(amount, currency)),
                modifier = Modifier.padding(horizontal = 24.dp),
                photo = vm.photo,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SnapButton(
                    label = if (vm.reading) "Reading" else "Take photo",
                    kind = ButtonKind.SECONDARY,
                    disabled = vm.reading || vm.saving,
                    onClick = {
                        vm.problem = null
                        scan()
                    },
                    modifier = Modifier.weight(1f),
                )
                SnapButton(
                    label = "From gallery",
                    kind = ButtonKind.SECONDARY,
                    disabled = vm.reading || vm.saving,
                    onClick = {
                        vm.problem = null
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (vm.photo != null) {
                SnapButton(
                    label = "Remove photo",
                    kind = ButtonKind.SECONDARY,
                    disabled = vm.reading || vm.saving,
                    onClick = vm::removePhoto,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            vm.problem?.let { Banner(text = it, tone = BannerTone.ERROR) }
            vm.photo?.let {
                SnapText(
                    text = "The photo stays on this phone. Your other phone shows the look below.",
                    color = c.muted,
                    fontSize = 13f,
                    lineHeight = 19f,
                )
            }
            FormField(
                label = "Name",
                value = name,
                onChangeText = { name = it.take(MAX_CARD_NAME) },
                placeholder = "OTP",
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("Look")
                ColorChoice(
                    selected = color,
                    withDesign = cardParam != null && isBuiltInCard(cardParam),
                    withWiseGreen = true,
                    onSelect = {
                        color = it
                        colorPicked = true
                        if (it == null || it == WISE_GREEN_COLOR) color2 = null
                    },
                )
                if (color != null && (color != WISE_GREEN_COLOR || color2 != null)) {
                    Segmented(
                        options = listOf(false, true),
                        value = color2 != null,
                        onChange = { two ->
                            colorPicked = true
                            color2 = if (two) color2 ?: CARD_COLORS.first { it != color } else null
                        },
                        label = { if (it) "Two colours" else "One colour" },
                    )
                }
            }
            color2?.let { second ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Second colour")
                    ColorChoice(selected = second, withDesign = false, withWiseGreen = false, onSelect = { color2 = it })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("Text on the card")
                Segmented(
                    options = listOf(null, INK_LIGHT, INK_DARK),
                    value = ink,
                    onChange = { ink = it },
                    label = {
                        when (it) {
                            INK_LIGHT -> "Light"
                            INK_DARK -> "Dark"
                            else -> "Automatic"
                        }
                    },
                )
            }
            if (isNew) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("Currency")
                    Picker(
                        label = "Currency",
                        value = currency.name,
                        options = CURRENCIES.map { it.name },
                        onChange = { currency = currencyOf(it) },
                    )
                }
                FormField(
                    label = "Current balance (${currencyName(currency)})",
                    value = amount,
                    onChangeText = { amount = it },
                    keyboardType = if (currency == Currency.HUF) "number-pad" else "decimal-pad",
                    placeholder = if (currency == Currency.HUF) "78000" else "120.50",
                )
            }
            FormField(
                label = "Last 4 digits (optional)",
                value = numbers,
                onChangeText = { numbers = it },
                placeholder = "1234, 5678",
            )
            vm.readLast4?.let {
                Banner(text = "Read $it from your card. Check before saving.", tone = BannerTone.OK)
            }
            if (vm.numberMissed) {
                Banner(text = "Couldn't read card number. Enter the last 4 digits.", tone = BannerTone.WARN)
            }
            SnapText(
                text =
                    "Expenses paid with these digits deduct from this card. Phone payments can print another number: " +
                        "enter both, with a comma between them.",
                color = c.muted,
                fontSize = 13f,
                lineHeight = 19f,
            )
            error?.let { Banner(text = it, tone = BannerTone.ERROR) }
            SnapButton(
                label = if (isNew) "Add card" else "Save",
                onClick = { save(all) },
                disabled = vm.saving || vm.reading,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** What the card will look like once it is saved. */
private fun previewBalance(
    card: BalanceCard,
    currency: Currency,
    amount: Long?,
): CardBalance {
    val since = BalanceEntry("", BalanceKind.SET, amount ?: 0, null, 0, null, card.id, currency)
    return CardBalance(card, currency, BalanceSummary(amount ?: 0, since, 0, 0), emptyMap())
}

@Composable
private fun Label(text: String) {
    SnapText(
        text = text,
        modifier = Modifier.padding(start = 2.dp),
        color = LocalSnapPalette.current.muted,
        fontSize = 14f,
        lineHeight = 20f,
    )
}

/** The photo of the card being edited. It survives turning the phone, and is written only on Save. */
class CardEditViewModel(
    private val container: AppContainer,
    private val cardId: String?,
) : ViewModel() {
    /** What the card shows now. */
    var photo by mutableStateOf<CardPhoto?>(null)
        private set
    var draft by mutableStateOf<CardPhotoDraft?>(null)

    /** A picture from the gallery, until its photo is used; [frame] is the card in it. */
    var picked by mutableStateOf<Bitmap?>(null)
        private set
    var frame by mutableStateOf(CropFrame(0f, 0f, 1f))
    var saving by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set
    var reading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
    var readLast4 by mutableStateOf<String?>(null)
        private set
    var numberMissed by mutableStateOf(false)
        private set
    private var changed = false
    private var toSave: Bitmap? = null

    init {
        if (cardId != null) {
            viewModelScope.launch {
                val saved = container.cardPhotos.get(cardId)
                if (!changed) photo = saved
            }
        }
    }

    fun read(uri: String) =
        whileReading {
            picked = null
            draft = readCardPhoto(container.appContext, uri)
        }

    fun pick(uri: String) =
        whileReading {
            val picture = loadPickedPicture(container.appContext, uri)
            frame = firstCrop(picture.width, picture.height)
            picked = picture
        }

    fun cropPicked() {
        val picture = picked ?: return
        whileReading { draft = readPickedCard(picture, frame) }
    }

    fun dropPicked() {
        picked = null
    }

    fun turnDraft() {
        val now = draft ?: return
        whileReading { draft = withContext(Dispatchers.Default) { turnedCardPhoto(now) } }
    }

    private fun whileReading(work: suspend () -> Unit) {
        if (reading) return
        reading = true
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Back to the form, which shows the problem.
                picked = null
                problem = "Couldn't read this photo. Try another."
            } finally {
                reading = false
            }
        }
    }

    /** Takes the checked photo; [onUsed] gets the colour most of it has. */
    fun useDraft(onUsed: (String) -> Unit) {
        val used = draft ?: return
        whileReading {
            val covered = withContext(Dispatchers.Default) { coveredCardPhoto(used.bitmap, used.covers) }
            val (shown, color) = withContext(Dispatchers.Default) { cardPhotoOf(covered) to cardPhotoColor(covered) }
            toSave = covered
            changed = true
            photo = shown
            readLast4 = used.last4
            numberMissed = used.last4 == null
            onUsed(color)
            draft = null
            picked = null
        }
    }

    fun removePhoto() {
        toSave = null
        changed = true
        photo = null
        readLast4 = null
        numberMissed = false
    }

    /** Saves the card and its photo, also when the owner leaves the screen meanwhile (D146). */
    fun save(
        name: String,
        color: String?,
        numbers: String,
        color2: String?,
        ink: String?,
        firstBalance: Long?,
        currency: Currency,
    ) {
        if (saving) return
        saving = true
        val db = container.database
        problem = null
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    val id =
                        withContext(Dispatchers.IO) {
                            db.inTx {
                                val id = saveCard(db, cardId, name, color, numbers, color2 = color2, ink = ink)
                                if (firstBalance != null) {
                                    addBalanceEntry(db, BalanceKind.SET, firstBalance, card = id, currency = currency)
                                }
                                id
                            }
                        }
                    savePhoto(id)
                }
                saved = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = "Couldn't save the card. Try again."
            } finally {
                saving = false
            }
        }
    }

    private suspend fun savePhoto(card: String) {
        if (!changed) return
        try {
            toSave?.let { container.cardPhotos.save(card, it) } ?: container.cardPhotos.remove(card)
        } catch (_: IOException) {
            Dialogs.showAlert(
                title = "Photo not saved",
                message = "Card saved without photo. Check storage space and try again.",
            )
        }
    }
}

/** Opens the document scanner for one card; the answer is the uri of the picture. */
@Composable
private fun rememberCardScan(
    onScanned: (String) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) parseScannerResult(result.data).firstOrNull()?.let(onScanned)
        }
    return {
        scope.launch {
            try {
                val activity = context.findActivity() ?: throw IllegalStateException("No screen to open it from")
                val sender = startDocumentScanIntent(activity, cardScannerOptions())
                launcher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onError("Couldn't start scanner. Try again.")
            }
        }
    }
}
