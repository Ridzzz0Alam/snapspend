/**
 * SQLite schema (SPEC §4). Money columns are integer forints; quantities are REAL.
 * After changing this file run `npm run db:generate` to create a migration.
 */
import { index, integer, real, sqliteTable, text } from 'drizzle-orm/sqlite-core';

export const receipts = sqliteTable(
  'receipts',
  {
    id: text('id').primaryKey(),
    kind: text('kind', { enum: ['scanned', 'total_only', 'manual', 'transfer'] }).notNull(),
    store: text('store').notNull(),
    /** ISO `YYYY-MM-DD`. */
    date: text('date').notNull(),
    /** `HH:MM`. */
    time: text('time'),
    printedTotal: integer('printed_total').notNull(),
    computedTotal: integer('computed_total').notNull(),
    cardLast4: text('card_last4'),
    paymentMethod: text('payment_method'),
    /** JSON array of file URIs. */
    imagePaths: text('image_paths'),
    /**
     * JSON array of the receipt's photo names (`["page-1.jpg"]`), synced (D93). Unlike
     * `imagePaths` it survives photo retention, so the photos can still be fetched from the server.
     */
    photos: text('photos'),
    /**
     * Google Wallet payment this expense came from or was linked to (D78, D94): the notification
     * key, so each payment is saved once. Null for everything else.
     */
    walletKey: text('wallet_key'),
    /** The card descriptor Wallet showed ("TESCO 44081 O:NKISZOLG"). */
    walletDescriptor: text('wallet_descriptor'),
    /**
     * True when the owner said this Wallet payment has no receipt (D100): it stays an expense but
     * leaves "Needs receipt". Null / false for everything else.
     */
    walletNoReceipt: integer('wallet_no_receipt', { mode: 'boolean' }),
    rawGeminiJson: text('raw_gemini_json'),
    note: text('note'),
    /** Optional receipt-level category for manual / total-only entries (D55); items carry their own. */
    category: text('category'),
    /**
     * Transfers (D113): the fee in Ft. `printedTotal` is everything that left the account
     * (amount sent + fee), so the balance needs no special case.
     */
    transferFee: integer('transfer_fee'),
    /** Transfers (D113): what the recipient got, in hundredths of `receivedCurrency` (25,000.50 → 2500050). */
    receivedAmount: integer('received_amount'),
    /** Transfers (D113): currency code of `receivedAmount`, e.g. `BDT`, `EUR`. */
    receivedCurrency: text('received_currency'),
    /** Passes (D113): first and last valid day, ISO `YYYY-MM-DD`. Null for everything else. */
    validFrom: text('valid_from'),
    validUntil: text('valid_until'),
    /**
     * `HUF`, `EUR` or `USD` (D117): the currency the expense was paid in. Money columns of this
     * receipt and its items are whole forints for HUF, cents for EUR / USD; nothing is converted.
     */
    currency: text('currency', { enum: ['HUF', 'EUR', 'USD'] })
      .notNull()
      .default('HUF'),
    /** Epoch ms. */
    createdAt: integer('created_at').notNull(),
    updatedAt: integer('updated_at').notNull(),
    /** Epoch ms when soft-deleted (D44); null = live. Deleted rows are kept so the delete can sync. */
    deletedAt: integer('deleted_at'),
  },
  (t) => [index('receipts_date_idx').on(t.date)],
);

export const items = sqliteTable(
  'items',
  {
    id: text('id').primaryKey(),
    receiptId: text('receipt_id')
      .notNull()
      .references(() => receipts.id, { onDelete: 'cascade' }),
    position: integer('position').notNull(),
    nameEn: text('name_en').notNull(),
    nameOriginal: text('name_original'),
    sizeLabel: text('size_label'),
    quantity: real('quantity').notNull(),
    unit: text('unit', { enum: ['pcs', 'kg'] }).notNull(),
    unitPrice: integer('unit_price'),
    lineTotal: integer('line_total').notNull(),
    category: text('category').notNull(),
    normalizedKey: text('normalized_key').notNull(),
  },
  (t) => [
    index('items_receipt_id_idx').on(t.receiptId),
    index('items_normalized_key_idx').on(t.normalizedKey),
    index('items_category_idx').on(t.category),
  ],
);

export const adjustments = sqliteTable(
  'adjustments',
  {
    id: text('id').primaryKey(),
    receiptId: text('receipt_id')
      .notNull()
      .references(() => receipts.id, { onDelete: 'cascade' }),
    type: text('type', { enum: ['discount', 'charge', 'points'] }).notNull(),
    label: text('label').notNull(),
    /** Positive integer Ft; sign implied by `type`. */
    amount: integer('amount').notNull(),
    appliesTo: text('applies_to'),
  },
  (t) => [index('adjustments_receipt_id_idx').on(t.receiptId)],
);

export const storeAliases = sqliteTable('store_aliases', {
  raw: text('raw').primaryKey(),
  canonical: text('canonical').notNull(),
});

/** The user's category list (SPEC §2.8), in display order. Seeded with the SPEC §3 defaults (D73). */
export const categories = sqliteTable('categories', {
  name: text('name').primaryKey(),
  position: integer('position').notNull(),
});

/**
 * Small key/value table for sync bookkeeping (D83): the pull cursor, the last push time, and when
 * each list (categories, store aliases) last changed. Kept in SQLite (not kv-store) so the sync
 * code runs in the sql.js unit tests too.
 */
export const syncState = sqliteTable('sync_state', {
  key: text('key').primaryKey(),
  value: text('value').notNull(),
});

/** Photo keys (`<receiptId>/page-N.jpg`) this phone knows the server has (D93). */
export const photoUploads = sqliteTable('photo_uploads', {
  key: text('key').primaryKey(),
  /** Epoch ms. */
  at: integer('at').notNull(),
});

/**
 * Main balance (D105): "set" entries are the bank balance at a moment, "add" entries are money in
 * (salary, transfer, top-up). Amounts are integer forints. Soft-deleted like receipts so deletes
 * sync. The balance is computed (`src/lib/balance.ts`), never stored.
 */
export const balanceEntries = sqliteTable('balance_entries', {
  id: text('id').primaryKey(),
  kind: text('kind', { enum: ['set', 'add'] }).notNull(),
  amount: integer('amount').notNull(),
  note: text('note'),
  /** Epoch ms the entry applies from. */
  at: integer('at').notNull(),
  createdAt: integer('created_at').notNull(),
  updatedAt: integer('updated_at').notNull(),
  deletedAt: integer('deleted_at'),
});

export type BalanceEntryRow = typeof balanceEntries.$inferSelect;
export type ReceiptRow = typeof receipts.$inferSelect;
export type ItemRow = typeof items.$inferSelect;
export type AdjustmentRow = typeof adjustments.$inferSelect;
