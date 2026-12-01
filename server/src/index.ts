/**
 * Snap Spend sync Worker (DECISIONS D80, D81, D82).
 *
 *   GET  /v1/health          -> { ok: true }                          (no token)
 *   POST /v1/login           -> { token, device } from a Google ID token  (no token)
 *   POST /v1/sync            -> push changed docs, pull newer ones
 *   POST /v1/logout          -> revoke this phone's token
 *   GET  /v1/devices         -> signed-in phones
 *   POST /v1/devices/revoke  -> { id } sign another phone out
 *   PUT  /v1/photos/<receiptId>/page-N.jpg  -> store a receipt photo in R2 (D93)
 *   GET  /v1/photos/<receiptId>/page-N.jpg  -> the photo, or 404
 * All but health and login need `Authorization: Bearer <device token>`.
 *
 * Secrets (never in the repo): DATABASE_URL, ALLOWED_EMAILS. Var: GOOGLE_CLIENT_ID.
 * R2 binding: PHOTOS (bucket `snapspend-photos`).
 */
import { neon, type NeonQueryFunction } from '@neondatabase/serverless';
import { createRemoteJWKSet, jwtVerify } from 'jose';

import type { DocKind, SyncDoc } from '../../src/lib/syncProtocol';
import {
  bearerHash,
  DEVICE_ID_LENGTH,
  handleLogin,
  revokeRequestSchema,
  type DeviceRow,
  type TokenStore,
  type VerifyGoogleToken,
} from './auth';
import { handlePhoto, photoPath, type PhotoBucket } from './photos';
import { handleSync, docKey, type StoredDoc, type SyncStore } from './sync';
import { MAX_PHOTO_BYTES } from '../../src/lib/photoSync';

export interface Env {
  DATABASE_URL: string;
  ALLOWED_EMAILS: string;
  GOOGLE_CLIENT_ID: string;
  PHOTOS: R2Bucket;
}

class R2Photos implements PhotoBucket {
  constructor(private bucket: R2Bucket) {}

  async put(key: string, bytes: Uint8Array) {
    await this.bucket.put(key, bytes, { httpMetadata: { contentType: 'image/jpeg' } });
  }

  async get(key: string) {
    const obj = await this.bucket.get(key);
    return obj ? new Uint8Array(await obj.arrayBuffer()) : null;
  }
}

/** Reads a photo upload, refusing anything over the limit before buffering it all. */
async function readPhotoBody(request: Request): Promise<Uint8Array | 'too_large'> {
  const length = Number(request.headers.get('content-length') ?? '0');
  if (length > MAX_PHOTO_BYTES) return 'too_large';
  const bytes = new Uint8Array(await request.arrayBuffer());
  return bytes.length > MAX_PHOTO_BYTES ? 'too_large' : bytes;
}

const GOOGLE_JWKS = createRemoteJWKSet(new URL('https://www.googleapis.com/oauth2/v3/certs'));

function googleVerifier(clientId: string): VerifyGoogleToken {
  return async (idToken) => {
    const { payload } = await jwtVerify(idToken, GOOGLE_JWKS, {
      issuer: ['https://accounts.google.com', 'accounts.google.com'],
      audience: clientId,
      clockTolerance: 60,
    });
    return { email: payload.email, email_verified: payload.email_verified };
  };
}

const MAX_BODY_BYTES = 2_000_000;

function json(status: number, data: unknown): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });
}

class NeonTokens implements TokenStore {
  constructor(private sql: NeonQueryFunction<false, false>) {}

  async create(tokenHash: string, device: string) {
    await this.sql`insert into sync_tokens (token_hash, device) values (${tokenHash}, ${device})`;
  }

  async check(tokenHash: string) {
    const rows = (await this.sql`
      update sync_tokens set last_used = now()
      where token_hash = ${tokenHash} and revoked_at is null
      returning device`) as { device: string }[];
    return rows[0]?.device ?? null;
  }

  async list(): Promise<DeviceRow[]> {
    const rows = (await this.sql`
      select left(token_hash, ${DEVICE_ID_LENGTH}) as id, device, created_at, last_used
      from sync_tokens where revoked_at is null order by created_at`) as {
      id: string;
      device: string;
      created_at: string;
      last_used: string | null;
    }[];
    return rows.map((r) => ({
      id: r.id,
      device: r.device,
      createdAt: new Date(r.created_at).toISOString(),
      lastUsed: r.last_used ? new Date(r.last_used).toISOString() : null,
    }));
  }

  async revoke(id: string) {
    const rows = (await this.sql`
      update sync_tokens set revoked_at = now()
      where left(token_hash, ${DEVICE_ID_LENGTH}) = ${id} and revoked_at is null
      returning 1 as revoked`) as unknown[];
    return rows.length > 0;
  }
}

async function readJson(
  request: Request,
): Promise<{ ok: true; body: unknown } | { ok: false; res: Response }> {
  const length = Number(request.headers.get('content-length') ?? '0');
  if (length > MAX_BODY_BYTES) return { ok: false, res: json(413, { error: 'request too large' }) };
  try {
    return { ok: true, body: await request.json() };
  } catch {
    return { ok: false, res: json(400, { error: 'body is not JSON' }) };
  }
}

class NeonStore implements SyncStore {
  constructor(private sql: NeonQueryFunction<false, false>) {}

