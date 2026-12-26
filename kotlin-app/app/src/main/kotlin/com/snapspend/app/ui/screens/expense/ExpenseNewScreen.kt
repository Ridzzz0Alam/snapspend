package com.snapspend.app.ui.screens.expense

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.snapspend.app.AppContainer
import com.snapspend.app.media.SaveResult
import com.snapspend.app.media.compressPage
import com.snapspend.app.media.deleteTempFiles
import com.snapspend.app.media.saveReceipt
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.LocalImage
import com.snapspend.app.ui.components.ReceiptForm
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.ToastTone
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.components.cardSurface
import com.snapspend.app.ui.components.showToast
import com.snapspend.app.ui.rememberLiveLists
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.items.PASS_CATEGORY
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.receipt.ExpenseMode
import com.snapspend.core.receipt.ReceiptDraft
import com.snapspend.core.receipt.draftMode
import com.snapspend.core.receipt.emptyDraft
import com.snapspend.core.receipt.validateDraft
import com.snapspend.core.receipt.withMode
import com.snapspend.core.totals.formatClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

private fun modeLabel(mode: ExpenseMode): String =
    when (mode) {
        ExpenseMode.EXPENSE -> "Expense"
        ExpenseMode.TRANSFER -> "Transfer"
        ExpenseMode.PASS -> "Pass"
    }

private fun modeHint(mode: ExpenseMode): String =
    when (mode) {
        ExpenseMode.EXPENSE -> ""
        ExpenseMode.TRANSFER -> "Lowers your balance. Not counted as spending."
        ExpenseMode.PASS -> "Reminds you at 23:30 the evening before it expires."
    }

private fun initialExpenseDraft(mode: String?): ReceiptDraft {
    val now = LocalTime.now()
    val blank =
        emptyDraft(ReceiptKind.MANUAL, LocalDate.now().toString()).copy(
            simple = true,
            time = formatClock(now.hour, now.minute),
        )
    val start =
        when (mode) {
            "transfer" -> ExpenseMode.TRANSFER
            "pass" -> ExpenseMode.PASS
            else -> ExpenseMode.EXPENSE
        }
    return if (start == ExpenseMode.EXPENSE) blank else withMode(blank, start, PASS_CATEGORY)
}

@Composable
fun ExpenseNewScreen(
    container: AppContainer,
    modeParam: String?,
    onBack: () -> Unit,
    onSaved: (String, String, ExpenseMode) -> Unit,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = container.database
    val lists = rememberLiveLists(db)
    var draft by remember { mutableStateOf(initialExpenseDraft(modeParam)) }
    val mode = draftMode(draft)
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var photo by remember { mutableStateOf<CompressedPage?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val photoLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                busy = true
                message = null
                scope.launch {
                    try {
                        val page = withContext(Dispatchers.IO) { compressPage(context, uri.toString()) }
                        photo?.let { deleteTempFiles(listOf(it.uri)) }
                        photo = page
                    } catch (_: Exception) {
                        message = "This photo could not be opened."
                    } finally {
                        busy = false
                    }
                }
            }
        }

    fun removePhoto() {
        photo?.let { deleteTempFiles(listOf(it.uri)) }
        photo = null
    }

    fun onSave() {
        if (saving) return
        val kind =
            when {
                mode == ExpenseMode.TRANSFER -> ReceiptKind.TRANSFER
                photo != null -> ReceiptKind.TOTAL_ONLY
                else -> ReceiptKind.MANUAL
            }
        val result = validateDraft(draft.copy(kind = kind), lists.aliases, lists.categories)
        if (!result.ok) {
            errors = result.errors
            message = "Fix ${result.errors.size} highlighted field(s) first."
            return
        }
        errors = emptyMap()
        val input = requireNotNull(result.input)
        val pagePhoto = photo
        // Stays on after a save: the screen closes.
        saving = true
        scope.launch {
            val saved =
                withContext(Dispatchers.IO) {
                    saveReceipt(context, db, input, pagePhoto?.let { listOf(it) } ?: emptyList())
                }
            when (saved) {
                is SaveResult.Failed -> {
                    message = saved.message
                    saving = false
                }
                is SaveResult.Ok -> {
                    pagePhoto?.let { deleteTempFiles(listOf(it.uri)) }
                    showToast("${modeLabel(mode)} saved", ToastTone.OK)
                    onSaved(saved.id, input.date, mode)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "Add expense", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
                    .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .cardSurface(c, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ReceiptForm(
                    db = db,
                    lists = lists,
                    draft = draft,
                    onChange = { draft = it },
                    errors = errors,
                    showItems = false,
                )
                val hint = modeHint(mode)
                if (hint.isNotEmpty()) {
                    SnapText(text = hint, color = c.muted, fontSize = 13f)
                }
            }
            SnapText(
                text = "Photo (optional)",
                modifier = Modifier.padding(start = 2.dp),
                color = c.muted,
                fontSize = 13f,
                fontWeight = 500,
            )
            val currentPhoto = photo
            if (currentPhoto != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LocalImage(
                        uri = currentPhoto.uri,
                        modifier = Modifier.width(90.dp).height(120.dp),
                        contentScale = ContentScale.Crop,
                        contentDescription = "Slip photo",
                        cornerRadius = 12,
                        maxEdge = 600,
                    )
                    SnapButton(
                        label = "Remove photo",
                        kind = ButtonKind.SECONDARY,
                        disabled = saving,
                        onClick = ::removePhoto,
                    )
                }
            } else {
                SnapButton(
                    label =
                        when {
                            busy -> "Preparing photo…"
                            mode == ExpenseMode.TRANSFER -> "Add a screenshot or slip"
                            else -> "Add photo of the slip"
                        },
                    kind = ButtonKind.SECONDARY,
                    disabled = busy || saving,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        photoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
            }
            if (message != null) {
                Banner(tone = BannerTone.ERROR, text = message!!)
            }
            SnapButton(
                label = "Save",
                onClick = ::onSave,
                disabled = busy || saving,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}
