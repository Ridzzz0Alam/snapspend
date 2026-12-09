/**
 * Sync on the phone (D82, D83, D84): Google sign-in, the device token, and when to sync.
 *
 * - The device token lives in `expo-secure-store` (like the Gemini key); the signed-in email,
 *   device name, last sync time and last error live in `expo-sqlite/kv-store`.
 * - Syncs run when the app starts, when it comes back to the front, a few seconds after local
 *   changes, every 30 seconds while open (D92), and on "Sync now". Only one runs at a time.
 * - Each run also moves receipt photos (D93): upload this phone's new photos, sync the data, then
 *   download photos for receipts that arrived. A photo the server doesn't have yet is retried
 *   after 2 minutes.
 * - A 401 from the server means this phone was signed out (e.g. revoked from the other phone):
 *   the token is dropped and Settings shows "Sign in".
 *
 * Screens read the state with `useSyncState()`.
 */
import {
  GoogleSignin,
  isErrorWithCode,
  statusCodes,
} from '@react-native-google-signin/google-signin';
import { addDatabaseChangeListener } from 'expo-sqlite';
import Storage from 'expo-sqlite/kv-store';
import * as SecureStore from 'expo-secure-store';
import { useSyncExternalStore } from 'react';
import { fetch as expoFetch } from 'expo/fetch';
import { AppState, Platform } from 'react-native';

import { db } from '@/db/client';
import { runPhotoSync, type PhotoTransport } from '@/db/photoSyncRun';
import { runSync } from '@/db/sync';
import { isoFromDate } from '@/lib/dates';
import { retentionCutoff } from '@/lib/retention';
import { getRetention } from '@/media/photoRetention';
import { readPhotoBytes, saveDownloadedPhoto } from '@/media/receiptImages';
import {
  createSyncApi,
  GOOGLE_WEB_CLIENT_ID,
  SyncApiError,
  type SignedInDevice,
} from '@/lib/syncApi';

const TOKEN_KEY = 'sync_device_token';
const ACCOUNT_KEY = 'sync_account';
const LAST_SYNC_KEY = 'sync_last_synced_at';
const LAST_ERROR_KEY = 'sync_last_error';

const CHANGE_DELAY_MS = 4_000;
const PERIODIC_MS = 30_000;
/** Tables whose local changes should be pushed soon. */
const WATCHED_TABLES = new Set(['receipts', 'items', 'adjustments', 'categories', 'store_aliases']);

export interface SyncState {
  signedIn: boolean;
  email: string | null;
  device: string | null;
  running: boolean;
  lastSyncedAt: number | null;
  lastError: string | null;
}

const api = createSyncApi({
  binaryFetch: (url, init) => expoFetch(url, init as never) as unknown as Promise<Response>,
});

const PHOTO_RETRY_MS = 2 * 60_000;
/** Photo keys the server didn't have, and when to ask again. */
const photoNotBefore = new Map<string, number>();

/** One photo pass; returns whether more is waiting (the per-run limit was reached). */
async function syncPhotos(token: string): Promise<boolean> {
  const now = Date.now();
  for (const [key, until] of photoNotBefore) if (until <= now) photoNotBefore.delete(key);
  const transport: PhotoTransport = {
    put: (key, jpeg) => api.putPhoto(token, key, jpeg),
    get: (key) => api.getPhoto(token, key),
  };
  const out = await runPhotoSync(
    db,
    transport,
    { read: readPhotoBytes, save: saveDownloadedPhoto },
    {
      cutoff: retentionCutoff(getRetention(), isoFromDate(new Date())),
      skip: new Set(photoNotBefore.keys()),
    },
  );
  for (const key of out.notOnServer) photoNotBefore.set(key, now + PHOTO_RETRY_MS);
  return out.more;
}

let state: SyncState = {
  signedIn: false,
  email: null,
  device: null,
  running: false,
  lastSyncedAt: null,
  lastError: null,
};
const listeners = new Set<() => void>();

function setState(patch: Partial<SyncState>) {
  state = { ...state, ...patch };
  listeners.forEach((l) => l());
}

export function useSyncState(): SyncState {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => state,
  );
}

function deviceName(): string {
  const c = Platform.constants as { Brand?: string; Model?: string };
  const name = [c.Brand, c.Model].filter(Boolean).join(' ').trim();
  return (name || 'Android phone').slice(0, 60);
}

function loadLocalState() {
  let account: { email: string; device: string } | null = null;
  try {
    account = JSON.parse(Storage.getItemSync(ACCOUNT_KEY) ?? 'null');
  } catch {
    account = null;
  }
  const last = Number(Storage.getItemSync(LAST_SYNC_KEY) ?? '0');
  setState({
    email: account?.email ?? null,
    device: account?.device ?? null,
    lastSyncedAt: last > 0 ? last : null,
    lastError: Storage.getItemSync(LAST_ERROR_KEY) || null,
  });
}

async function getToken(): Promise<string | null> {
  try {
    return await SecureStore.getItemAsync(TOKEN_KEY);
  } catch {
    return null;
  }
}

/**
 * One receipt photo from the sync server, for From Cloud (D114). Null when this
 * phone isn't signed in or the server doesn't have it; throws `SyncApiError` on network problems.
 */
export async function fetchServerPhoto(key: string): Promise<Uint8Array | null> {
  const token = await getToken();
  if (!token) return null;
  return api.getPhoto(token, key);
}

async function forgetSignIn() {
  await SecureStore.deleteItemAsync(TOKEN_KEY).catch(() => undefined);
  Storage.removeItemSync(ACCOUNT_KEY);
  setState({ signedIn: false, email: null, device: null });
}

