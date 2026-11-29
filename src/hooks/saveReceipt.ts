/**
 * Saves a reviewed receipt (Phase 4): copy the compressed pages into app storage under the new
 * receipt id, then insert the receipt, items and adjustments in one transaction. If the insert
 * fails, the copied images are removed again, so nothing is left half-saved.
 */
import { db } from '@/db/client';
import { newId } from '@/db/ids';
import { createReceiptWithItems } from '@/db/repository';
import { attachReceiptToWallet } from '@/db/wallet';
import type { DraftInput } from '@/lib/reviewDraft';
import type { CompressedPage } from '@/lib/scanQueue';
import { deleteReceiptImages, deleteTempFiles, saveReceiptImages } from '@/media/receiptImages';

export type SaveResult = { ok: true; id: string } | { ok: false; message: string };

export function saveReceipt(input: DraftInput, pages: readonly CompressedPage[] = []): SaveResult {
  const id = newId();
  try {
    const imagePaths = pages.length ? saveReceiptImages(id, pages) : null;
    createReceiptWithItems(db, { ...input, imagePaths }, { receiptId: id });
    return { ok: true, id };
  } catch (e) {
    deleteReceiptImages(id);
    return {
      ok: false,
      message: `Could not save the receipt. Nothing was saved.${
        e instanceof Error ? `\n(${e.message})` : ''
      }`,
    };
  }
}

/**
 * Attaches a reviewed receipt to a Google Wallet expense (D78, D94): its pages are stored under the
 * Wallet expense's id, which then takes the receipt's store, items and photos and keeps the
 * payment time. Nothing changes if it fails.
 */
export function attachReceipt(
  walletId: string,
  input: DraftInput,
  pages: readonly CompressedPage[] = [],
): SaveResult {
  let imagePaths: string[] | null = null;
  try {
    imagePaths = pages.length ? saveReceiptImages(walletId, pages) : null;
    if (!attachReceiptToWallet(db, walletId, { ...input, imagePaths })) {
      if (imagePaths) deleteTempFiles(imagePaths);
      return { ok: false, message: 'That Google Wallet payment was deleted meanwhile.' };
    }
    return { ok: true, id: walletId };
  } catch (e) {
    if (imagePaths) deleteTempFiles(imagePaths);
    return {
      ok: false,
      message: `Could not attach the receipt. Nothing was changed.${
        e instanceof Error ? `\n(${e.message})` : ''
      }`,
    };
  }
}