  async versions(keys: { kind: DocKind; id: string }[]) {
    const out = new Map<string, number>();
    if (!keys.length) return out;
    const rows = (await this.sql`
      select kind, id, updated_at from sync_docs
      where (kind, id) in (select * from unnest(${keys.map((k) => k.kind)}::text[], ${keys.map((k) => k.id)}::text[]))
    `) as { kind: DocKind; id: string; updated_at: string }[];
    for (const r of rows) out.set(docKey(r), Number(r.updated_at));
    return out;
  }

  async write(docs: SyncDoc[]) {
    // One transaction; the table lock serializes writers so sequence numbers commit in order
    // and a concurrent pull can never skip one.
    const results = await this.sql.transaction([
      this.sql`lock table sync_docs in share row exclusive mode`,
      ...docs.map(
        (d) => this.sql`
          insert into sync_docs (kind, id, updated_at, deleted_at, body)
          values (${d.kind}, ${d.id}, ${d.updatedAt},
                  ${d.kind === 'receipt' || d.kind === 'balance' ? d.body.deletedAt : null}, ${JSON.stringify(d.body)}::jsonb)
          on conflict (kind, id) do update set
            updated_at = excluded.updated_at,
            deleted_at = excluded.deleted_at,
            body = excluded.body,
            seq = nextval('sync_seq'),
            received_at = now()
          where sync_docs.updated_at < excluded.updated_at
          returning 1 as written`,
      ),
    ]);
    return results.slice(1).filter((r) => (r as unknown[]).length > 0).length;
  }

  async since(cursor: number, limit: number): Promise<StoredDoc[]> {
    const rows = (await this.sql`
      select kind, id, updated_at, body, seq from sync_docs
      where seq > ${cursor} order by seq limit ${limit}
    `) as { kind: DocKind; id: string; updated_at: string; body: unknown; seq: string }[];
    return rows.map((r) => ({
      seq: Number(r.seq),
      doc: { kind: r.kind, id: r.id, updatedAt: Number(r.updated_at), body: r.body } as SyncDoc,
    }));
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const { pathname } = new URL(request.url);
    const route = `${request.method} ${pathname}`;
    if (route === 'GET /v1/health') return json(200, { ok: true });
    const known = [
      'POST /v1/login',
      'POST /v1/sync',
      'POST /v1/logout',
      'GET /v1/devices',
      'POST /v1/devices/revoke',
    ];
    const photoKey = photoPath(pathname);
    const isPhoto = photoKey !== null && (request.method === 'GET' || request.method === 'PUT');
    if (!known.includes(route) && !isPhoto) return json(404, { error: 'not found' });
    if (!env.DATABASE_URL || !env.GOOGLE_CLIENT_ID)
      return json(500, { error: 'server not configured' });

    const sql = neon(env.DATABASE_URL);
    const tokens = new NeonTokens(sql);
    try {
      if (route === 'POST /v1/login') {
        const read = await readJson(request);
        if (!read.ok) return read.res;
        const out = await handleLogin(read.body, {
          verify: googleVerifier(env.GOOGLE_CLIENT_ID),
          tokens,
          allowedEmails: env.ALLOWED_EMAILS,
        });
        return out.ok ? json(200, out.value) : json(out.status, { error: out.error });
      }

      const hash = await bearerHash(request.headers.get('authorization'));
      const device = hash ? await tokens.check(hash) : null;
      if (!hash || !device) return json(401, { error: 'signed out: sign in again' });
      const me = hash.slice(0, DEVICE_ID_LENGTH);

      if (isPhoto) {
        if (!env.PHOTOS) return json(500, { error: 'photo storage not configured' });
        let body: Uint8Array | null = null;
        if (request.method === 'PUT') {
          const read = await readPhotoBody(request);
          if (read === 'too_large') return json(413, { error: 'photo too large' });
          body = read;
        }
        const out = await handlePhoto(new R2Photos(env.PHOTOS), request.method, photoKey, body);
        if ('jpeg' in out) {
          return new Response(out.jpeg, {
            status: 200,
            headers: { 'content-type': 'image/jpeg', 'cache-control': 'private, no-store' },
          });
        }
        return json(out.status, out.json);
      }

      if (route === 'POST /v1/logout') return json(200, { revoked: await tokens.revoke(me) });
      if (route === 'GET /v1/devices') {
        const list = await tokens.list();
        return json(200, { devices: list.map((d) => ({ ...d, current: d.id === me })) });
      }
      if (route === 'POST /v1/devices/revoke') {
        const read = await readJson(request);
        if (!read.ok) return read.res;
        const parsed = revokeRequestSchema.safeParse(read.body);
        if (!parsed.success) return json(400, { error: 'id is required' });
        return json(200, { revoked: await tokens.revoke(parsed.data.id) });
      }

      // POST /v1/sync
      const read = await readJson(request);
      if (!read.ok) return read.res;
      const outcome = await handleSync(new NeonStore(sql), read.body);
      return outcome.ok
        ? json(200, outcome.response)
        : json(outcome.status, { error: outcome.error });
    } catch (err) {
      // Never echo database errors (they can include connection details) to the client.
      console.error('request failed', route, err instanceof Error ? err.message : err);
      return json(500, { error: 'server error' });
    }
  },
};
