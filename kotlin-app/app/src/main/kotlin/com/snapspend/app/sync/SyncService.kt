package com.snapspend.app.sync

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.room.InvalidationTracker
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.snapspend.app.data.PhotoFiles
import com.snapspend.app.data.PhotoTransport
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.app.data.prefs.AppPreferences
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.prefs.SecretKeys
import com.snapspend.app.data.prefs.SecretStore
import com.snapspend.app.data.runPhotoSync
import com.snapspend.app.data.runSync
import com.snapspend.app.media.readPhotoBytes
import com.snapspend.app.media.saveDownloadedPhoto
import com.snapspend.core.misc.parseRetention
import com.snapspend.core.misc.retentionCutoff
import com.snapspend.core.sync.GOOGLE_WEB_CLIENT_ID
import com.snapspend.core.sync.HttpSyncApi
import com.snapspend.core.sync.LoginResult
import com.snapspend.core.sync.SignedInDevice
import com.snapspend.core.sync.SyncApi
import com.snapspend.core.sync.SyncApiError
import com.snapspend.core.sync.SyncErrorKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest
import java.time.LocalDate

data class SyncState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val device: String? = null,
    val running: Boolean = false,
    val lastSyncedAt: Long? = null,
    val lastError: String? = null,
)

private const val CHANGE_DELAY_MS = 4_000L
private const val PERIODIC_MS = 30_000L
private const val PHOTO_RETRY_MS = 2 * 60_000L

internal val WATCHED_TABLES =
    arrayOf("receipts", "items", "adjustments", "categories", "store_aliases", "balance_entries", "cards")

