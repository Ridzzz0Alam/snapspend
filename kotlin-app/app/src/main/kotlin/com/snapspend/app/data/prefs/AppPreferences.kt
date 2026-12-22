package com.snapspend.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

object PrefKeys {
    const val APP_COLOR_MODE = "app_color_mode"
    const val HOME_HIDE_BALANCE = "home_hide_balance"
    const val CARD_ORDER = "card_order"
    const val NOTIFICATIONS_SHOWN = "notifications_shown"
    const val DAILY_TOTAL_PERMISSION_ASKED = "daily_total_permission_asked"
    const val AI_PROVIDER = "ai_provider"
    const val OLLAMA_SERVER = "ollama_server"
    const val IMAGE_RETENTION = "image_retention"
    const val WALLET_KEEP_BOTH = "wallet_keep_both"
    const val SYNC_ACCOUNT = "sync_account"
    const val SYNC_LAST_SYNCED_AT = "sync_last_synced_at"
    const val SYNC_LAST_ERROR = "sync_last_error"

    val MODEL_KEYS =
        listOf(
            "gemini_model",
            "openai_model",
            "anthropic_model",
            "opencode_model",
            "openrouter_model",
            "ollama_model",
        )

    /** The keys §4.3 lists, plus the per-provider model names saved in the same old kv-store. */
    val MIGRATED_KEYS: List<String> =
        listOf(
            APP_COLOR_MODE,
            HOME_HIDE_BALANCE,
            NOTIFICATIONS_SHOWN,
            DAILY_TOTAL_PERMISSION_ASKED,
            AI_PROVIDER,
            OLLAMA_SERVER,
            IMAGE_RETENTION,
            WALLET_KEEP_BOTH,
            SYNC_ACCOUNT,
            SYNC_LAST_SYNCED_AT,
            SYNC_LAST_ERROR,
        ) + MODEL_KEYS
}

class AppPreferences(
    private val dataStore: DataStore<Preferences>,
) {
    fun stringFlow(key: String): Flow<String?> = dataStore.data.map { prefs -> prefs[stringPreferencesKey(key)] }

    suspend fun getString(key: String): String? = dataStore.data.first()[stringPreferencesKey(key)]

    suspend fun setString(
        key: String,
        value: String,
    ) {
        dataStore.edit { prefs -> prefs[stringPreferencesKey(key)] = value }
    }

    suspend fun remove(key: String) {
        dataStore.edit { prefs -> prefs.remove(stringPreferencesKey(key)) }
    }

    suspend fun importValues(values: Map<String, String>) {
        if (values.isEmpty()) return
        dataStore.edit { prefs ->
            values.forEach { (key, value) ->
                prefs[stringPreferencesKey(key)] = value
            }
        }
    }

    companion object {
        private const val FILE_NAME = "snapspend_prefs"

        fun create(context: Context): AppPreferences =
            AppPreferences(
                PreferenceDataStoreFactory.create(
                    produceFile = { context.applicationContext.preferencesDataStoreFile(FILE_NAME) },
                ),
            )

        fun createAtFile(file: File): AppPreferences =
            AppPreferences(
                PreferenceDataStoreFactory.create(produceFile = { file }),
            )
    }
}
