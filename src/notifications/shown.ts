/**
 * Which in-app notifications this phone has already popped up (D111). Kept in the kv-store, per
 * phone, so each phone pops a notification up once; after that it lives only in the bell.
 */
import Storage from 'expo-sqlite/kv-store';
import { useSyncExternalStore } from 'react';

import { rememberShown } from '@/lib/notifications';

const KEY = 'notifications_shown';

function read(): string[] {
  try {
    const raw = Storage.getItemSync(KEY);
    const list = raw ? (JSON.parse(raw) as unknown) : [];
    return Array.isArray(list) ? list.filter((x): x is string => typeof x === 'string') : [];
  } catch {
    return [];
  }
}

let cache: ReadonlySet<string> | null = null;
const listeners = new Set<() => void>();

function snapshot(): ReadonlySet<string> {
  if (!cache) cache = new Set(read());
  return cache;
}

export function markShown(keys: readonly string[]): void {
  if (!keys.length) return;
  const next = rememberShown([...snapshot()], keys);
  try {
    Storage.setItemSync(KEY, JSON.stringify(next));
  } catch {
    // best effort: worst case it pops up once more
  }
  cache = new Set(next);
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
}

export function useShownNotifications(): ReadonlySet<string> {
  return useSyncExternalStore(subscribe, snapshot);
}
