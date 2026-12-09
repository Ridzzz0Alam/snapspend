/** Database side of receipt photo sync (D93). The planning is pure (`src/lib/photoSync.ts`). */
import { and, eq, isNotNull, isNull, or } from 'drizzle-orm';

import type { GalleryRow } from '@/lib/photoGallery';
import {
  addImagePath,
  basename,
  mergePhotosColumns,
  photosColumn,
  type PhotoRow,
} from '@/lib/photoSync';

import { photoUploads, receipts } from './schema';
import type { AppDatabase } from './types';

/** Every receipt that has photo files here or lists photo names. */
export function listPhotoRows(db: Pick<AppDatabase, 'select'>): PhotoRow[] {
  return db
    .select({
      id: receipts.id,
      date: receipts.date,
      imagePaths: receipts.imagePaths,
      photos: receipts.photos,
      deletedAt: receipts.deletedAt,
    })
    .from(receipts)
    .where(or(isNotNull(receipts.imagePaths), isNotNull(receipts.photos)))
    .all();
}

/** Live expenses that list a photo or have photo files, for From Cloud (D114). */
export function listGalleryRows(db: Pick<AppDatabase, 'select'>): GalleryRow[] {
  return db
    .select({
      id: receipts.id,
      store: receipts.store,
      date: receipts.date,
      time: receipts.time,
      imagePaths: receipts.imagePaths,
      photos: receipts.photos,
      walletKey: receipts.walletKey,
      deletedAt: receipts.deletedAt,
    })
    .from(receipts)
    .where(
      and(
        isNull(receipts.deletedAt),
        or(isNotNull(receipts.imagePaths), isNotNull(receipts.photos)),
      ),
    )
    .all();
}

/** Keys this phone has uploaded or downloaded, so the server has them. */
export function knownUploadedKeys(db: Pick<AppDatabase, 'select'>): Set<string> {
  return new Set(
    db
      .select({ key: photoUploads.key })
      .from(photoUploads)
      .all()
      .map((r) => r.key),
  );
}

export function markUploaded(db: Pick<AppDatabase, 'insert'>, key: string, at: number): void {
  db.insert(photoUploads).values({ key, at }).onConflictDoNothing().run();
}

/**
 * Records a downloaded photo file on its receipt. Not an edit: `updatedAt` is left alone, so the
 * receipt isn't sent back. Returns false if the receipt is gone.
 */
export function attachDownloadedPhoto(
  db: AppDatabase,
  receiptId: string,
  uri: string,
  at: number,
): boolean {
  return db.transaction((tx) => {
    const row = tx
      .select({ imagePaths: receipts.imagePaths, photos: receipts.photos })
      .from(receipts)
      .where(eq(receipts.id, receiptId))
      .get();
    if (!row) return false;
    const name = basename(uri);
    tx.update(receipts)
      .set({
        imagePaths: addImagePath(row.imagePaths, uri),
        photos: mergePhotosColumns(row.photos, photosColumn([name])),
      })
      .where(eq(receipts.id, receiptId))
      .run();
    tx.insert(photoUploads)
      .values({ key: `${receiptId}/${name}`, at })
      .onConflictDoNothing()
      .run();
    return true;
  });
}