/** How the server names a phone: the first 16 hex digits of its token's SHA-256 (`server/src/auth.ts`). */
internal fun deviceIdOf(token: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(token.toByteArray())
        .joinToString("") { "%02x".format(it) }
        .take(16)

/**
 * Sync on the phone (D82, D83, D84): token and account state, photo sync, scheduled pulls and
 * pushes, and Google sign-in through Credential Manager.
 */
class SyncService(
    context: Context,
    private val db: SnapSpendDatabase,
    private val prefs: AppPreferences,
    private val secrets: SecretStore,
    private val api: SyncApi = HttpSyncApi(),
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state

    private val stateLock = Any()
    private var running: CompletableDeferred<Unit>? = null

    /** Someone asked for a sync while one was running; only touched under [stateLock]. */
    private var again = false

    @Volatile private var quietUntil = 0L
    private var started = false
    private var observerAdded = false

    @Volatile private var foreground = false
    private var timerJob: Job? = null
    private var changeTimer: Job? = null
    private val photoNotBefore = mutableMapOf<String, Long>()

    private fun setState(update: SyncState.() -> SyncState) {
        _state.update { it.update() }
    }

    private suspend fun getToken(): String? =
        try {
            secrets.get(SecretKeys.SYNC_DEVICE_TOKEN)?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }

    private suspend fun loadLocalState() {
        val account =
            try {
                Json.parseToJsonElement(prefs.getString(PrefKeys.SYNC_ACCOUNT) ?: "null") as? JsonObject
            } catch (_: Exception) {
                null
            }

        fun accountString(key: String): String? = (account?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
        val rawLast = prefs.getString(PrefKeys.SYNC_LAST_SYNCED_AT)
        val last =
            rawLast
                ?.trim()
                ?.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.toLong()
        val lastError = prefs.getString(PrefKeys.SYNC_LAST_ERROR)?.takeIf { it.isNotEmpty() }
        setState {
            copy(
                email = accountString("email"),
                device = accountString("device"),
                lastSyncedAt = last,
                lastError = lastError,
            )
        }
    }

    private suspend fun forgetSignIn() {
        try {
            secrets.delete(SecretKeys.SYNC_DEVICE_TOKEN)
        } catch (_: Exception) {
        }
        prefs.remove(PrefKeys.SYNC_ACCOUNT)
        setState { copy(signedIn = false, email = null, device = null) }
    }

    private suspend fun recordError(message: String?) {
        if (message != null) {
            prefs.setString(PrefKeys.SYNC_LAST_ERROR, message)
        } else {
            prefs.remove(PrefKeys.SYNC_LAST_ERROR)
        }
        setState { copy(lastError = message) }
    }

    fun start() {
        synchronized(stateLock) {
            if (started) return
            started = true
        }
        scope.launch {
            loadLocalState()
            val token = getToken()
            setState { copy(signedIn = token != null) }
            if (token != null) syncNow()
        }
        if (!observerAdded) {
            observerAdded = true
            db.invalidationTracker.addObserver(
                object : InvalidationTracker.Observer(WATCHED_TABLES) {
                    override fun onInvalidated(tables: Set<String>) {
                        if (_state.value.running || now() < quietUntil) return
                        syncSoon()
                    }
                },
            )
        }
    }

    fun setForeground(active: Boolean) {
        foreground = active
        timerJob?.cancel()
        timerJob = null
        if (active) {
            scope.launch {
                val token = getToken()
                setState { copy(signedIn = token != null) }
                syncNow()
            }
            timerJob =
                scope.launch {
                    while (isActive) {
                        delay(PERIODIC_MS)
                        if (foreground) syncNow()
                    }
                }
        }
    }

    private fun syncSoon(delayMs: Long = CHANGE_DELAY_MS) {
        if (!_state.value.signedIn) return
        changeTimer?.cancel()
        changeTimer =
            scope.launch {
                delay(delayMs)
                changeTimer = null
                if (_state.value.signedIn) syncNow()
            }
    }

    fun syncNow(): Deferred<Unit> {
        synchronized(stateLock) {
            running?.let {
                again = true
                return it
            }
            val deferred = CompletableDeferred<Unit>()
            running = deferred
            scope.launch {
                try {
                    do {
                        synchronized(stateLock) { again = false }
                        runOnce()
                    } while (!finished(deferred))
                } finally {
                    synchronized(stateLock) { if (running === deferred) running = null }
                    deferred.complete(Unit)
                }
            }
            return deferred
        }
    }

    /** In one step, so a request can't slip in between looking for one and stopping. */
    private fun finished(deferred: CompletableDeferred<Unit>): Boolean =
        synchronized(stateLock) {
            if (!again && running === deferred) running = null
            !again
        }

    private fun requestAnother() {
        synchronized(stateLock) { again = true }
    }

    /** Syncs now and waits; null when it worked, else what went wrong. */
    suspend fun syncAndWait(): String? {
        syncNow().await()
        val result = state.value
        return result.lastError ?: if (result.signedIn) null else "Sign in again to keep syncing."
    }

    private suspend fun syncPhotos(token: String): Boolean {
        val current = now()
        val expired = photoNotBefore.filterValues { it <= current }.keys
        expired.forEach { photoNotBefore.remove(it) }
        val retention =
            try {
                parseRetention(prefs.getString(PrefKeys.IMAGE_RETENTION))
            } catch (_: Exception) {
                parseRetention(null)
            }
        val cutoff = retentionCutoff(retention, LocalDate.now().toString())
        val transport =
            object : PhotoTransport {
                override suspend fun put(
                    key: String,
                    jpeg: ByteArray,
                ) {
                    api.putPhoto(token, key, jpeg)
                }

                override suspend fun get(key: String): ByteArray? = api.getPhoto(token, key)
            }
        val files =
            object : PhotoFiles {
                override suspend fun read(uri: String): ByteArray? = readPhotoBytes(uri)

                override suspend fun save(
                    receiptId: String,
                    name: String,
                    bytes: ByteArray,
                ): String = saveDownloadedPhoto(appContext, receiptId, name, bytes)
            }
        val out =
            withContext(Dispatchers.IO) {
                runPhotoSync(
                    db = db,
                    transport = transport,
                    files = files,
                    cutoff = cutoff,
                    skip = photoNotBefore.keys.toSet(),
                )
            }
        for (key in out.notOnServer) photoNotBefore[key] = current + PHOTO_RETRY_MS
        return out.more
    }

    private suspend fun runOnce() {
        val token = getToken()
        if (token == null) {
            setState { copy(signedIn = false) }
            return
        }
        setState { copy(signedIn = true, running = true) }
        try {
            var photoError: String? = null

            suspend fun photos(): Boolean =
                try {
                    syncPhotos(token)
                } catch (e: SyncApiError) {
                    if (e.kind == SyncErrorKind.SIGNED_OUT) throw e
                    photoError = e.message.ifEmpty { "Photo sync failed." }
                    false
                } catch (e: Exception) {
                    photoError = e.message ?: "Photo sync failed."
                    false
                }
            var photosLeft = photos()
            val data = runSync(db, { request -> api.sync(token, request) })
            if (data.applied > 0 || photosLeft) photosLeft = photos()
            if ((photosLeft && photoError == null) || data.more) requestAnother()
            val syncedAt = now()
            prefs.setString(PrefKeys.SYNC_LAST_SYNCED_AT, syncedAt.toString())
            setState { copy(lastSyncedAt = syncedAt) }
            recordError(photoError?.let { "Photo sync problem. $it" })
        } catch (e: SyncApiError) {
            if (e.kind == SyncErrorKind.SIGNED_OUT) {
                forgetSignIn()
                recordError("This phone was signed out. Sign in again to keep syncing.")
                return
            }
            recordError(e.message.ifEmpty { "Sync failed." })
        } catch (e: Exception) {
            recordError(e.message?.ifEmpty { "Sync failed." } ?: "Sync failed.")
        } finally {
            quietUntil = now() + 1_500L
            setState { copy(running = false) }
        }
    }

    suspend fun fetchServerPhoto(key: String): ByteArray? {
        val token = getToken() ?: return null
        return api.getPhoto(token, key)
    }

    private fun deviceName(): String {
        val brand = Build.BRAND?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        val name = listOf(brand, model).filter { it.isNotEmpty() }.joinToString(" ").trim()
        return (name.ifEmpty { "Android phone" }).take(60)
    }

    private suspend fun clearCredentialState(manager: CredentialManager) {
        try {
            manager.clearCredentialState(ClearCredentialStateRequest())
        } catch (_: Exception) {
        }
    }

    /**
     * Shows the Google account picker, exchanges the ID token for a device token and runs the
     * first sync. Returns null on success or when cancelled, else a message for the screen.
     */
    suspend fun signIn(activity: Activity): String? {
        val manager = CredentialManager.create(activity)
        var idToken: String? = null
        var email: String? = null
        try {
            val option =
                GetGoogleIdOption
                    .Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(GOOGLE_WEB_CLIENT_ID)
                    .setAutoSelectEnabled(false)
                    .build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val response = manager.getCredential(activity, request)
            val credential = response.credential
            if (
                credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                idToken = google.idToken
                email = google.email ?: google.uniqueId
            }
            if (idToken.isNullOrEmpty()) return "Google did not return a sign-in token. Try again."
            val device = deviceName()
            val out: LoginResult = withContext(Dispatchers.IO) { api.login(idToken, device) }
            secrets.set(SecretKeys.SYNC_DEVICE_TOKEN, out.token)
            prefs.setString(
                PrefKeys.SYNC_ACCOUNT,
                JsonObject(
                    mapOf(
                        "email" to (email?.let { JsonPrimitive(it) } ?: JsonNull),
                        "device" to JsonPrimitive(out.device),
                    ),
                ).toString(),
            )
            setState { copy(signedIn = true, email = email, device = out.device) }
            recordError(null)
            clearCredentialState(manager)
            syncNow()
            return null
        } catch (_: GetCredentialCancellationException) {
            clearCredentialState(manager)
            return null
        } catch (_: GetCredentialProviderConfigurationException) {
            clearCredentialState(manager)
            return "Google Play services are not available on this phone."
        } catch (e: SyncApiError) {
            clearCredentialState(manager)
            return e.message
        } catch (e: GetCredentialException) {
            clearCredentialState(manager)
            return "Google sign-in failed (${e.type})."
        } catch (_: Exception) {
            clearCredentialState(manager)
            return "Sign-in failed. Check the connection and try again."
        }
    }

    /** Signs this phone out: revokes its token on the server (best effort) and forgets it here. */
    suspend fun signOut() {
        val token = getToken()
        if (token != null) {
            try {
                api.logout(token)
            } catch (_: Exception) {
            }
        }
        forgetSignIn()
        recordError(null)
    }

    suspend fun listDevices(): List<SignedInDevice> {
        val token = getToken() ?: return emptyList()
        return try {
            api.devices(token)
        } catch (e: SyncApiError) {
            if (e.kind == SyncErrorKind.SIGNED_OUT) forgetSignIn()
            throw e
        }
    }

    suspend fun revokeDevice(id: String): Boolean {
        val token = getToken() ?: return false
        val revoked =
            try {
                api.revoke(token, id)
            } catch (e: SyncApiError) {
                if (e.kind == SyncErrorKind.SIGNED_OUT) forgetSignIn()
                throw e
            }
        if (revoked && id == deviceIdOf(token)) forgetSignIn()
        return revoked
    }
}
