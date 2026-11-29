/**
 * One photo sync pass (D93): upload this phone's photos the server doesn't have yet, then download
 * photos that receipts list but this phone lacks. Files and network are injected, so
 * `__tests__/photoSync.test.ts` runs two phones against the in-memory bucket.
 */
import { planDownloads, planUploads } from '@/lib/photoSync';

import { attachDownloadedPhoto, knownUploadedKeys, listPhotoRows, markUploaded } from './photos';
import type { AppDatabase } from './types';

export interface PhotoFiles {
  /** The file's bytes, or null if it no longer exists. */
  read(uri: string): Promise<Uint8Array | null>;
  /** Writes `<receipts dir>/<receiptId>/<name>` and returns its URI. */
  save(receiptId: string, name: string, bytes: Uint8Array): Promise<string>;
}

export interface PhotoTransport {
  put(key: string, jpeg: Uint8Array): Promise<void>;
  /** null = not on the server (yet). */
  get(key: string): Promise<Uint8Array | null>;
}

export interface PhotoSyncResult {
  uploaded: number;
  downloaded: number;
  /** Keys the server didn't have; the caller waits a while before asking again. */
  notOnServer: string[];
  /** True if the per-run limit stopped it; the rest goes next time. */
  more: boolean;
}

/**
 * Runs uploads first, so a receipt's photos are on the server before the other phone pulls it.
 * A network or server error is thrown (nothing half-recorded: each photo is marked only after
 * it went through). `skip`: keys recently found missing on the server.
 */
export async function runPhotoSync(
  db: AppDatabase,
  transport: PhotoTransport,
  files: PhotoFiles,
  {
    cutoff = null,
    skip = new Set<string>(),
    maxTransfers = 25,
    now = Date.now,
  }: {
    cutoff?: string | null;
    skip?: ReadonlySet<string>;
    maxTransfers?: number;
    now?: () => number;
  } = {},
): Promise<PhotoSyncResult> {
  const result: PhotoSyncResult = { uploaded: 0, downloaded: 0, notOnServer: [], more: false };
  let budget = maxTransfers;

  for (const up of planUploads(listPhotoRows(db), knownUploadedKeys(db))) {
    if (budget <= 0) {
      result.more = true;
      return result;
    }
    const bytes = await files.read(up.uri);
    if (!bytes) continue; // file deleted meanwhile (e.g. photo retention)
    budget -= 1;
    await transport.put(up.key, bytes);
    markUploaded(db, up.key, now());
    result.uploaded += 1;
  }

  for (const down of planDownloads(listPhotoRows(db), cutoff)) {
    if (skip.has(down.key)) continue;
    if (budget <= 0) {
      result.more = true;
      return result;
    }
    budget -= 1;
    const bytes = await transport.get(down.key);
    if (!bytes) {
      result.notOnServer.push(down.key);
      continue;
    }
    const uri = await files.save(down.receiptId, down.name, bytes);
    if (attachDownloadedPhoto(db, down.receiptId, uri, now())) result.downloaded += 1;
  }
  return result;
}