function recordError(message: string | null) {
  if (message) Storage.setItemSync(LAST_ERROR_KEY, message);
  else Storage.removeItemSync(LAST_ERROR_KEY);
  setState({ lastError: message });
}

// ---- Sign in / out ------------------------------------------------------------------

let configured = false;
function configureGoogle() {
  if (configured) return;
  GoogleSignin.configure({ webClientId: GOOGLE_WEB_CLIENT_ID });
  configured = true;
}

/**
 * Shows the Google account picker, exchanges the ID token for a device token and runs the first
 * sync. Returns null on success or when cancelled, else a message for the screen.
 */
export async function signIn(): Promise<string | null> {
  configureGoogle();
  try {
    await GoogleSignin.hasPlayServices({ showPlayServicesUpdateDialog: true });
    const res = await GoogleSignin.signIn();
    if (res.type !== 'success') return null;
    const idToken = res.data.idToken;
    if (!idToken) return 'Google did not return a sign-in token. Try again.';
    const device = deviceName();
    const out = await api.login(idToken, device);
    await SecureStore.setItemAsync(TOKEN_KEY, out.token);
    const email = res.data.user.email;
    Storage.setItemSync(ACCOUNT_KEY, JSON.stringify({ email, device: out.device }));
    setState({ signedIn: true, email, device: out.device });
    recordError(null);
    // Let the account picker show the choice again next time.
    await GoogleSignin.signOut().catch(() => undefined);
    void syncNow();
    return null;
  } catch (e) {
    await GoogleSignin.signOut().catch(() => undefined);
    if (isErrorWithCode(e)) {
      if (e.code === statusCodes.IN_PROGRESS) return null;
      if (e.code === statusCodes.PLAY_SERVICES_NOT_AVAILABLE) {
        return 'Google Play services are not available on this phone.';
      }
      return `Google sign-in failed (${e.code}).`;
    }
    if (e instanceof SyncApiError) return e.message;
    return 'Sign-in failed. Check the connection and try again.';
  }
}

/** Signs this phone out: revokes its token on the server (best effort) and forgets it here. */
export async function signOut(): Promise<void> {
  const token = await getToken();
  if (token) await api.logout(token).catch(() => undefined);
  await forgetSignIn();
  recordError(null);
}

export async function listDevices(): Promise<SignedInDevice[]> {
  const token = await getToken();
  if (!token) return [];
  try {
    return await api.devices(token);
  } catch (e) {
    if (e instanceof SyncApiError && e.kind === 'signed_out') await forgetSignIn();
    throw e;
  }
}

export async function revokeDevice(id: string): Promise<boolean> {
  const token = await getToken();
  if (!token) return false;
  return api.revoke(token, id);
}

// ---- Running syncs --------------------------------------------------------------------

let running: Promise<void> | null = null;
let again = false;
/** Ignore our own database writes until shortly after a run. */
let quietUntil = 0;

/** Runs a sync now (or right after the one in progress). Never throws; errors go to the state. */
export function syncNow(): Promise<void> {
  if (running) {
    again = true;
    return running;
  }
  running = (async () => {
    do {
      again = false;
      const token = await getToken();
      if (!token) {
        setState({ signedIn: false });
        break;
      }
      setState({ signedIn: true, running: true });
      try {
        // Photos first, so the other phone finds them when it pulls the receipt. A photo problem
        // never blocks the receipts themselves; it shows as the sync problem instead.
        let photoError: string | null = null;
        const photos = async () => {
          try {
            return await syncPhotos(token);
          } catch (e) {
            if (e instanceof SyncApiError && e.kind === 'signed_out') throw e;
            photoError = e instanceof Error ? e.message : 'Photo sync failed.';
            return false;
          }
        };
        let photosLeft = await photos();
        const data = await runSync(db, (req) => api.sync(token, req));
        if (data.applied > 0 || photosLeft) photosLeft = await photos();
        if (photosLeft && !photoError) again = true;
        const now = Date.now();
        Storage.setItemSync(LAST_SYNC_KEY, String(now));
        setState({ lastSyncedAt: now });
        recordError(photoError ? `Photo sync problem. ${photoError}` : null);
      } catch (e) {
        if (e instanceof SyncApiError && e.kind === 'signed_out') {
          await forgetSignIn();
          recordError('This phone was signed out. Sign in again to keep syncing.');
          break;
        }
        recordError(e instanceof Error ? e.message : 'Sync failed.');
      } finally {
        quietUntil = Date.now() + 1_500;
        setState({ running: false });
      }
    } while (again);
  })().finally(() => {
    running = null;
  });
  return running;
}

let changeTimer: ReturnType<typeof setTimeout> | null = null;
function syncSoon(delay = CHANGE_DELAY_MS) {
  if (!state.signedIn) return;
  if (changeTimer) clearTimeout(changeTimer);
  changeTimer = setTimeout(() => {
    changeTimer = null;
    void syncNow();
  }, delay);
}

let started = false;
/** Call once after the database migrations ran (root layout). */
export function startSync(): void {
  if (started) return;
  started = true;
  loadLocalState();
  void getToken().then((t) => {
    setState({ signedIn: !!t });
    if (t) void syncNow();
  });

  addDatabaseChangeListener((event) => {
    if (!WATCHED_TABLES.has(event.tableName)) return;
    if (state.running || Date.now() < quietUntil) return;
    syncSoon();
  });

  let timer: ReturnType<typeof setInterval> | null = setInterval(() => void syncNow(), PERIODIC_MS);
  AppState.addEventListener('change', (s) => {
    if (s === 'active') {
      void syncNow();
      if (!timer) timer = setInterval(() => void syncNow(), PERIODIC_MS);
    } else if (timer) {
      clearInterval(timer);
      timer = null;
    }
  });
}
