/**
 * JSON backup (Phase 8, D72). The backup holds every receipt, including soft-deleted ones (so a
 * delete reaches the other phone), with items, adjustments and store aliases. Receipt photos
 * are not included; the category list is (D73). Import **merges** (D44): a receipt is added if missing, replaced if the
 * backup's copy has a newer `updatedAt`, otherwise left alone. Store aliases are added when
 * missing; local ones are kept.
 */
import { asc, eq, inArray, type SQL } from 'drizzle-orm';
import { z } from 'zod';

import { mergePhotosColumns } from '@/lib/photoSync';
import {
  aliasSchema,
  balanceDocSchema,
  receiptDocSchema,
  type ReceiptDoc,
} from '@/lib/syncProtocol';

import { applyBalanceEntry, balanceEntriesChangedSince } from './balance';
import { addMissingCategories, listCategories } from './lists';
import { adjustments, items, receipts, storeAliases } from './schema';
import { setSyncNumber } from './syncState';
import type { AppDatabase } from './types';

export const BACKUP_FORMAT = 'snapspend-backup';
export const BACKUP_VERSION = 1;

const backupSchema = z.object({
  format: z.literal(BACKUP_FORMAT),
  version: z.literal(BACKUP_VERSION),
  exportedAt: z.number().int(),
  receipts: z.array(receiptDocSchema),
  storeAliases: z.array(aliasSchema),
  /** The category list in order (D73). Optional: older v1 backups don't have it. */
  categories: z.array(z.string()).optional(),
  /** Main balance entries, deleted ones included (D105). Optional: older backups don't have it. */
  balance: z.array(balanceDocSchema).optional(),
});

export type Backup = z.infer<typeof backupSchema>;

/**
 * Receipt documents (receipt + items + adjustments), deleted ones included, oldest first.
 * `where` narrows the receipts (sync passes "changed since"); items and adjustments are fetched
 * only for those receipts.
 */
export function receiptDocs(db: Pick<AppDatabase, 'select'>, where?: SQL): ReceiptDoc[] {
  const rows = db
    .select()
    .from(receipts)
    .where(where)
    .orderBy(asc(receipts.date), asc(receipts.createdAt))
    .all();
  if (rows.length === 0) return [];
  // No filter: read every child row instead of a huge IN (...) list.
  const ids = where ? rows.map((r) => r.id) : null;
  const itemRows = db
    .select()
    .from(items)
    .where(ids ? inArray(items.receiptId, ids) : undefined)
    .orderBy(asc(items.receiptId), asc(items.position))
    .all();
  const adjRows = db
    .select()
    .from(adjustments)
    .where(ids ? inArray(adjustments.receiptId, ids) : undefined)
    .all();
  const byReceipt = new Map<string, ReceiptDoc>(
    rows.map((r) => [r.id, { ...r, items: [], adjustments: [] }]),
  );
  for (const { receiptId, ...it } of itemRows) byReceipt.get(receiptId)?.items.push(it);
  for (const { receiptId, ...a } of adjRows) byReceipt.get(receiptId)?.adjustments.push(a);
  return [...byReceipt.values()];
}

export function buildBackup(db: AppDatabase, now: number = Date.now()): Backup {
  return {
    format: BACKUP_FORMAT,
    version: BACKUP_VERSION,
    exportedAt: now,
    receipts: receiptDocs(db),
    storeAliases: db.select().from(storeAliases).all(),
    categories: listCategories(db),
    balance: balanceEntriesChangedSince(db, 0),
  };
}

export type ParseResult = { ok: true; backup: Backup } | { ok: false; error: string };

