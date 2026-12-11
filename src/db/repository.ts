/**
 * Receipt repository. Thin data access only; totals, keys and formatting come from src/lib.
 * Every function takes the database as its first argument so tests can pass an in-memory one.
 */
import {
  and,
  asc,
  desc,
  eq,
  gte,
  inArray,
  isNotNull,
  isNull,
  lt,
  lte,
  sql,
  type SQL,
} from 'drizzle-orm';

import { FALLBACK_CATEGORY } from '@/lib/categories';
import { mergePhotosColumns, photoNamesFromPaths, photosColumn } from '@/lib/photoSync';
import { normalizedKey } from '@/lib/normalize';
import { matchesSearch } from '@/lib/search';
import { computedTotal } from '@/lib/totals';
import { currencyOf } from '@/lib/money';
import type { Adjustment, ItemUnit, ReceiptKind } from '@/lib/types';

import { newId as defaultNewId } from './ids';
import {
  adjustments,
  items,
  receipts,
  type AdjustmentRow,
  type ItemRow,
  type ReceiptRow,
} from './schema';
import type { AppDatabase } from './types';

// ---- Input / output shapes ----------------------------------------------------

export interface ItemInput {
  nameEn: string;
  nameOriginal?: string | null;
  sizeLabel?: string | null;
  quantity: number;
  unit: ItemUnit;
  unitPrice?: number | null;
  lineTotal: number;
  category?: string | null;
}

export interface ReceiptInput {
  kind: ReceiptKind;
  store: string;
  date: string;
  time?: string | null;
  printedTotal: number;
  cardLast4?: string | null;
  paymentMethod?: string | null;
  imagePaths?: string[] | null;
  rawGeminiJson?: string | null;
  note?: string | null;
  /** Receipt-level category (manual / total-only entries, D55). */
  category?: string | null;
  /** Transfers (D113): fee in Ft (included in `printedTotal`), and what the recipient got. */
  transferFee?: number | null;
  /** Hundredths of `receivedCurrency`. */
  receivedAmount?: number | null;
  receivedCurrency?: string | null;
  /** Passes (D113): ISO first and last valid day. */
  validFrom?: string | null;
  validUntil?: string | null;
  /** `HUF` (default), `EUR` or `USD` (D117); amounts are cents for EUR / USD. */
  currency?: string | null;
  items: ItemInput[];
  adjustments: Adjustment[];
}

/** A receipt with its items (in receipt order) and adjustments. Works directly with formatDailyLog. */
export interface StoredReceipt extends ReceiptRow {
  items: ItemRow[];
  adjustments: AdjustmentRow[];
}

export interface RepoDeps {
  newId?: () => string;
  now?: () => number;
  /** Use this id for the new receipt (e.g. its images were already saved under it). */
  receiptId?: string;
}

/** Rows that haven't been soft-deleted. Every read and total must include this. */
export const notDeleted = isNull(receipts.deletedAt);

/**
 * `updatedAt` for a change to an existing receipt: now, but always at least 1 ms newer than the
 * stored version, so an edit beats the version it was made from even when this phone's clock is
 * behind the phone that wrote that version (last write wins, D83).
 */
export function bumpedUpdatedAt(now: number): SQL {
  return sql`max(${now}, ${receipts.updatedAt} + 1)`;
}

// ---- Writes ---------------------------------------------------------------------

function itemRows(receiptId: string, input: ItemInput[], newId: () => string): ItemRow[] {
  return input.map((it, position) => ({
    id: newId(),
    receiptId,
    position,
    nameEn: it.nameEn,
    nameOriginal: it.nameOriginal ?? null,
    sizeLabel: it.sizeLabel ?? null,
    quantity: it.quantity,
    unit: it.unit,
    unitPrice: it.unitPrice ?? null,
    lineTotal: it.lineTotal,
    category: it.category || FALLBACK_CATEGORY,
    normalizedKey: normalizedKey(it.nameEn, it.sizeLabel),
  }));
}

function adjustmentRows(
  receiptId: string,
  input: Adjustment[],
  newId: () => string,
): AdjustmentRow[] {
  return input.map((a) => ({
    id: newId(),
    receiptId,
    type: a.type,
    label: a.label,
    amount: a.amount,
    appliesTo: a.appliesTo ?? null,
  }));
}

