/**
 * Google Wallet payments on the phone (D78, D94): moves queued notifications from the native
 * listener (`modules/wallet-listener`) into the database. Runs at start, when the app comes to
 * the front, and every 30 seconds while it's open. A payment waits 3 minutes in the queue first
 * (D108), so a receipt scanned right after paying is saved before it and gets linked to it. A
 * line leaves the queue only after it has been handled (saved, linked, or recognised as a
 * duplicate / refund / unreadable).
 */
import { AppState } from 'react-native';

import { db } from '@/db/client';
import { importWalletQueue, type WalletImportOutcome } from '@/db/wallet';
import { readyWalletLines } from '@/lib/wallet';

import {
  dropWalletQueue,
  readWalletQueue,
  walletListenerAvailable,
} from '../../modules/wallet-listener/src';

const PERIOD_MS = 30_000;

/**
 * Imports the queued payments that have waited long enough (D108); `all` skips the wait, for
 * "Check for payments now". Never throws.
 */
export function importWalletNow({ all = false }: { all?: boolean } = {}): WalletImportOutcome[] {
  if (!walletListenerAvailable) return [];
  try {
    const queued = readWalletQueue();
    const lines = all ? queued : queued.slice(0, readyWalletLines(queued, Date.now()));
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
  const tick = () => importWalletNow();
  let timer: ReturnType<typeof setInterval> | null = setInterval(tick, PERIOD_MS);
  AppState.addEventListener('change', (s) => {
    if (s === 'active') {
      importWalletNow();
      if (!timer) timer = setInterval(tick, PERIOD_MS);
    } else if (timer) {
      clearInterval(timer);
      timer = null;
    }
  });
}
