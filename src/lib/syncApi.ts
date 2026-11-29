/**
 * Client for the sync Worker (D81, D82). `fetch` is injected so `__tests__/syncApi.test.ts` can
 * test it without a network. Every response is validated with zod before it reaches the database.
 */
import { z } from 'zod';

import { syncResponseSchema, type SyncRequest, type SyncResponse } from './syncProtocol';

/** Not secret. The Worker URL and the Web OAuth client ID that Google ID tokens are issued for. */
export const SYNC_URL = 'https://snapspend-sync.snapspend-sync.workers.dev';
export const GOOGLE_WEB_CLIENT_ID =
  '134101368840-oe53qs8n4t18cdgvhvkavnou6khqfuqq.apps.googleusercontent.com';

export type SyncErrorKind =
  /** The device token is missing, unknown or revoked: sign in again. */
  | 'signed_out'
  /** Google account not on the server's allow-list. */
  | 'not_allowed'
  | 'network'
  | 'server'
  | 'bad_response';

export class SyncApiError extends Error {
  constructor(
    readonly kind: SyncErrorKind,
    message: string,
  ) {
    super(message);
    this.name = 'SyncApiError';
  }
}

const loginSchema = z.object({ token: z.string().min(32), device: z.string() });
const devicesSchema = z.object({
  devices: z.array(
    z.object({
      id: z.string(),
      device: z.string(),
      createdAt: z.string(),
      lastUsed: z.string().nullable(),
      current: z.boolean(),
    }),
  ),
});
const revokedSchema = z.object({ revoked: z.boolean() });

export type SignedInDevice = z.infer<typeof devicesSchema>['devices'][number];

type Fetch = (url: string, init: RequestInit) => Promise<Response>;

export function createSyncApi({
  baseUrl = SYNC_URL,
  fetch: doFetch = (url, init) => fetch(url, init),
  binaryFetch,
  timeoutMs = 30_000,
  photoTimeoutMs = 60_000,
}: {
  baseUrl?: string;
  fetch?: Fetch;
  /** For photo bytes (the app passes `expo/fetch`, which handles binary bodies); defaults to `fetch`. */
  binaryFetch?: Fetch;
  timeoutMs?: number;
  photoTimeoutMs?: number;
} = {}) {
  const fetchBytes = binaryFetch ?? doFetch;

  /** Photo transfer (D93). GET returns null for 404 (not uploaded yet). */
  async function photo(
    method: 'GET' | 'PUT',
    key: string,
    token: string,
    body?: Uint8Array,
  ): Promise<Uint8Array | null> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), photoTimeoutMs);
    const path = key.split('/').map(encodeURIComponent).join('/');
    try {
      let res: Response;
      try {
        res = await fetchBytes(`${baseUrl}/v1/photos/${path}`, {
          method,
          signal: controller.signal,
          headers: {
            authorization: `Bearer ${token}`,
            ...(body ? { 'content-type': 'image/jpeg' } : {}),
          },
          body: body as BodyInit | undefined,
        });
      } catch {
        throw new SyncApiError('network', 'No connection to the sync server.');
      }
      if (res.status === 401) throw new SyncApiError('signed_out', 'Signed out. Sign in again.');
      if (method === 'GET' && res.status === 404) return null;
      if (!res.ok) throw new SyncApiError('server', `Photo transfer failed (${res.status}).`);
      if (method === 'PUT') return null;
      try {
        return new Uint8Array(await res.arrayBuffer());
      } catch {
        throw new SyncApiError('network', 'The photo download was cut off.');
      }
    } finally {
      clearTimeout(timer);
    }
  }

  async function call<T>(
    method: 'GET' | 'POST',
    path: string,
    schema: z.ZodType<T>,
    { token, body }: { token?: string; body?: unknown } = {},
  ): Promise<T> {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    let res: Response;
    try {
      res = await doFetch(`${baseUrl}${path}`, {
        method,
        signal: controller.signal,
        headers: {
          ...(body !== undefined ? { 'content-type': 'application/json' } : {}),
          ...(token ? { authorization: `Bearer ${token}` } : {}),
        },
        body: body !== undefined ? JSON.stringify(body) : undefined,
      });
    } catch {
      throw new SyncApiError('network', 'No connection to the sync server.');
    } finally {
      clearTimeout(timer);
    }

    let data: unknown = null;
    try {
      data = await res.json();
    } catch {
      // handled below
    }
    const serverMessage =
      data && typeof data === 'object' && 'error' in data && typeof data.error === 'string'
        ? data.error
        : null;

    if (res.status === 401) {
      throw new SyncApiError('signed_out', serverMessage ?? 'Signed out. Sign in again.');
    }
    if (res.status === 403) {
      throw new SyncApiError(
        'not_allowed',
        serverMessage ?? 'This account is not allowed to sync.',
      );
    }
    if (!res.ok) {
      throw new SyncApiError(
        'server',
        `Sync server error (${res.status})${serverMessage ? `: ${serverMessage}` : ''}.`,
      );
    }
    const parsed = schema.safeParse(data);
    if (!parsed.success) {
      throw new SyncApiError('bad_response', 'The sync server sent an unexpected answer.');
    }
    return parsed.data;
  }

  return {
    login: (idToken: string, device: string) =>
      call('POST', '/v1/login', loginSchema, { body: { idToken, device } }),
    sync: (token: string, request: SyncRequest): Promise<SyncResponse> =>
      call('POST', '/v1/sync', syncResponseSchema, { token, body: request }),
    devices: async (token: string) =>
      (await call('GET', '/v1/devices', devicesSchema, { token })).devices,
    revoke: async (token: string, id: string) =>
      (await call('POST', '/v1/devices/revoke', revokedSchema, { token, body: { id } })).revoked,
    logout: async (token: string) =>
      (await call('POST', '/v1/logout', revokedSchema, { token })).revoked,
    putPhoto: async (token: string, key: string, jpeg: Uint8Array): Promise<void> => {
      await photo('PUT', key, token, jpeg);
    },
    getPhoto: (token: string, key: string) => photo('GET', key, token),
  };
}

export type SyncApi = ReturnType<typeof createSyncApi>;

/** "Synced just now / 5 min ago / today 14:03 / 28/11 14:03" for Settings. */
export function formatLastSynced(at: number | null, now: number): string {
  if (!at) return 'Never synced';
  const mins = Math.floor((now - at) / 60_000);
  if (mins < 1) return 'Synced just now';
  if (mins < 60) return `Synced ${mins} min ago`;
  const d = new Date(at);
  const hhmm = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  const today = new Date(now);
  if (d.toDateString() === today.toDateString()) return `Synced today ${hhmm}`;
  return `Synced ${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')} ${hhmm}`;
}
