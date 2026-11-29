/**
 * Receipt photos in R2 (D93). Pure request logic over a small bucket interface, so
 * `__tests__/syncPhotos.test.ts` runs it against `MemoryBucket`; `index.ts` wires the R2 binding.
 *
 *   PUT /v1/photos/<receiptId>/page-N.jpg   body: the JPEG (≤ 5 MB)   -> { stored: true }
 *   GET /v1/photos/<receiptId>/page-N.jpg                              -> the JPEG, or 404
 */
import { looksLikeJpeg, MAX_PHOTO_BYTES, parsePhotoKey } from '../../src/lib/photoSync';

export interface PhotoBucket {
  put(key: string, bytes: Uint8Array): Promise<void>;
  get(key: string): Promise<Uint8Array | null>;
}

export type PhotoOutcome =
  | { status: 200; json: { stored: true } }
  | { status: 200; jpeg: Uint8Array }
  | { status: 400 | 404 | 405 | 413; json: { error: string } };

/** Objects are stored under `receipts/` so the bucket could hold other things later. */
export function objectKey(photoKey: string): string {
  return `receipts/${photoKey}`;
}

/** `/v1/photos/<rest>` → `<rest>`, or null for other paths. */
export function photoPath(pathname: string): string | null {
  const prefix = '/v1/photos/';
  if (!pathname.startsWith(prefix)) return null;
  try {
    return decodeURIComponent(pathname.slice(prefix.length));
  } catch {
    return ''; // malformed escape: handled as a bad key (400)
  }
}

export async function handlePhoto(
  bucket: PhotoBucket,
  method: string,
  key: string,
  body: Uint8Array | null,
): Promise<PhotoOutcome> {
  if (!parsePhotoKey(key)) return { status: 400, json: { error: 'bad photo key' } };
  if (method === 'GET') {
    const bytes = await bucket.get(objectKey(key));
    return bytes ? { status: 200, jpeg: bytes } : { status: 404, json: { error: 'no such photo' } };
  }
  if (method !== 'PUT') return { status: 405, json: { error: 'method not allowed' } };
  if (!body || body.length === 0) return { status: 400, json: { error: 'empty photo' } };
  if (body.length > MAX_PHOTO_BYTES) return { status: 413, json: { error: 'photo too large' } };
  if (!looksLikeJpeg(body)) return { status: 400, json: { error: 'not a JPEG' } };
  // Photos never change after saving, so a repeated upload just writes the same bytes again.
  await bucket.put(objectKey(key), body);
  return { status: 200, json: { stored: true } };
}

export class MemoryBucket implements PhotoBucket {
  readonly objects = new Map<string, Uint8Array>();

  async put(key: string, bytes: Uint8Array) {
    this.objects.set(key, bytes.slice());
  }

  async get(key: string) {
    return this.objects.get(key)?.slice() ?? null;
  }
}
