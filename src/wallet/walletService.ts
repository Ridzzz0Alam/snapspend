/**
 * Google Wallet payments on the phone (D78, D94): moves queued notifications from the native
 * listener (`modules/wallet-listener`) into the database. Runs at start, when the app comes to
 * the front, and every 30 seconds while it's open. A line leaves the queue only after it has been
 * handled (saved, linked, or recognised as a duplicate / refund / unreadable).
 */
import { AppState } from 'react-native';

import { db } from '@/db/client';
import { importWalletQueue, type WalletImportOutcome } from '@/db/wallet';

import {
  dropWalletQueue,
  readWalletQueue,
  walletListenerAvailable,
} from '../../modules/wallet-listener/src';

const PERIOD_MS = 30_000;

/** Imports what's queued now. Never throws. */
export function importWalletNow(): WalletImportOutcome[] {
  if (!walletListenerAvailable) return [];
  try {
    const lines = readWalletQueue();
    if (!lines.length) return [];
    const out = importWalletQueue(db, lines);
    dropWalletQueue(lines.length);
    return out;
  } catch {
    // Leave the queue as it is; the next run tries again.
    return [];
  }
}

let started = false;
export function startWalletImport(): void {
  if (started || !walletListenerAvailable) return;
  started = true;
  importWalletNow();
  let timer: ReturnType<typeof setInterval> | null = setInterval(importWalletNow, PERIOD_MS);
  AppState.addEventListener('change', (s) => {
    if (s === 'active') {
      importWalletNow();
      if (!timer) timer = setInterval(importWalletNow, PERIOD_MS);
    } else if (timer) {
      clearInterval(timer);
      timer = null;
    }
  });
}
