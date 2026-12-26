package com.snapspend.app.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.snapspend.core.llm.AiProvider
import java.security.KeyStore

object SecretKeys {
    const val SYNC_DEVICE_TOKEN = "sync_device_token"

    fun providerApiKey(provider: AiProvider): String = "${provider.wire}_api_key"

    val ALL_KEYS: List<String> =
        listOf(SYNC_DEVICE_TOKEN) + AiProvider.entries.map { providerApiKey(it) }
}

/** Encrypted on disk by EncryptedSharedPreferences; keys keep the same names as expo-secure-store. */
class SecretStore(
    private val prefs: SharedPreferences,
    /** The saved keys couldn't be read any more, so the owner has to enter them again. */
    val wasReset: Boolean = false,
) {
    /** Null too when Android can't decrypt the value; entering it again replaces it. */
    fun get(key: String): String? =
        try {
            prefs.getString(key, null)
        } catch (_: SecurityException) {
            null
        }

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

        /**
         * Android can lose the key these are encrypted with (a restored backup, a system update).
         * Without it they can't be read by anyone, so after a second try they are deleted and the
         * app starts with an empty store instead of crashing at every start.
         */
        fun encrypted(context: Context): SecretStore {
            val app = context.applicationContext
            return openOrReset(open = { open(app) }, reset = { reset(app) })
        }

        internal fun openOrReset(
            open: () -> SharedPreferences,
            reset: () -> Unit,
        ): SecretStore {
            repeat(2) {
                try {
                    return SecretStore(open())
                } catch (_: Exception) {
                    // Android's key store can fail once and work the next time.
                }
            }
            reset()
            return SecretStore(open(), wasReset = true)
        }

        private fun reset(context: Context) {
            context.deleteSharedPreferences(FILE_NAME)
            try {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            } catch (_: Exception) {
                // An unreadable key; a new store may still open with it.
            }
        }

        private fun open(context: Context): SharedPreferences {
            val masterKey =
                MasterKey
                    .Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
            return EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}
