/**
 * Sync protocol shared by the app and the Cloudflare Worker (D80, D81).
 *
 * The unit of sync is a **document** with an `updatedAt` (epoch ms). Last write wins: a document
 * replaces the stored one only if its `updatedAt` is strictly newer, the same rule as the backup
 * merge (D44, D72). Kinds:
 * - `receipt`: one receipt with its items and adjustments (the backup's receipt shape); `id` is
 *   the receipt id. Soft deletes travel as `deletedAt` inside the body.
 * - `categories`: the whole category list in order; `id` is always `all`.
 * - `aliases`: the whole store-name alias list; `id` is always `all`.
 * - `balance`: one balance entry (D105); `card`: one of the owner's cards (D134).
 *
 * Pure TypeScript with zod only, so the Worker can bundle it too.
 */
import { z } from 'zod';

const int = z.number().int();
const nullableText = z.string().nullable();

export const itemDocSchema = z.object({
  id: z.string().min(1),
  position: int,
  nameEn: z.string(),
  nameOriginal: nullableText,
  sizeLabel: nullableText,
  quantity: z.number(),
  unit: z.enum(['pcs', 'kg']),
  unitPrice: int.nullable(),
  lineTotal: int,
  category: z.string(),
  normalizedKey: z.string(),
});

export const adjustmentDocSchema = z.object({
  id: z.string().min(1),
  type: z.enum(['discount', 'charge', 'points']),
  label: z.string(),
  amount: int,
  appliesTo: nullableText,
});

export const receiptDocSchema = z.object({
  id: z.string().min(1),
  kind: z.enum(['scanned', 'total_only', 'manual', 'transfer']),
  store: z.string(),
  date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
  time: nullableText,
  printedTotal: int,
  computedTotal: int,
  cardLast4: nullableText,
  paymentMethod: nullableText,
  imagePaths: nullableText,
  /** Photo names JSON (D93); missing in backups and documents from before photo sync. */
  photos: nullableText.optional(),
  /** Google Wallet link (D94); missing in documents from before Wallet support. */
  walletKey: nullableText.optional(),
  walletDescriptor: nullableText.optional(),
  /** "No receipt" for a Wallet payment (D100); missing in older documents. */
  walletNoReceipt: z.boolean().nullable().optional(),
  rawGeminiJson: nullableText,
  note: nullableText,
  category: nullableText,
  /** Transfers and passes (D113); missing in older documents. */
  transferFee: int.nullable().optional(),
  receivedAmount: int.nullable().optional(),
  receivedCurrency: nullableText.optional(),
  validFrom: nullableText.optional(),
  validUntil: nullableText.optional(),
  /** `HUF`, `EUR` or `USD` (D117); missing in older documents, which are HUF. */
  currency: z.enum(['HUF', 'EUR', 'USD']).optional(),
  createdAt: int,
  updatedAt: int,
  deletedAt: int.nullable(),
  items: z.array(itemDocSchema),
  adjustments: z.array(adjustmentDocSchema),
});

export const aliasSchema = z.object({ raw: z.string(), canonical: z.string() });

/** A balance entry (D105): "set" = the card's balance at `at`, "add" = money in. Minor units. */
export const balanceDocSchema = z.object({
  id: z.string().min(1),
  /** 'default' = the card became the default card at `at` (D132). */
  kind: z.enum(['set', 'add', 'default']),
  amount: int,
  note: nullableText,
  at: int,
  createdAt: int,
  updatedAt: int,
  deletedAt: int.nullable(),
  /** The card this balance belongs to (D130). Missing = the main card, Erste, in forints. */
  card: z.string().min(1).optional(),
  /** The card's currency; `amount` is in cents for EUR and USD. */
  currency: z.enum(['HUF', 'EUR', 'USD']).optional(),
});

