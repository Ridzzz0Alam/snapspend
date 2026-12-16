package com.snapspend.app.media

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.snapspend.app.AppContainer
import com.snapspend.core.misc.GalleryRow
import com.snapspend.core.misc.galleryPages
import com.snapspend.core.sync.looksLikeJpeg
import com.snapspend.core.sync.parsePhotoKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

sealed interface PhotoState {
    data class Ready(
        val uri: String,
    ) : PhotoState

    data object Loading : PhotoState

    data object Missing : PhotoState

    data object Error : PhotoState
}

private const val MAX_PARALLEL = 3

/** Receipt photos fetched from the sync server for viewing only (D114), in cache/server-photos. */
class PhotoCache(
    context: Context,
    private val fetch: suspend (String) -> ByteArray?,
) {
    private val appContext = context.applicationContext
    private val semaphore = Semaphore(MAX_PARALLEL)
    private val mapLock = Mutex()
    private val inFlight = mutableMapOf<String, CompletableDeferred<String?>>()

    private fun cacheFile(key: String): File? {
        val parsed = parsePhotoKey(key) ?: return null
        return File(File(appContext.cacheDir, "server-photos/${parsed.receiptId}"), parsed.name)
    }

    fun cachedPhotoUri(key: String): String? =
        try {
            val file = cacheFile(key)
            if (file != null && file.exists()) Uri.fromFile(file).toString() else null
        } catch (_: Exception) {
            null
        }

    suspend fun loadServerPhoto(key: String): String? {
        val cached = cachedPhotoUri(key)
        if (cached != null) return cached
        mapLock.withLock { inFlight[key] }?.let { return it.await() }
        val deferred = CompletableDeferred<String?>()
        val existing =
            mapLock.withLock {
                val running = inFlight[key]
                if (running == null) inFlight[key] = deferred
                running
            }
        if (existing != null) return existing.await()
        return try {
            val uri =
                semaphore.withPermit {
                    withContext(Dispatchers.IO) {
                        val bytes = fetch(key)
                        val file = cacheFile(key)
                        if (bytes == null || file == null || !looksLikeJpeg(bytes)) {
                            null
                        } else {
                            file.parentFile?.mkdirs()
                            if (file.exists()) file.delete()
                            file.writeBytes(bytes)
                            Uri.fromFile(file).toString()
                        }
                    }
                }
            deferred.complete(uri)
            uri
        } catch (e: Exception) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            mapLock.withLock {
                if (inFlight[key] === deferred) inFlight.remove(key)
            }
        }
    }
}

@Composable
fun rememberPhoto(
    localUri: String?,
    key: String,
    attempt: Int,
    cache: PhotoCache,
): PhotoState {
    val ready = localUri ?: cache.cachedPhotoUri(key)
    if (ready != null) return PhotoState.Ready(ready)
    var state by remember(key) { mutableStateOf<PhotoState>(PhotoState.Loading) }
    LaunchedEffect(key, attempt) {
        state = PhotoState.Loading
        state =
            try {
                val uri = cache.loadServerPhoto(key)
                if (uri != null) PhotoState.Ready(uri) else PhotoState.Missing
            } catch (_: Exception) {
                PhotoState.Error
            }
    }
    return state
}

/** The pages of an expense to show on its screen: local files, then server-cached pages. */
@Composable
fun rememberExpensePhotos(
    container: AppContainer,
    receiptId: String,
    imagePaths: String?,
    photos: String?,
): List<String> {
    val cache = container.photoCache
    val pages =
        remember(receiptId, imagePaths, photos) {
            galleryPages(
                GalleryRow(
                    id = receiptId,
                    store = "",
                    date = "",
                    time = null,
                    imagePaths = imagePaths,
                    photos = photos,
                    walletKey = null,
                    deletedAt = null,
                ),
                ::fileExists,
            )
        }
    val loaded = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(pages) {
        for (page in pages) {
            if (page.localUri != null) continue
            try {
                cache.loadServerPhoto(page.key)?.let { loaded[page.key] = it }
            } catch (_: Exception) {
            }
        }
    }
    return pages.mapNotNull { page ->
        page.localUri ?: loaded[page.key] ?: cache.cachedPhotoUri(page.key)
    }
}
