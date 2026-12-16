package com.snapspend.app

import android.net.Uri
import com.snapspend.app.data.ReceiptInput
import com.snapspend.app.data.RepoDeps
import com.snapspend.app.data.createReceiptWithItems
import com.snapspend.app.data.getReceipt
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.readReaderConfig
import com.snapspend.app.media.SaveResult
import com.snapspend.app.media.attachReceipt
import com.snapspend.app.media.deleteReceiptImages
import com.snapspend.app.media.localPhotoUris
import com.snapspend.app.media.saveReceipt
import com.snapspend.core.items.DEFAULT_CATEGORIES
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.misc.CompressedPage
import com.snapspend.core.model.ReceiptKind
import com.snapspend.core.money.Currency
import com.snapspend.core.receipt.emptyDraft
import com.snapspend.core.receipt.validateDraft
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class Phase7DataTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun photo(
        name: String,
        bytes: String,
    ): CompressedPage {
        val file = File(context.cacheDir, "$name.jpg")
        file.writeBytes(bytes.toByteArray())
        return CompressedPage(uri = Uri.fromFile(file).toString(), base64 = "AAAA")
    }

    private fun draftInput(
        store: String,
        what: String,
        total: String,
    ) = run {
        val draft =
            emptyDraft(ReceiptKind.MANUAL, "2026-12-16").copy(
                simple = true,
                what = what,
                category = "Eating out",
                store = store,
                printedTotal = total,
                time = "13:05",
                currency = Currency.HUF,
            )
        val result = validateDraft(draft, aliases = emptyList(), categories = DEFAULT_CATEGORIES)
        check(result.ok) { result.errors.toString() }
        result.input!!
    }

    @Test
    fun savesReceiptWithCompressedImagesUnderItsId() {
        val db = createTestDb()
        val page = photo("page-src-save", "jpeg-bytes")
        val input = draftInput("Tesco", "Coffee", "500")
        val saved =
            saveReceipt(
                context,
                db,
                input,
                listOf(page),
                RepoDeps(newId = { "item-1" }, now = { 1234L }),
            )
        assertTrue(saved is SaveResult.Ok, saved.toString())
        val id = saved.id
        try {
            val stored = assertNotNull(getReceipt(db, id))
            assertEquals("Tesco", stored.store)
            assertEquals(1, stored.items.size)
            assertEquals("Coffee", stored.items.first().nameEn)
            assertEquals("13:05", stored.time)
            val paths = localPhotoUris(stored.imagePaths)
            assertEquals(1, paths.size)
            val file = File(context.filesDir, "receipts/$id/page-1.jpg")
            assertTrue(file.exists())
            assertEquals("jpeg-bytes", file.readText())
            assertEquals(Uri.fromFile(file).toString(), paths.first())
        } finally {
            deleteReceiptImages(context, id)
        }
    }

    @Test
    fun attachesReceiptToWalletExpenseKeepingItsTime() {
        val db = createTestDb()
        val walletId =
            createReceiptWithItems(
                db,
                ReceiptInput(
                    kind = ReceiptKind.MANUAL,
                    store = "Kohinoor",
                    date = "2026-12-16",
                    time = "09:00",
                    printedTotal = 1000,
                    items = emptyList(),
                    adjustments = emptyList(),
                ),
                RepoDeps(receiptId = "wallet-1", newId = { "w" }, now = { 100L }),
            )
        val created = db.receiptDao().get(walletId)!!
        db.receiptDao().update(created.copy(walletKey = "wallet-key-1"))
        val page = photo("page-src-attach", "attach-bytes")
        val input = draftInput("Tesco", "Lunch", "1000")
        val result = attachReceipt(context, db, walletId, input, listOf(page))
        try {
            assertTrue(result is SaveResult.Ok, result.toString())
            val stored = assertNotNull(getReceipt(db, walletId))
            assertEquals("Tesco", stored.store)
            assertEquals("09:00", stored.time)
            assertEquals(1, stored.items.size)
            assertEquals("Lunch", stored.items.first().nameEn)
            assertTrue(localPhotoUris(stored.imagePaths).isNotEmpty())
            assertTrue(File(context.filesDir, "receipts/$walletId/page-1.jpg").exists())
        } finally {
            deleteReceiptImages(context, walletId)
        }
    }

    @Test
    fun localPhotosSkipMissingFilesAndBadJson() {
        val file = File(context.cacheDir, "exists.jpg")
        file.writeText("x")
        val existing = Uri.fromFile(file).toString()
        assertEquals(listOf(existing), localPhotoUris("""["$existing","file:///no/such/file.jpg"]"""))
        assertEquals(emptyList(), localPhotoUris("not json"))
        assertEquals(emptyList(), localPhotoUris(null))
    }

    @Test
    fun readerConfigReadsProviderModelServerAndSecret() =
        runBlocking {
            val prefsFile = Files.createTempFile("phase7-prefs", ".preferences_pb").toFile()
            val prefs = AppPreferences.createAtFile(prefsFile)
            val secrets =
                SecretStore(context.getSharedPreferences("phase7-secrets-${System.nanoTime()}", 0))
            prefs.setString(PrefKeys.AI_PROVIDER, "openai")
            prefs.setString("openai_model", "  gpt-test  ")
            secrets.set(SecretKeys.providerApiKey(AiProvider.OPENAI), "sk-test")
            var config = readReaderConfig(prefs, secrets)
            assertEquals(AiProvider.OPENAI, config.provider)
            assertEquals("sk-test", config.apiKey)
            assertEquals("gpt-test", config.model)

            prefs.setString(PrefKeys.AI_PROVIDER, "gemini")
            prefs.setString("gemini_model", "models/gemini-test")
            config = readReaderConfig(prefs, secrets)
            assertEquals(AiProvider.GEMINI, config.provider)
            assertEquals("gemini-test", config.model)
            assertEquals(null, config.apiKey)

            prefs.setString(PrefKeys.AI_PROVIDER, "ollama")
            prefs.setString(PrefKeys.OLLAMA_SERVER, "my-pc:11434/v1/")
            config = readReaderConfig(prefs, secrets)
            assertEquals("https://my-pc:11434", config.server)
            assertEquals("deepseek-v4.1-flash", config.model)
        }

    @Test
    fun missingSourceImageFailsInsteadOfLeavingAnEmptyFile() {
        val db = createTestDb()
        val input = draftInput("Tesco", "Coffee", "500")
        val missing = CompressedPage(uri = "file:///no/such/source.jpg", base64 = "")
        val result = saveReceipt(context, db, input, listOf(missing), RepoDeps(now = { 1L }))
        assertTrue(result is SaveResult.Failed)
        assertTrue(result.message.startsWith("Could not save the receipt. Nothing was saved."))
        assertTrue(result.message.contains("\n("))
    }
}
