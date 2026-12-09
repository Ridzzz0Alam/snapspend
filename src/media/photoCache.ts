/**
 * Receipt photos loaded from the sync server for viewing only (From Cloud, D114): kept in the cache directory
 * (`<cache>/server-photos/<receiptId>/page-N.jpg`), never added to the expense's `imagePaths`, so
 * photo retention (D74) and sync stay as they are. Android may clear the cache; the photo is then
 * loaded again the next time it is shown.
 */
import { Directory, File, Paths } from 'expo-file-system';
import { useEffect, useMemo, useState } from 'react';

import { galleryPages } from '@/lib/photoGallery';
import { looksLikeJpeg, parsePhotoKey } from '@/lib/photoSync';
import { fileExists } from '@/media/receiptPhotos';
import { fetchServerPhoto } from '@/sync/syncService';

function cacheFile(key: string): File | null {
  const parsed = parsePhotoKey(key);
  if (!parsed) return null;
  return new File(new Directory(Paths.cache, 'server-photos', parsed.receiptId), parsed.name);
}

/** The cached copy of a server photo, or null. */
export function cachedPhotoUri(key: string): string | null {
  try {
    const f = cacheFile(key);
    return f?.exists ? f.uri : null;
  } catch {
    return null;
  }
}

/** Downloads at a time; the rest wait their turn. */
const MAX_PARALLEL = 3;
let running = 0;
const waiting: (() => void)[] = [];
const inFlight = new Map<string, Promise<string | null>>();

async function slot<T>(work: () => Promise<T>): Promise<T> {
  if (running >= MAX_PARALLEL) await new Promise<void>((resolve) => waiting.push(resolve));
  running++;
  try {
    return await work();
  } finally {
    running--;
    waiting.shift()?.();
  }
}

/**
 * Loads a photo from the server into the cache and returns its URI. Null when the server doesn't
 * have it or this phone isn't signed in. Throws on network problems.
 */
export function loadServerPhoto(key: string): Promise<string | null> {
  const cached = cachedPhotoUri(key);
  if (cached) return Promise.resolve(cached);
  const pending = inFlight.get(key);
  if (pending) return pending;
  const job = slot(async () => {
    const bytes = await fetchServerPhoto(key);
    const f = cacheFile(key);
    if (!bytes || !f || !looksLikeJpeg(bytes)) return null;
    f.parentDirectory.create({ intermediates: true, idempotent: true });
    if (f.exists) f.delete();
    f.create();
    await f.write(bytes);
    return f.uri;
  }).finally(() => inFlight.delete(key));
  inFlight.set(key, job);
  return job;
}

export type PhotoState =
  | { status: 'ready'; uri: string }
  | { status: 'loading' }
  | { status: 'missing' }
  | { status: 'error' };

/**
 * A page to show: the local file, else the cached server copy, else it is loaded from the server.
 * `attempt` changes to try again after an error.
 */
export function usePhoto(localUri: string | null, key: string, attempt = 0): PhotoState {
  const tag = `${key}|${attempt}`;
  const [result, setResult] = useState<{ tag: string; state: PhotoState } | null>(null);
  const ready = localUri ?? cachedPhotoUri(key);
  useEffect(() => {
    if (localUri ?? cachedPhotoUri(key)) return;
    let alive = true;
    const done = (state: PhotoState) => alive && setResult({ tag: `${key}|${attempt}`, state });
    loadServerPhoto(key).then(
      (uri) => done(uri ? { status: 'ready', uri } : { status: 'missing' }),
      () => done({ status: 'error' }),
    );
    return () => {
      alive = false;
    };
  }, [localUri, key, attempt]);
  if (ready) return { status: 'ready', uri: ready };
  return result?.tag === tag ? result.state : { status: 'loading' };
}

/**
 * The pages of an expense to show on its screen: local files first, and pages only on the server
 * loaded into the cache (D114). Returns the URIs that are ready, in page order.
 */
export function useExpensePhotos(
  receiptId: string,
  imagePaths: string | null,
  photos: string | null,
): string[] {
  const pages = useMemo(
    () =>
      galleryPages(
        {
          id: receiptId,
          store: '',
          date: '',
          time: null,
          imagePaths,
          photos,
          walletKey: null,
          deletedAt: null,
        },
        fileExists,
      ),
    [receiptId, imagePaths, photos],
  );
  const [loaded, setLoaded] = useState<Record<string, string>>({});
  useEffect(() => {
    let alive = true;
    for (const p of pages) {
      if (p.localUri) continue;
      loadServerPhoto(p.key).then(
        (uri) => alive && uri && setLoaded((m) => ({ ...m, [p.key]: uri })),
        () => undefined,
      );
    }
    return () => {
      alive = false;
    };
  }, [pages]);
  return pages
    .map((p) => p.localUri ?? loaded[p.key] ?? cachedPhotoUri(p.key))
    .filter((u): u is string => !!u);
}