function receiptFields(input: ReceiptInput) {
  return {
    kind: input.kind,
    store: input.store,
    date: input.date,
    time: input.time ?? null,
    printedTotal: input.printedTotal,
    computedTotal: computedTotal(input.items, input.adjustments),
    cardLast4: input.cardLast4 ?? null,
    paymentMethod: input.paymentMethod ?? null,
    imagePaths: input.imagePaths ? JSON.stringify(input.imagePaths) : null,
    rawGeminiJson: input.rawGeminiJson ?? null,
    note: input.note ?? null,
    category: input.category ?? null,
    transferFee: input.transferFee ?? null,
    receivedAmount: input.receivedAmount ?? null,
    receivedCurrency: input.receivedCurrency ?? null,
    validFrom: input.validFrom ?? null,
    validUntil: input.validUntil ?? null,
    currency: currencyOf(input),
  };
}

function insertChildren(
  tx: Pick<AppDatabase, 'insert'>,
  receiptId: string,
  input: ReceiptInput,
  newId: () => string,
): void {
  const itemValues = itemRows(receiptId, input.items, newId);
  if (itemValues.length) tx.insert(items).values(itemValues).run();
  const adjValues = adjustmentRows(receiptId, input.adjustments, newId);
  if (adjValues.length) tx.insert(adjustments).values(adjValues).run();
}

/** Inserts a receipt with its items and adjustments in one transaction. Returns the new id. */
export function createReceiptWithItems(
  db: AppDatabase,
  input: ReceiptInput,
  { newId = defaultNewId, now = Date.now, receiptId }: RepoDeps = {},
): string {
  const id = receiptId ?? newId();
  const ts = now();
  db.transaction((tx) => {
    tx.insert(receipts)
      .values({
        id,
        ...receiptFields(input),
        photos: photosColumn(photoNamesFromPaths(input.imagePaths ?? [])),
        createdAt: ts,
        updatedAt: ts,
      })
      .run();
    insertChildren(tx, id, input, newId);
  });
  return id;
}

/**
 * Replaces a receipt's fields, items and adjustments (the Review / Detail screens edit everything at once).
 * Keeps `createdAt`. Returns false if the receipt doesn't exist or was deleted.
 */
export function updateReceipt(
  db: AppDatabase,
  id: string,
  input: ReceiptInput,
  { newId = defaultNewId, now = Date.now }: RepoDeps = {},
): boolean {
  return db.transaction((tx) => {
    const existing = tx
      .select({ id: receipts.id, updatedAt: receipts.updatedAt, photos: receipts.photos })
      .from(receipts)
      .where(and(eq(receipts.id, id), notDeleted))
      .get();
    if (!existing) return false;
    tx.update(receipts)
      .set({
        ...receiptFields(input),
        // Photo names are never dropped by an edit, even if this phone no longer has the files (D93).
        photos: mergePhotosColumns(
          existing.photos,
          photosColumn(photoNamesFromPaths(input.imagePaths ?? [])),
        ),
        // Always newer than the version being edited, even if this phone's clock is behind (D83).
        updatedAt: Math.max(now(), existing.updatedAt + 1),
      })
      .where(eq(receipts.id, id))
      .run();
    tx.delete(items).where(eq(items.receiptId, id)).run();
    tx.delete(adjustments).where(eq(adjustments.receiptId, id)).run();
    insertChildren(tx, id, input, newId);
    return true;
  });
}

/**
 * Soft-deletes a receipt (D44): sets `deletedAt` and `updatedAt`, keeps the row, items and adjustments
 * so the delete can sync to the other phone. Returns false if not found or already deleted.
 */
export function deleteReceipt(
  db: AppDatabase,
  id: string,
  { now = Date.now }: Pick<RepoDeps, 'now'> = {},
): boolean {
  const ts = now();
  const deleted = db
    .update(receipts)
    .set({ deletedAt: ts, updatedAt: bumpedUpdatedAt(ts) })
    .where(and(eq(receipts.id, id), notDeleted))
    .returning({ id: receipts.id })
    .all();
  return deleted.length > 0;
}

// ---- Reads ----------------------------------------------------------------------

