package com.snapspend.core

import com.snapspend.core.backup.ParseBackupResult
import com.snapspend.core.backup.parseBackup
import com.snapspend.core.balance.localMoment
import com.snapspend.core.misc.cleanApiKey
import com.snapspend.core.receipt.ValidationResult
import com.snapspend.core.receipt.validateReceipt
import com.snapspend.core.text.LOCALE_ORDER
import com.snapspend.core.wallet.RawWalletNotification
import com.snapspend.core.wallet.parseWalletNotification
import com.snapspend.core.wallet.readyWalletLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cases found in the Phase 3 review. Each was checked against the TypeScript with the same input
 * (reviewer's differential runs: 61 receipt responses, 45 Wallet cases, 25 backup files, the
 * prompt, the response schema and the XLSX parts all matched after these fixes).
 */
class ReviewPhase3Test {
    private fun resource(name: String) = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    private val receipt =
        """{"kind":"scanned","store":"SPAR","date":"2026-11-02","currency":"EUR",""" +
            """"items":[],"adjustments":[],"printedTotal":3.39}"""

    @Test
    fun infiniteNumbersAreRejected() {
        // JSON.parse("1e400") is Infinity and zod rejects it; for EUR it would become Long.MAX cents.
        val result = validateReceipt(receipt.replace("3.39", "1e400"))
        assertTrue(result is ValidationResult.Invalid, result.toString())
        assertTrue(validateReceipt(receipt) is ValidationResult.Ok)
    }

    @Test
    fun itemIssuesNameTheItem() {
        val bad = receipt.replace("\"items\":[]", "\"items\":[{\"quantity\":1,\"unit\":\"pcs\",\"lineTotal\":1}]")
        val issues = (validateReceipt(bad) as ValidationResult.Invalid).issues
        assertTrue(issues.any { it.startsWith("items.0.nameEn:") }, issues.toString())
        assertTrue(issues.any { it.startsWith("items.0.category:") }, issues.toString())
    }

    @Test
    fun walletPaymentWithThinSpaceIsRead() {
        val payment = parseWalletNotification(RawWalletNotification("k", 1_765_000_000_000, null, null, "TESCO", "HUF 1,000.00"))
        assertEquals(1000.0, payment?.amount)
        assertEquals("HUF", payment?.currency)
    }

    @Test
    fun walletQueueReadsLinesLikeJsonParse() {
        val now = 1_765_000_000_000L
        // A boolean postTime is Number(true) = 1 in JS: long ago, so ready.
        assertEquals(1, readyWalletLines(listOf("""{"when":$now,"postTime":true}"""), now + 60_000))
        // A cut-off line is not JSON: ready, never blocks the queue.
        assertEquals(1, readyWalletLines(listOf("""{"when":$now,"postTime":$now"""), now + 60_000))
        // A fresh payment waits; postTime null falls back to when.
        assertEquals(0, readyWalletLines(listOf("""{"when":$now,"postTime":null}"""), now + 60_000))
        assertEquals(1, readyWalletLines(listOf("""{"when":$now}"""), now + 3 * 60_000))
    }

    @Test
    fun pastedApiKeyLosesNonBreakingSpaces() {
        assertEquals("AIzaKey123", cleanApiKey(" AIza Key 123\n"))
    }

    @Test
    fun damagedBackupsAreRejectedLikeTheOldApp() {
        val good = resource("/backup/backup_v1.json")
        assertTrue(parseBackup(good) is ParseBackupResult.Ok)

        fun error(text: String) = (parseBackup(text) as? ParseBackupResult.Error)?.error ?: "accepted"
        assertTrue("receipts.0.kind" in error(good.replaceFirst(Regex("\"kind\":\\s*\"scanned\""), "\"kind\":\"bogus\"")))
        assertTrue("version" in error(good.replaceFirst(Regex("\"version\":\\s*1"), "\"version\":\"1\"")))
        assertTrue("version" in error(good.replaceFirst(Regex("\"version\":\\s*1"), "\"version\":0")))
        assertTrue("quantity" in error(good.replaceFirst(Regex("\"quantity\":\\s*([0-9.]+)"), "\"quantity\":\"$1\"")))
    }

    @Test
    fun localMomentRollsOverInsteadOfCrashing() {
        assertEquals(localMoment("2026-12-02", "00:30"), localMoment("2026-12-01", "24:30"))
        assertEquals(localMoment("2026-03-03", "10:00"), localMoment("2026-02-31", "10:00"))
    }

    @Test
    fun labelTiesSortLikeLocaleCompare() {
        assertEquals(listOf("apple", "Árkád", "Banana", "Zöldség"), listOf("Zöldség", "Banana", "Árkád", "apple").sortedWith(LOCALE_ORDER))
    }
}
