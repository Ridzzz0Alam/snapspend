/**
 * Two-phone sync, device side (D80, D81, D83). Pure database logic: the network call is injected
 * as `send`, so `__tests__/sync.test.ts` can run two phones against the in-memory server.
 *
 * One run: push every receipt and balance entry changed since the last push (plus both list
 * documents), pull every
 * document changed on the server since our cursor, apply them with last-write-wins, repeat while
 * either side has more. Photo files go separately (`src/sync/photoTransfer.ts`, D93); a receipt
 * carries only its photo names (`photos`). `imagePaths` (this phone's file URIs) is never sent, and
 * a pulled receipt keeps this phone's own.
 */
import { gte, sql } from 'drizzle-orm';

import { FALLBACK_CATEGORY } from '@/lib/categories';
import {
  LIST_DOC_ID,
  MAX_PUSH,
  type Alias,
  type SyncDoc,
  type SyncRequest,
  type SyncResponse,
} from '@/lib/syncProtocol';

import { applyReceiptDoc, receiptDocs } from './backup';
import { applyBalanceEntry, balanceEntriesChangedSince } from './balance';
import { addMissingCategories, listCategories, listStoreAliases, writeOrder } from './lists';
import { receipts, storeAliases } from './schema';
import { getSyncNumber, setSyncNumber, touchList } from './syncState';
import type { AppDatabase } from './types';

export type SendSync = (request: SyncRequest) => Promise<SyncResponse>;

export interface SyncResult {
  pushed: number;
  /** Pulled documents that changed something here. */
  applied: number;
  /** Round trips made. */
  requests: number;
}

/** Safety net: a run never makes more requests than this (a run resumes next time). */
const MAX_REQUESTS = 50;

/** Documents to push: receipts changed at or after the last push mark, plus both lists. */
export function collectOutgoing(db: AppDatabase): SyncDoc[] {
  const mark = getSyncNumber(db, 'push_mark');
  const changed = receiptDocs(db, mark > 0 ? gte(receipts.updatedAt, mark) : undefined);
  return [
    ...changed.map((body): SyncDoc => ({
      kind: 'receipt',
      id: body.id,
      updatedAt: body.updatedAt,
      // File URIs are per phone; the photo names travel in `photos` (D93).
      body: { ...body, imagePaths: null },
    })),
    {
      kind: 'categories',
      id: LIST_DOC_ID,
      updatedAt: getSyncNumber(db, 'categories_updated_at'),
      body: listCategories(db),
    },
    {
      kind: 'aliases',
      id: LIST_DOC_ID,
      updatedAt: getSyncNumber(db, 'aliases_updated_at'),
      body: listStoreAliases(db),
    },
    // Main balance entries (D105), like receipts: the ones changed since the last push.
    ...balanceEntriesChangedSince(db, mark).map((body): SyncDoc => ({
      kind: 'balance',
      id: body.id,
      updatedAt: body.updatedAt,
      body,
    })),
  ];
}

/** Applies pulled documents in one transaction; returns how many changed something. */
export function applyIncoming(db: AppDatabase, docs: readonly SyncDoc[]): number {
  if (docs.length === 0) return 0;
  let applied = 0;
  db.transaction((tx) => {
    const usedCategories: string[] = [];
    for (const doc of docs) {
      if (doc.kind === 'receipt') {
        if (applyReceiptDoc(tx, doc.body, { keepLocalImages: true }) !== 'unchanged') {
          applied += 1;
          if (doc.body.category) usedCategories.push(doc.body.category);
          usedCategories.push(...doc.body.items.map((it) => it.category));
        }
      } else if (doc.kind === 'categories') {
        if (doc.updatedAt > getSyncNumber(tx, 'categories_updated_at')) {
          const list = doc.body.includes(FALLBACK_CATEGORY)
            ? doc.body
            : [...doc.body, FALLBACK_CATEGORY];
          // Keep the remote time so this isn't pushed back as a newer edit.
          writeOrder(tx, list, doc.updatedAt);
          applied += 1;
        }
      } else if (doc.kind === 'balance') {
        if (applyBalanceEntry(tx as unknown as AppDatabase, doc.body)) applied += 1;
      } else if (doc.updatedAt > getSyncNumber(tx, 'aliases_updated_at')) {
        replaceAliases(tx, doc.body);
        touchList(tx, 'aliases', doc.updatedAt);
        applied += 1;
      }
    }
    // Every category a receipt uses must be in the list; filling a gap isn't an edit.
    addMissingCategories(tx, [...usedCategories, ...listUsedCategories(tx)], null);
  });
  return applied;
}

type Tx = Parameters<Parameters<AppDatabase['transaction']>[0]>[0];

function replaceAliases(tx: Tx, aliases: readonly Alias[]): void {
  tx.delete(storeAliases).run();
  if (aliases.length)
    tx.insert(storeAliases)
      .values([...aliases])
      .onConflictDoNothing()
      .run();
}

/** Every category used by an item or as a receipt-level category. */
function listUsedCategories(tx: Tx): string[] {
  return tx
    .all<{ c: string }>(
      sql`select distinct category as c from items
          union
          select distinct category as c from receipts where category is not null`,
    )
    .map((r) => r.c)
    .filter(Boolean);
}

/**
 * Runs one full sync. `now` is the local clock: the push mark is taken *before* collecting, so a
 * change made while the request is in flight is pushed next time. Throws whatever `send` throws;
 * nothing is marked as pushed unless every push in the run succeeded.
 */
export async function runSync(
  db: AppDatabase,
  send: SendSync,
  { now = Date.now }: { now?: () => number } = {},
): Promise<SyncResult> {
  const startedAt = now();
  const markAtStart = getSyncNumber(db, 'push_mark');
  const outgoing = collectOutgoing(db);
  const result: SyncResult = { pushed: 0, applied: 0, requests: 0 };

  let offset = 0;
  let more = true;
  while ((offset < outgoing.length || more) && result.requests < MAX_REQUESTS) {
    const batch = outgoing.slice(offset, offset + MAX_PUSH);
    const response = await send({ cursor: getSyncNumber(db, 'cursor'), docs: batch });
    result.requests += 1;
    offset += batch.length;
    result.pushed += response.accepted;
    result.applied += applyIncoming(db, response.docs);
    setSyncNumber(db, 'cursor', response.cursor);
    more = response.more;
  }
  // Only advance the mark if nobody moved it meanwhile: a backup import resets it to 0 to
  // re-send everything, and that reset must survive a sync that was already in flight.
  if (offset >= outgoing.length && getSyncNumber(db, 'push_mark') === markAtStart) {
    setSyncNumber(db, 'push_mark', startedAt);
  }
  return result;
}