/**
 * Which expenses a list includes (D113): transfers lower the balance but aren't spending, so the
 * spending screens (Home, Daily Log, Insights, exports) leave them out by default.
 */
export type TransferFilter = 'exclude' | 'only' | 'include';

function transferWhere(transfers: TransferFilter): SQL | undefined {
  if (transfers === 'only') return eq(receipts.kind, 'transfer');
  if (transfers === 'exclude') return sql`${receipts.kind} <> 'transfer'`;
  return undefined;
}

/**
 * Live receipts with `from <= date <= to` (ISO dates, inclusive), ordered by date, time, createdAt.
 * Transfers are left out unless `transfers` says otherwise (D113). Only HUF expenses unless
 * `currencies: 'all'` (D117), so totals, Insights and the balance never mix currencies.
 */
export function listByDateRange(
  db: AppDatabase,
  from: string,
  to: string,
  {
    transfers = 'exclude',
    currencies = 'huf',
  }: { transfers?: TransferFilter; currencies?: 'huf' | 'all' } = {},
): StoredReceipt[] {
  const inRange = and(
    gte(receipts.date, from),
    lte(receipts.date, to),
    notDeleted,
    transferWhere(transfers),
    currencies === 'huf' ? eq(receipts.currency, 'HUF') : undefined,
  );
  const rows = db
    .select()
    .from(receipts)
    .where(inRange)
    .orderBy(
      asc(receipts.date),
      sql`${receipts.time} IS NULL`,
      asc(receipts.time),
      asc(receipts.createdAt),
    )
    .all();
  if (rows.length === 0) return [];

  const idsInRange = db.select({ id: receipts.id }).from(receipts).where(inRange);
  const itemList = db
    .select()
    .from(items)
    .where(inArray(items.receiptId, idsInRange))
    .orderBy(asc(items.receiptId), asc(items.position))
    .all();
  const adjList = db
    .select()
    .from(adjustments)
    .where(inArray(adjustments.receiptId, idsInRange))
    .all();

  const byId = new Map<string, StoredReceipt>(
    rows.map((r) => [r.id, { ...r, items: [], adjustments: [] }]),
  );
  for (const it of itemList) byId.get(it.receiptId)?.items.push(it);
  for (const a of adjList) byId.get(a.receiptId)?.adjustments.push(a);
  return [...byId.values()];
}

/**
 * Live receipts with the same store (case/space-insensitive), date and printed total (D19).
 * The Review screen warns about these; it never blocks the save.
 */
export function findDuplicates(
  db: AppDatabase,
  probe: { store: string; date: string; printedTotal: number },
  { excludeId }: { excludeId?: string } = {},
): ReceiptRow[] {
  const store = probe.store.trim().replace(/\s+/g, ' ').toLowerCase();
  return db
    .select()
    .from(receipts)
    .where(
      and(
        notDeleted,
        eq(receipts.date, probe.date),
        eq(receipts.printedTotal, probe.printedTotal),
        sql`lower(trim(${receipts.store})) = ${store}`,
        excludeId ? sql`${receipts.id} <> ${excludeId}` : undefined,
      ),
    )
    .all();
}

export type ItemSortKey = 'date' | 'amount' | 'name' | 'store' | 'category';

export interface ItemFilters {
  from?: string;
  to?: string;
  stores?: string[];
  categories?: string[];
  /** Matches English and original names; case- and accent-insensitive. */
  search?: string;
  /** One product (price history). */
  normalizedKey?: string;
}

export interface ItemSort {
  by: ItemSortKey;
  dir?: 'asc' | 'desc';
}

/** An item joined with the receipt fields the tracker shows. */
export interface ItemListRow extends ItemRow {
  date: string;
  time: string | null;
  store: string;
}

