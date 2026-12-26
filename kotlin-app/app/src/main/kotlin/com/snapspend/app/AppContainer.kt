package com.snapspend.app

import android.content.Context
import com.snapspend.app.data.addNewDefaultCategories
import com.snapspend.app.data.db.LegacyImportResult
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.db.importLegacyIfNeeded
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.KvImportResult
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.prefs.importLegacyKvIfNeeded
import com.snapspend.app.media.CardPhotos
import com.snapspend.app.media.PhotoCache
import com.snapspend.app.network.NetworkMonitor
import com.snapspend.app.sync.ScanQueueManager
import com.snapspend.app.sync.SyncService
import com.snapspend.app.wallet.WalletImportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class AppContainer(
    context: Context,
) {
    val appContext: Context = context.applicationContext

    val database: SnapSpendDatabase by lazy { SnapSpendDatabase.build(appContext) }
    val preferences: AppPreferences by lazy { AppPreferences.create(appContext) }
    val secretStore: SecretStore by lazy { SecretStore.encrypted(appContext) }
    val scanQueue: ScanQueueManager by lazy { ScanQueueManager(appContext, database, preferences, secretStore) }
    val homeLaunch: HomeLaunchState = HomeLaunchState()
    val walletImport: WalletImportManager by lazy { WalletImportManager(appContext, database) }
    val syncService: SyncService by lazy {
        SyncService(appContext, database, preferences, secretStore)
    }
    val photoCache: PhotoCache by lazy {
        PhotoCache(appContext) { key -> syncService.fetchServerPhoto(key) }
    }

    val cardPhotos: CardPhotos by lazy { CardPhotos(File(appContext.filesDir, "cards")) }

    val network: NetworkMonitor by lazy { NetworkMonitor(appContext) }

    private val initMutex = Mutex()
    private var initResult: LegacyImportResult? = null

    var kvImportResult: KvImportResult? = null
        private set

    private var secretsNoticeShown = false

    fun consumeSecretsNotice(imported: Boolean): Boolean {
        if (secretsNoticeShown || !(imported || secretStore.wasReset)) return false
        secretsNoticeShown = true
        return true
    }

    /** Runs the one-time legacy import before any repository reads the database. */
    suspend fun initialize(): LegacyImportResult =
        initMutex.withLock {
            initResult?.let { return@withLock it }
            val result =
                withContext(Dispatchers.IO) {
                    val legacy = importLegacyIfNeeded(appContext, database)
                    kvImportResult = importLegacyKvIfNeeded(appContext, preferences)
                    if (legacy !is LegacyImportResult.Failed) {
                        addNewDefaultCategories(database)
                    }
                    legacy
                }
            initResult = result
            result
        }
}
