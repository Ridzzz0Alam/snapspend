package com.snapspend.core.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }

    @Test
    fun rejectsFilesThatAreNotBackups() {
        assertTrue(parseBackup("not json") is ParseBackupResult.Error)
        assertTrue(parseBackup("{\"hello\":1}") is ParseBackupResult.Error)
        val newer =
            parseBackup(
                """
                {"format":"snapspend-backup","version":99,"exportedAt":1,"receipts":[],"storeAliases":[]}
                """.trimIndent(),
            )
        assertTrue(newer is ParseBackupResult.Error)
        assertTrue(newer.error.contains("newer version"))
    }

    @Test
    fun rejectsFractionalMoney() {
        val text = resource("/backup/backup_v1.json").replace("\"printedTotal\": 339", "\"printedTotal\": 339.5")
        assertTrue(parseBackup(text) is ParseBackupResult.Error)
    }

    @Test
    fun acceptsCurrentAndOldBackups() {
        val current = parseBackup(resource("/backup/backup_v1.json"))
        assertTrue(current is ParseBackupResult.Ok)
        assertEquals(1765200000000L, current.backup.exportedAt)
        assertEquals(2, current.backup.receipts.size)
        assertEquals(2, current.backup.storeAliases.size)
        assertEquals(4, current.backup.categories?.size)
        assertEquals(1, current.backup.balance?.size)

        val old = parseBackup(resource("/backup/backup_v1_old.json"))
        assertTrue(old is ParseBackupResult.Ok)
        assertEquals(1762000000000L, old.backup.exportedAt)
        assertEquals(1, old.backup.receipts.size)
        assertNull(old.backup.categories)
        assertNull(old.backup.balance)
    }

    @Test
    fun mergeOutcomeFollowsLastWriteWins() {
        assertEquals(MergeOutcome.ADDED, mergeOutcome(null, 10))
        assertEquals(MergeOutcome.UPDATED, mergeOutcome(9, 10))
        assertEquals(MergeOutcome.UNCHANGED, mergeOutcome(10, 10))
        assertEquals(MergeOutcome.UNCHANGED, mergeOutcome(11, 10))
    }
}
