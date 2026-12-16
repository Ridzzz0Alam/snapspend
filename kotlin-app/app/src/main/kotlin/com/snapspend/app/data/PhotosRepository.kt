package com.snapspend.app.data

import com.snapspend.app.data.db.PhotoUploadEntity
import com.snapspend.app.data.db.SnapSpendDatabase
import com.snapspend.core.misc.GalleryRow
import com.snapspend.core.sync.PhotoRow
import com.snapspend.core.sync.addImagePath
import com.snapspend.core.sync.basename
import com.snapspend.core.sync.mergePhotosColumns
import com.snapspend.core.sync.photosColumn

fun listPhotoRows(db: SnapSpendDatabase): List<PhotoRow> =
    db.receiptDao().photoRows().map { r ->
        PhotoRow(
            id = r.id,
            date = r.date,
            imagePaths = r.imagePaths,
            photos = r.photos,
            deletedAt = r.deletedAt,
        )
    }

fun listGalleryRows(db: SnapSpendDatabase): List<GalleryRow> =
    db.receiptDao().galleryRows().map { r ->
        GalleryRow(
            id = r.id,
            store = r.store,
            date = r.date,
            time = r.time,
            imagePaths = r.imagePaths,
            photos = r.photos,
            walletKey = r.walletKey,
            deletedAt = r.deletedAt,
        )
    }

fun knownUploadedKeys(db: SnapSpendDatabase): Set<String> = db.photoUploadDao().keys().toSet()

fun markUploaded(
    db: SnapSpendDatabase,
    key: String,
    at: Long,
) {
    db.photoUploadDao().insertIgnore(PhotoUploadEntity(key, at))
}

fun attachDownloadedPhoto(
    db: SnapSpendDatabase,
    receiptId: String,
    uri: String,
    at: Long,
): Boolean =
    db.inTx {
        val row = db.receiptDao().get(receiptId) ?: return@inTx false
        val name = basename(uri)
        db.receiptDao().update(
            row.copy(
                imagePaths = addImagePath(row.imagePaths, uri),
                photos = mergePhotosColumns(row.photos, photosColumn(listOf(name))),
            ),
        )
        db.photoUploadDao().insertIgnore(PhotoUploadEntity("$receiptId/$name", at))
        true
    }
