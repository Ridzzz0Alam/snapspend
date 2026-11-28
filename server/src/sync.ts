/**
 * The Worker's sync logic (D80, D81), independent of Cloudflare and Neon so it can be unit-tested
 * with an in-memory store (`__tests__/syncServer.test.ts`).
 */
import {
  MAX_PULL,
  shouldReplace,
  syncRequestSchema,
  type DocKind,
  type SyncDoc,
  type SyncResponse,
} from '../../src/lib/syncProtocol';

export interface StoredDoc {
  doc: SyncDoc;
  /** Server sequence number, bumped on every write; the pull cursor. */
  seq: number;
}

/**
 * Storage used by `handleSync`. `write` runs all its upserts as one serialized transaction, so
 * sequence numbers become visible in order and a pull never skips a document.
 */
export interface SyncStore {
  /** Current `updatedAt` of each requested document that exists. Key: `${kind}:${id}`. */
  versions(keys: { kind: DocKind; id: string }[]): Promise<Map<string, number>>;
  /** Insert or replace these documents, but only where the stored copy is still older. Returns how many were written. */
  write(docs: SyncDoc[]): Promise<number>;
  /** Documents with `seq > cursor`, oldest first, at most `limit`. */
  since(cursor: number, limit: number): Promise<StoredDoc[]>;
}

export const docKey = (d: { kind: DocKind; id: string }) => `${d.kind}:${d.id}`;

export type SyncOutcome =
  { ok: true; response: SyncResponse } | { ok: false; status: 400; error: string };

/** Handles one push-then-pull request body (already JSON-parsed). */
export async function handleSync(store: SyncStore, body: unknown): Promise<SyncOutcome> {
  const parsed = syncRequestSchema.safeParse(body);
  if (!parsed.success) {
    const first = parsed.error.issues[0];
    return {
      ok: false,
      status: 400,
      error: first ? `${first.path.join('.') || 'body'}: ${first.message}` : 'invalid request',
    };
  }
  const { cursor, docs } = parsed.data;

  // If one request carries the same document twice, keep the newest.
  const newest = new Map<string, SyncDoc>();
  for (const d of docs) {
    const k = docKey(d);
    const prev = newest.get(k);
    if (!prev || d.updatedAt > prev.updatedAt) newest.set(k, d);
  }
  const unique = [...newest.values()];

  const current = await store.versions(unique);
  const toWrite = unique.filter((d) => shouldReplace(current.get(docKey(d)), d.updatedAt));
  // `write` re-checks inside its transaction, so a concurrent push can only make this smaller.
  const accepted = toWrite.length ? await store.write(toWrite) : 0;

  const rows = await store.since(cursor, MAX_PULL + 1);
  const more = rows.length > MAX_PULL;
  const page = more ? rows.slice(0, MAX_PULL) : rows;
  const last = page[page.length - 1];
  return {
    ok: true,
    response: {
      accepted,
      stale: docs.length - accepted,
      docs: page.map((r) => r.doc),
      cursor: last ? last.seq : cursor,
      more,
    },
  };
}

/** In-memory `SyncStore` for tests and local experiments. */
export class MemoryStore implements SyncStore {
  private rows = new Map<string, StoredDoc>();
  private seq = 0;

  async versions(keys: { kind: DocKind; id: string }[]) {
    const out = new Map<string, number>();
    for (const k of keys) {
      const row = this.rows.get(docKey(k));
      if (row) out.set(docKey(k), row.doc.updatedAt);
    }
    return out;
  }

  async write(docs: SyncDoc[]) {
    let n = 0;
    for (const d of docs) {
      const row = this.rows.get(docKey(d));
      if (!shouldReplace(row?.doc.updatedAt, d.updatedAt)) continue;
      this.seq += 1;
      this.rows.set(docKey(d), { doc: d, seq: this.seq });
      n += 1;
    }
    return n;
  }

  async since(cursor: number, limit: number) {
    return [...this.rows.values()]
      .filter((r) => r.seq > cursor)
      .sort((a, b) => a.seq - b.seq)
      .slice(0, limit);
  }
}
