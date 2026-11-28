/**
 * Snap Spend sync Worker (DECISIONS D80, D81).
 *
 *   GET  /v1/health  -> { ok: true }                (no token needed)
 *   POST /v1/sync    -> push changed docs, pull newer ones (Authorization: Bearer <sync token>)
 *
 * The Neon connection string is the secret DATABASE_URL; it never leaves Cloudflare.
 */
import { neon, type NeonQueryFunction } from '@neondatabase/serverless';

import type { DocKind, SyncDoc } from '../../src/lib/syncProtocol';
import { handleSync, docKey, type StoredDoc, type SyncStore } from './sync';

export interface Env {
  DATABASE_URL: string;
}

const MAX_BODY_BYTES = 2_000_000;

function json(status: number, data: unknown): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });
}

async function sha256Hex(text: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

/** Returns the device name for a valid, unrevoked token, or null. */
async function authenticate(
  sql: NeonQueryFunction<false, false>,
  request: Request,
): Promise<string | null> {
  const header = request.headers.get('authorization') ?? '';
  const match = /^Bearer\s+([A-Za-z0-9_-]{32,128})$/.exec(header);
  if (!match?.[1]) return null;
  const hash = await sha256Hex(match[1]);
  const rows = (await sql`
    update sync_tokens set last_used = now()
    where token_hash = ${hash} and revoked_at is null
    returning device`) as { device: string }[];
  return rows[0]?.device ?? null;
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
                  ${d.kind === 'receipt' ? d.body.deletedAt : null}, ${JSON.stringify(d.body)}::jsonb)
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
    const url = new URL(request.url);
    if (url.pathname === '/v1/health' && request.method === 'GET') return json(200, { ok: true });
    if (url.pathname !== '/v1/sync') return json(404, { error: 'not found' });
    if (request.method !== 'POST') return json(405, { error: 'use POST' });
    if (!env.DATABASE_URL) return json(500, { error: 'server not configured' });

    const sql = neon(env.DATABASE_URL);
    try {
      const device = await authenticate(sql, request);
      if (!device) return json(401, { error: 'invalid or revoked sync token' });

      const length = Number(request.headers.get('content-length') ?? '0');
      if (length > MAX_BODY_BYTES) return json(413, { error: 'request too large' });
      let body: unknown;
      try {
        body = await request.json();
      } catch {
        return json(400, { error: 'body is not JSON' });
      }

      const outcome = await handleSync(new NeonStore(sql), body);
      return outcome.ok
        ? json(200, outcome.response)
        : json(outcome.status, { error: outcome.error });
    } catch (err) {
      // Never echo database errors (they can include connection details) to the client.
      console.error('sync failed', err instanceof Error ? err.message : err);
      return json(500, { error: 'server error' });
    }
  },
};
