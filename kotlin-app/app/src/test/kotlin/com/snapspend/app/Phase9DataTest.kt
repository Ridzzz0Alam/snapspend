package com.snapspend.app

import android.content.Context
import android.net.Uri
import com.snapspend.app.data.ItemInput
import com.snapspend.app.data.ReceiptInput
import com.snapspend.app.data.RepoDeps
import com.snapspend.app.data.cleanModelName
import com.snapspend.app.data.createReceiptWithItems
import com.snapspend.app.data.getProvider
import com.snapspend.app.data.getProviderConfig
import com.snapspend.app.data.getProviderScreenState
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.removeApiKey
import com.snapspend.app.data.saveApiKey
import com.snapspend.app.data.saveModel
import com.snapspend.app.data.saveServer
import com.snapspend.app.data.setProvider
import com.snapspend.app.media.applyRetention
import com.snapspend.app.media.getRetention
import com.snapspend.app.media.previewRetention
import com.snapspend.app.media.setRetention
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.providerInfo
import com.snapspend.core.misc.ApiKeySource
import com.snapspend.core.misc.Retention
import com.snapspend.core.model.ItemUnit
import com.snapspend.core.model.ReceiptKind
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class Phase9DataTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun prefs(): AppPreferences = AppPreferences.createAtFile(Files.createTempFile("snapspend-p9", ".preferences_pb").toFile())

    @Test
    fun llmSettingsKeepPerProviderKeyMaskedModelAndServer() =
        runBlocking {
            val prefs = prefs()
            val secrets = SecretStore(context.getSharedPreferences("phase9-secrets", Context.MODE_PRIVATE))
            secrets.delete(SecretKeys.providerApiKey(AiProvider.OPENROUTER))
            secrets.delete(SecretKeys.providerApiKey(AiProvider.GEMINI))

            assertEquals(AiProvider.GEMINI, getProvider(prefs))
            setProvider(prefs, AiProvider.OPENROUTER)
            assertEquals(AiProvider.OPENROUTER, getProvider(prefs))

            assertFalse(saveApiKey(secrets, AiProvider.OPENROUTER, "   "))
            assertTrue(saveApiKey(secrets, AiProvider.OPENROUTER, "  sk-abc 123456 "))
            val state = getProviderScreenState(prefs, secrets, AiProvider.OPENROUTER)
            assertTrue(state.hasKey)
            assertEquals("••••••••3456", state.maskedKey)
            assertEquals(ApiKeySource.SETTINGS, state.keySource)
            assertEquals(providerInfo(AiProvider.OPENROUTER).defaultModel, state.model)
            assertEquals("https://ollama.com", state.server)

            assertEquals("openai/gpt-6-luna", saveModel(prefs, AiProvider.OPENROUTER, " openai/gpt-6-luna "))
            assertEquals("gemini-3.6-flash", cleanModelName(AiProvider.GEMINI, "models/gemini-3.6-flash"))
            assertEquals("https://box.lan:11434", saveServer(prefs, "box.lan:11434/v1/"))

            val config = getProviderConfig(prefs, secrets, AiProvider.OPENROUTER)
            assertEquals("sk-abc123456", config.apiKey)
            assertEquals("openai/gpt-6-luna", config.model)
            assertEquals("https://box.lan:11434", config.server)

            removeApiKey(secrets, AiProvider.OPENROUTER)
            val cleared = getProviderScreenState(prefs, secrets, AiProvider.OPENROUTER)
            assertFalse(cleared.hasKey)
            assertEquals("", cleared.maskedKey)
            assertNull(cleared.keySource)
        }

    @Test
    fun retentionDeletesOnlyOldPhotosAndForgetsTheirPaths() =
        runBlocking {
            val db = createTestDb()
            val prefs = prefs()
            val oldDir = File(context.filesDir, "receipts/p9-old").apply { mkdirs() }
            val newDir = File(context.filesDir, "receipts/p9-new").apply { mkdirs() }
            val oldFile = File(oldDir, "page-1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val newFile = File(newDir, "page-1.jpg").apply { writeBytes(byteArrayOf(5, 6, 7)) }
            val oldPath = Uri.fromFile(oldFile).toString()
            val newPath = Uri.fromFile(newFile).toString()

            fun receipt(
                id: String,
                date: String,
                path: String,
            ) {
                createReceiptWithItems(
                    db,
                    ReceiptInput(
                        kind = ReceiptKind.MANUAL,
                        store = "SPAR",
                        date = date,
                        printedTotal = 100,
                        imagePaths = listOf(path),
                        items =
                            listOf(
                                ItemInput(
                                    nameEn = "Milk",
                                    quantity = 1.0,
                                    unit = ItemUnit.PCS,
                                    lineTotal = 100,
                                    category = "Dairy & Eggs",
                                ),
                            ),
                        adjustments = emptyList(),
                    ),
                    RepoDeps(receiptId = id, now = { 1000L }),
                )
            }
            receipt("p9-old", "2026-01-01", oldPath)
            receipt("p9-new", "2026-12-16", newPath)

            assertEquals(Retention.NEVER, getRetention(prefs))
            setRetention(prefs, Retention.ONE_MONTH)
            assertEquals(Retention.ONE_MONTH, getRetention(prefs))

            val preview = previewRetention(db, Retention.ONE_MONTH, today = "2026-12-16")
            assertEquals(1, preview.receipts)
            assertEquals(4L, preview.bytes)
            assertEquals("2026-11-16", preview.cutoff)

            val removed = applyRetention(context, db, prefs, Retention.ONE_MONTH, today = "2026-12-16")
            assertEquals(1, removed)
            assertFalse(oldFile.exists())
            assertNull(db.receiptDao().get("p9-old")?.imagePaths)
            assertTrue(newFile.exists())
            assertTrue(
                db
                    .receiptDao()
                    .get("p9-new")
                    ?.imagePaths
                    ?.contains("page-1.jpg") == true,
            )
            assertTrue(db.receiptDao().getLive("p9-old") != null)

            newDir.deleteRecursively()
            Unit
        }
}
