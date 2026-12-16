package com.snapspend.app.prefs

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.KvImportResult
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.prefs.importLegacyKvIfNeeded
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class LegacyKvImporterTest {
    private lateinit var context: Context
    private lateinit var prefs: AppPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "SQLite").deleteRecursively()
        prefs = AppPreferences.createAtFile(File(context.filesDir, "prefs-${UUID.randomUUID()}.preferences_pb"))
    }

    @After
    fun tearDown() {
        File(context.filesDir, "SQLite").deleteRecursively()
    }

    private fun kvFile(): File = File(context.filesDir, "SQLite/ExpoSQLiteStorage")

    private fun createKvDb(): SQLiteDatabase {
        val file = kvFile()
        file.parentFile?.mkdirs()
        return SQLiteDatabase.openOrCreateDatabase(file, null)
    }

    @Test
    fun importsKnownKeysOnceAndIgnoresUnknownOnes() =
        runBlocking {
            val old = createKvDb()
            try {
                old.execSQL("CREATE TABLE storage (key TEXT PRIMARY KEY NOT NULL, value TEXT)")
                for (key in PrefKeys.MIGRATED_KEYS) {
                    old.insertOrThrow(
                        "storage",
                        null,
                        ContentValues().apply {
                            put("key", key)
                            put("value", "v-$key")
                        },
                    )
                }
                old.insertOrThrow(
                    "storage",
                    null,
                    ContentValues().apply {
                        put("key", "unknown_key")
                        put("value", "ignored")
                    },
                )
            } finally {
                old.close()
            }
            val result = importLegacyKvIfNeeded(context, prefs)
            assertEquals(KvImportResult.Imported(PrefKeys.MIGRATED_KEYS.size), result)
            for (key in PrefKeys.MIGRATED_KEYS) {
                assertEquals("v-$key", prefs.getString(key))
            }
            assertNull(prefs.getString("unknown_key"))
            assertTrue(File(kvFile().parentFile, "ExpoSQLiteStorage.imported").exists())
            assertEquals(KvImportResult.NotNeeded, importLegacyKvIfNeeded(context, prefs))
            assertEquals(listOf("v-app_color_mode"), prefs.stringFlow(PrefKeys.APP_COLOR_MODE).first().let { listOf(it) })
        }

    @Test
    fun missingKvFileIsNotNeededAndLeavesDefaults() =
        runBlocking {
            assertEquals(KvImportResult.NotNeeded, importLegacyKvIfNeeded(context, prefs))
            assertNull(prefs.getString(PrefKeys.APP_COLOR_MODE))
            assertNull(prefs.getString(PrefKeys.AI_PROVIDER))
        }

    @Test
    fun aDamagedKvFileFailsWithoutCrashingAndCanBeRetriedAfterRepair() =
        runBlocking {
            val file = kvFile()
            file.parentFile?.mkdirs()
            file.writeText("not a sqlite database")
            val failed = importLegacyKvIfNeeded(context, prefs)
            assertIs<KvImportResult.Failed>(failed)
            assertNull(prefs.getString(PrefKeys.APP_COLOR_MODE))
            assertFalse(File(file.parentFile, "ExpoSQLiteStorage.imported").exists())
            file.delete()
            val old = createKvDb()
            try {
                old.execSQL("CREATE TABLE storage (key TEXT PRIMARY KEY NOT NULL, value TEXT)")
                old.insertOrThrow(
                    "storage",
                    null,
                    ContentValues().apply {
                        put("key", PrefKeys.APP_COLOR_MODE)
                        put("value", "dark")
                    },
                )
            } finally {
                old.close()
            }
            assertEquals(KvImportResult.Imported(1), importLegacyKvIfNeeded(context, prefs))
            assertEquals("dark", prefs.getString(PrefKeys.APP_COLOR_MODE))
        }
}
