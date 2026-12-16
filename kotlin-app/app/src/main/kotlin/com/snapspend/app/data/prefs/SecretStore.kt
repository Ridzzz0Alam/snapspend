package com.snapspend.app.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.snapspend.core.llm.AiProvider

object SecretKeys {
    const val SYNC_DEVICE_TOKEN = "sync_device_token"

    fun providerApiKey(provider: AiProvider): String = "${provider.wire}_api_key"

    val ALL_KEYS: List<String> =
        listOf(SYNC_DEVICE_TOKEN) + AiProvider.entries.map { providerApiKey(it) }
}

/** Encrypted on disk by EncryptedSharedPreferences; keys keep the same names as expo-secure-store. */
class SecretStore(
    private val prefs: SharedPreferences,
) {
    fun get(key: String): String? = prefs.getString(key, null)

    fun set(
        key: String,
        value: String,
    ) {
        prefs.edit().putString(key, value).apply()
    }

    fun delete(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun toString(): String = "SecretStore(keys=[key])"

    companion object {
        private const val FILE_NAME = "snapspend_secrets"

        fun encrypted(context: Context): SecretStore {
            val masterKey =
                MasterKey
                    .Builder(context.applicationContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
            val prefs =
                EncryptedSharedPreferences.create(
                    context.applicationContext,
                    FILE_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            return SecretStore(prefs)
        }
    }
}
