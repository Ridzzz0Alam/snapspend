package com.snapspend.app.data

import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.sync.planDownloads
import com.snapspend.core.sync.planUploads

interface PhotoFiles {
    suspend fun read(uri: String): ByteArray?

    suspend fun save(
        receiptId: String,
        name: String,
        bytes: ByteArray,
    ): String
}

interface PhotoTransport {
    suspend fun put(
        key: String,
        jpeg: ByteArray,
    )

    suspend fun get(key: String): ByteArray?
}

data class PhotoSyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val notOnServer: List<String>,
    val more: Boolean,
)

suspend fun runPhotoSync(
    db: SnapSpendDatabase,
    transport: PhotoTransport,
    files: PhotoFiles,
    cutoff: String? = null,
    skip: Set<String> = emptySet(),
    maxTransfers: Int = 25,
    now: () -> Long = { System.currentTimeMillis() },
): PhotoSyncResult {
    var uploaded = 0
    var downloaded = 0
    val notOnServer = mutableListOf<String>()
    var more = false
    var budget = maxTransfers

    for (up in planUploads(listPhotoRows(db), knownUploadedKeys(db))) {
        if (budget <= 0) {
            more = true
            return PhotoSyncResult(uploaded, downloaded, notOnServer, more)
        }
        val bytes = files.read(up.uri)
        if (bytes == null) continue
        budget -= 1
        transport.put(up.key, bytes)
        markUploaded(db, up.key, now())
        uploaded += 1
    }

    for (down in planDownloads(listPhotoRows(db), cutoff)) {
        if (skip.contains(down.key)) continue
        if (budget <= 0) {
            more = true
            return PhotoSyncResult(uploaded, downloaded, notOnServer, more)
        }
        budget -= 1
        val bytes = transport.get(down.key)
        if (bytes == null) {
            notOnServer.add(down.key)
            continue
        }
        val uri = files.save(down.receiptId, down.name, bytes)
        if (attachDownloadedPhoto(db, down.receiptId, uri, now())) downloaded += 1
    }
    return PhotoSyncResult(uploaded, downloaded, notOnServer, more)
}