export function parseBackup(text: string): ParseResult {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    return { ok: false, error: 'This file is not valid JSON.' };
  }
  const v = value as { format?: unknown; version?: unknown };
  if (v?.format !== BACKUP_FORMAT) {
    return { ok: false, error: 'This file is not a Snap Spend backup.' };
  }
  if (typeof v.version === 'number' && v.version > BACKUP_VERSION) {
    return { ok: false, error: 'This backup was made by a newer version of Snap Spend.' };
  }
  const parsed = backupSchema.safeParse(value);
  if (!parsed.success) {
    const first = parsed.error.issues[0];
    return {
      ok: false,
      error: `The backup file is damaged (${first ? `${first.path.join('.')}: ${first.message}` : 'invalid'}).`,
    };
  }
  return { ok: true, backup: parsed.data };
}

export interface MergeResult {
  added: number;
  updated: number;
  unchanged: number;
}

type Tx = Parameters<Parameters<AppDatabase['transaction']>[0]>[0];

/**
 * Last write wins for one receipt document (D44): adds it if missing, replaces it (with its items
 * and adjustments) if `doc.updatedAt` is newer, otherwise leaves the local copy. Used by backup
 * import and by sync (D83). `keepLocalImages`: keep this phone's `imagePaths` (sync, since photos
 * stay on the phone that took them until photo sync exists).
 */
export function applyReceiptDoc(
  tx: Tx,
  doc: ReceiptDoc,
  { keepLocalImages = false }: { keepLocalImages?: boolean } = {},
): 'added' | 'updated' | 'unchanged' {
  const { items: itemList, adjustments: adjList, ...row } = doc;
  const local = tx
    .select({
      updatedAt: receipts.updatedAt,
      imagePaths: receipts.imagePaths,
      photos: receipts.photos,
    })
    .from(receipts)
    .where(eq(receipts.id, row.id))
    .get();
  if (local && local.updatedAt >= row.updatedAt) return 'unchanged';
  if (keepLocalImages) row.imagePaths = local?.imagePaths ?? null;
  // A receipt never forgets a photo name it knew (D93); older backups have no `photos` at all.
  row.photos = mergePhotosColumns(local?.photos, row.photos);
  let outcome: 'added' | 'updated';
  if (local) {
    const { id, ...fields } = row;
    tx.update(receipts).set(fields).where(eq(receipts.id, id)).run();
    tx.delete(items).where(eq(items.receiptId, id)).run();
    tx.delete(adjustments).where(eq(adjustments.receiptId, id)).run();
    outcome = 'updated';
  } else {
    tx.insert(receipts).values(row).run();
    outcome = 'added';
  }
  if (itemList.length) {
    tx.insert(items)
      .values(itemList.map((it) => ({ ...it, receiptId: row.id })))
      .run();
  }
  if (adjList.length) {
    tx.insert(adjustments)
      .values(adjList.map((a) => ({ ...a, receiptId: row.id })))
      .run();
  }
  return outcome;
}

/** Merges a parsed backup into the database in one transaction. */
export function mergeBackup(db: AppDatabase, backup: Backup): MergeResult {
  const result: MergeResult = { added: 0, updated: 0, unchanged: 0 };
  db.transaction((tx) => {
    for (const doc of backup.receipts) result[applyReceiptDoc(tx, doc)] += 1;
    for (const entry of backup.balance ?? [])
      applyBalanceEntry(tx as unknown as AppDatabase, entry);
    for (const alias of backup.storeAliases) {
      tx.insert(storeAliases).values(alias).onConflictDoNothing().run();
    }
    // Categories missing here are added (local list and order win), including any that the
    // backup's items use but its list doesn't have, so every item's category is in the list.
    const used = backup.receipts.flatMap((r) => [
      ...(r.category ? [r.category] : []),
      ...r.items.map((it) => it.category),
    ]);
    addMissingCategories(tx, [...(backup.categories ?? []), ...used]);
    // Imported receipts keep their old updatedAt, which is older than this phone's last push.
    // Re-send everything on the next sync (the server ignores copies it already has), D83.
    setSyncNumber(tx, 'push_mark', 0);
  });
  return result;
}
