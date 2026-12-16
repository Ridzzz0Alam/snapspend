package com.snapspend.app.data.prefs

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Copies the known expo-sqlite kv-store keys once from `files/SQLite/ExpoSQLiteStorage` into
 * DataStore. Missing or broken files are not fatal: the app simply starts with defaults.
 */
suspend fun importLegacyKvIfNeeded(
    context: Context,
    preferences: AppPreferences,
): KvImportResult {
    val oldFile = File(context.filesDir, "SQLite/ExpoSQLiteStorage")
    val marker = File(oldFile.parentFile, "${oldFile.name}.imported")
    if (!oldFile.exists() || marker.exists()) return KvImportResult.NotNeeded
    val values = linkedMapOf<String, String>()
    try {
        val db =
            SQLiteDatabase.openDatabase(
                oldFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )
        db.use { database ->
            val hasStorage =
                database
                    .rawQuery(
                        "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'storage'",
                        null,
                    ).use { it.moveToFirst() }
            if (hasStorage) {
                val known = PrefKeys.MIGRATED_KEYS.toSet()
                database
                    .rawQuery("SELECT key, value FROM storage", null)
                    .use { cursor ->
                        val keyIdx = cursor.getColumnIndex("key")
                        val valueIdx = cursor.getColumnIndex("value")
                        while (cursor.moveToNext()) {
                            if (cursor.isNull(keyIdx) || cursor.isNull(valueIdx)) continue
                            val key = cursor.getString(keyIdx)
                            if (key in known) values[key] = cursor.getString(valueIdx)
                        }
                    }
            }
        }
        preferences.importValues(values)
        marker.writeText("")
        return KvImportResult.Imported(values.size)
    } catch (e: Exception) {
        return KvImportResult.Failed(e.javaClass.simpleName)
    }
}