/** A card the owner added, or their changes to a built-in one, whose id is its name (D134). */
export const cardDocSchema = z.object({
  id: z.string().min(1),
  /** Null = the built-in card's own name, colours or numbers. */
  name: z.string().trim().min(1).nullable(),
  color: z.string().regex(/^#[0-9A-Fa-f]{6}$/).nullable(),
  /** Last 4 digits the card pays with: `1234,5678`. */
  numbers: z.string().regex(/^(\d{4}(,\d{4})*)?$/).nullable(),
  createdAt: int,
  updatedAt: int,
  /** When the owner removed the card; it can come back. */
  removedAt: int.nullable(),
  /** The colour `color` runs into, and the text colour (D136). Missing = one colour, automatic. */
  color2: z.string().regex(/^#[0-9A-Fa-f]{6}$/).optional(),
  ink: z.enum(['light', 'dark']).optional(),
});

export type BalanceDoc = z.infer<typeof balanceDocSchema>;

export type ReceiptDoc = z.infer<typeof receiptDocSchema>;
export type Alias = z.infer<typeof aliasSchema>;

/** The id used for the single list documents. */
export const LIST_DOC_ID = 'all';

const updatedAt = int.nonnegative();

export const syncDocSchema = z.discriminatedUnion('kind', [
  z.object({
    kind: z.literal('receipt'),
    id: z.string().min(1),
    updatedAt,
    body: receiptDocSchema,
  }),
  z.object({
    kind: z.literal('categories'),
    id: z.literal(LIST_DOC_ID),
    updatedAt,
    body: z.array(z.string().min(1)),
  }),
  z.object({
    kind: z.literal('aliases'),
    id: z.literal(LIST_DOC_ID),
    updatedAt,
    body: z.array(aliasSchema),
  }),
  z.object({
    kind: z.literal('balance'),
    id: z.string().min(1),
    updatedAt,
    body: balanceDocSchema,
  }),
  z.object({
    kind: z.literal('card'),
    id: z.string().min(1),
    updatedAt,
    body: cardDocSchema,
  }),
]);

export type SyncDoc = z.infer<typeof syncDocSchema>;
export type DocKind = SyncDoc['kind'];

/** Most documents a phone may push in one request. Bigger change sets go in several requests. */
export const MAX_PUSH = 200;
/** Most documents the server returns in one response; `more` says whether to pull again. */
export const MAX_PULL = 200;

export const syncRequestSchema = z
  .object({
    /** The last server sequence number this phone has seen (0 = never synced). */
    cursor: int.nonnegative(),
    docs: z.array(syncDocSchema).max(MAX_PUSH),
  })
  .superRefine((req, ctx) => {
    req.docs.forEach((d, i) => {
      if (
        (d.kind === 'receipt' || d.kind === 'balance' || d.kind === 'card') &&
        (d.body.id !== d.id || d.body.updatedAt !== d.updatedAt)
      ) {
        ctx.addIssue({
          code: 'custom',
          path: ['docs', i],
          message: `${d.kind} id/updatedAt must match its body`,
        });
      }
    });
  });

export type SyncRequest = z.infer<typeof syncRequestSchema>;

export interface SyncResponse {
  /** Pushed documents that replaced or created the server copy. */
  accepted: number;
  /** Pushed documents ignored because the server already had a same-or-newer copy. */
  stale: number;
  /** Documents changed on the server after the request's cursor, oldest first. */
  docs: SyncDoc[];
  /** Pass this as `cursor` next time. */
  cursor: number;
  /** True when more documents are waiting; pull again right away. */
  more: boolean;
}

export const syncResponseSchema: z.ZodType<SyncResponse> = z.object({
  accepted: int.nonnegative(),
  stale: int.nonnegative(),
  docs: z.array(syncDocSchema),
  cursor: int.nonnegative(),
  more: z.boolean(),
});

/** Last write wins: true when `incoming` should replace `existing` (strictly newer only). */
export function shouldReplace(
  existingUpdatedAt: number | undefined,
  incomingUpdatedAt: number,
): boolean {
  return existingUpdatedAt === undefined || incomingUpdatedAt > existingUpdatedAt;
}