/** Flat list of items across receipts for the Items tracker (SPEC §2.5). Default: newest first. */
export function listItems(
  db: AppDatabase,
  filters: ItemFilters = {},
  sort: ItemSort = { by: 'date', dir: 'desc' },
): ItemListRow[] {
  // HUF only (D117): the tracker's totals and price history never mix currencies.
  const where: SQL[] = [notDeleted, eq(receipts.currency, 'HUF')];
  if (filters.from) where.push(gte(receipts.date, filters.from));
  if (filters.to) where.push(lte(receipts.date, filters.to));
  if (filters.stores?.length) where.push(inArray(receipts.store, filters.stores));
  if (filters.categories?.length) where.push(inArray(items.category, filters.categories));
  if (filters.normalizedKey) where.push(eq(items.normalizedKey, filters.normalizedKey));

  const dir = sort.dir ?? (sort.by === 'date' || sort.by === 'amount' ? 'desc' : 'asc');
  const order = dir === 'asc' ? asc : desc;
  const primary: SQL[] = {
    date: [] as SQL[],
    amount: [order(items.lineTotal)],
    name: [order(sql`${items.nameEn} COLLATE NOCASE`)],
    store: [order(sql`${receipts.store} COLLATE NOCASE`)],
    category: [order(items.category)],
  }[sort.by];
  // Date order (also the tie-breaker): date, then time, then position on the receipt.
  const dateOrder = sort.by === 'date' ? order : desc;
  const tieBreak = [
    dateOrder(receipts.date),
    dateOrder(receipts.time),
    dateOrder(receipts.createdAt),
    asc(items.position),
  ];

  const rows = db
    .select({ item: items, date: receipts.date, time: receipts.time, store: receipts.store })
    .from(items)
    .innerJoin(receipts, eq(items.receiptId, receipts.id))
    .where(and(...where))
    .orderBy(...primary, ...tieBreak)
    .all()
    .map(({ item, date, time, store }) => ({ ...item, date, time, store }));

  const search = filters.search?.trim();
  return search ? rows.filter((r) => matchesSearch([r.nameEn, r.nameOriginal], search)) : rows;
}

/** Store names of live receipts, A–Z (case-insensitive), for the Items store filter. Transfer recipients aren't stores (D113). */
export function listStores(db: AppDatabase): string[] {
  return db
    .selectDistinct({ store: receipts.store })
    .from(receipts)
    .where(and(notDeleted, transferWhere('exclude')))
    .orderBy(sql`${receipts.store} COLLATE NOCASE`)
    .all()
    .map((r) => r.store);
}

/** One live receipt with its items (receipt order) and adjustments; null if missing or deleted. */
export function getReceipt(db: AppDatabase, id: string): StoredReceipt | null {
  const row = db
    .select()
    .from(receipts)
    .where(and(eq(receipts.id, id), notDeleted))
    .get();
  if (!row) return null;
  return {
    ...row,
    items: db
      .select()
      .from(items)
      .where(eq(items.receiptId, id))
      .orderBy(asc(items.position))
      .all(),
    adjustments: db.select().from(adjustments).where(eq(adjustments.receiptId, id)).all(),
  };
}

/** The newest live receipts (no items loaded), for Home: date, then time, then createdAt, descending. */
export function listRecent(db: AppDatabase, limit: number): ReceiptRow[] {
  return db
    .select()
    .from(receipts)
    .where(notDeleted)
    .orderBy(
      desc(receipts.date),
      sql`${receipts.time} IS NULL`,
      desc(receipts.time),
      desc(receipts.createdAt),
    )
    .limit(limit)
    .all();
}

// ---- Photo retention (D46, D74) ---------------------------------------------------

/**
 * Receipts dated before `cutoff` (ISO, exclusive) that still have photos, deleted ones included:
 * their photos are on this phone too. `imagePaths` is the stored JSON array.
 */
export function listReceiptsWithImagesBefore(
  db: AppDatabase,
  cutoff: string,
): { id: string; imagePaths: string }[] {
  return db
    .select({ id: receipts.id, imagePaths: receipts.imagePaths })
    .from(receipts)
    .where(and(lt(receipts.date, cutoff), isNotNull(receipts.imagePaths)))
    .all() as { id: string; imagePaths: string }[];
}

/**
 * Forgets the photos of these receipts. `updatedAt` is left alone: photos belong to this phone
 * and aren't synced, so removing them is not an edit the other phone should take.
 */
export function clearImagePaths(db: AppDatabase, ids: readonly string[]): void {
  if (ids.length === 0) return;
  db.update(receipts)
    .set({ imagePaths: null })
    .where(inArray(receipts.id, [...ids]))
    .run();
}
