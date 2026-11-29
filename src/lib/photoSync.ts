/**
 * Receipt photo sync, pure parts (D93). A photo is identified by `<receiptId>/page-N.jpg`: photos
 * never change after a receipt is saved (the edit form keeps them as they are), so the key is
 * permanent. The receipt's `photos` column lists its photo names and travels with the receipt; the
 * files go through the Worker to R2.
 */

/** `page-1.jpg` … `page-999.jpg`, as written by `receiptPageName`. */
export const PHOTO_NAME_RE = /^page-(\d{1,3})\.jpg$/;
/** Receipt ids are UUIDs here, but any short id without slashes is accepted. */
export const RECEIPT_ID_RE = /^[A-Za-z0-9._-]{1,100}$/;
/** The server refuses bigger uploads; a compressed page is about 0.2–0.6 MB (D45). */
export const MAX_PHOTO_BYTES = 5_000_000;

export function photoKey(receiptId: string, name: string): string {
  return `${receiptId}/${name}`;
}

/** Splits and checks a key; null if it isn't `<receiptId>/page-N.jpg`. */
export function parsePhotoKey(key: string): { receiptId: string; name: string } | null {
  const parts = key.split('/');
  if (parts.length !== 2) return null;
  const [receiptId = '', name = ''] = parts;
  if (!RECEIPT_ID_RE.test(receiptId) || receiptId === '.' || receiptId === '..') return null;
  if (!PHOTO_NAME_RE.test(name)) return null;
  return { receiptId, name };
}

function pageNumber(name: string): number {
  return Number(PHOTO_NAME_RE.exec(name)?.[1] ?? 0);
}

/** Valid photo names, each once, in page order. */
export function sortPhotoNames(names: readonly string[]): string[] {
  return [...new Set(names.filter((n) => PHOTO_NAME_RE.test(n)))].sort(
    (x, y) => pageNumber(x) - pageNumber(y),
  );
}

function parseStringArray(json: string | null | undefined): string[] {
  if (!json) return [];
  try {
    const v: unknown = JSON.parse(json);
    return Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : [];
  } catch {
    return [];
  }
}

export function basename(path: string): string {
  return path.slice(path.lastIndexOf('/') + 1);
}

/** Photo names from the stored `photos` column (invalid entries dropped). */
export function parsePhotoNames(json: string | null | undefined): string[] {
  return sortPhotoNames(parseStringArray(json));
}

/** Stored `imagePaths` JSON → file URIs. */
export function parseImagePathList(json: string | null | undefined): string[] {
  return parseStringArray(json);
}

/** Photo names of saved files (`…/receipts/<id>/page-1.jpg` → `page-1.jpg`). */
export function photoNamesFromPaths(paths: readonly string[]): string[] {
  return sortPhotoNames(paths.map(basename));
}

/** The `photos` column value for a list of names: JSON, or null when there are none. */
export function photosColumn(names: readonly string[]): string | null {
  const sorted = sortPhotoNames(names);
  return sorted.length ? JSON.stringify(sorted) : null;
}

/** Union of two `photos` column values (a pulled receipt never forgets a photo we know of). */
export function mergePhotosColumns(
  a: string | null | undefined,
  b: string | null | undefined,
): string | null {
  return photosColumn([...parsePhotoNames(a), ...parsePhotoNames(b)]);
}

export interface PhotoRow {
  id: string;
  date: string;
  imagePaths: string | null;
  photos: string | null;
  deletedAt: number | null;
}

export interface PhotoUpload {
  key: string;
  uri: string;
}

/**
 * Photos saved on this phone that the server may not have yet: every local file of a live receipt
 * whose key isn't in `uploaded`. Deleted receipts' photos aren't sent.
 */
export function planUploads(
  rows: readonly PhotoRow[],
  uploaded: ReadonlySet<string>,
): PhotoUpload[] {
  const out: PhotoUpload[] = [];
  for (const r of rows) {
    if (r.deletedAt != null || !RECEIPT_ID_RE.test(r.id)) continue;
    for (const uri of parseImagePathList(r.imagePaths)) {
      const name = basename(uri);
      if (!PHOTO_NAME_RE.test(name)) continue;
      const key = photoKey(r.id, name);
      if (!uploaded.has(key)) out.push({ key, uri });
    }
  }
  return out;
}

export interface PhotoDownload {
  key: string;
  receiptId: string;
  name: string;
}

/**
 * Photos a live receipt lists that aren't on this phone. Receipts dated before `cutoff` (the photo
 * retention setting, D74) are skipped: they would be deleted again at the next start.
 */
export function planDownloads(rows: readonly PhotoRow[], cutoff: string | null): PhotoDownload[] {
  const out: PhotoDownload[] = [];
  for (const r of rows) {
    if (r.deletedAt != null || !RECEIPT_ID_RE.test(r.id)) continue;
    if (cutoff && r.date < cutoff) continue;
    const local = new Set(photoNamesFromPaths(parseImagePathList(r.imagePaths)));
    for (const name of parsePhotoNames(r.photos)) {
      if (!local.has(name)) out.push({ key: photoKey(r.id, name), receiptId: r.id, name });
    }
  }
  return out;
}

/** Adds a downloaded file to the stored `imagePaths`, keeping page order. */
export function addImagePath(json: string | null, uri: string): string {
  const byName = new Map(parseImagePathList(json).map((p) => [basename(p), p]));
  byName.set(basename(uri), uri);
  const names = [...byName.keys()];
  const ordered = [...sortPhotoNames(names), ...names.filter((n) => !PHOTO_NAME_RE.test(n))];
  return JSON.stringify(ordered.map((n) => byName.get(n)));
}

/** JPEG files start with FF D8 FF. */
export function looksLikeJpeg(bytes: Uint8Array): boolean {
  return bytes.length > 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
}
