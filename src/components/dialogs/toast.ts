/**
 * Short confirmation messages (D110): a small pill near the bottom that goes away by itself,
 * for "it worked" moments that need no answer. One at a time; a new one replaces the last.
 */
import { useSyncExternalStore } from 'react';

export interface Toast {
  id: number;
  text: string;
}

const SHOW_MS = 2500;
let current: Toast | null = null;
let nextId = 1;
let timer: ReturnType<typeof setTimeout> | null = null;
const listeners = new Set<() => void>();

function set(next: Toast | null) {
  current = next;
  listeners.forEach((l) => l());
}

export function showToast(text: string): void {
  const toast = { id: nextId++, text };
  set(toast);
  if (timer) clearTimeout(timer);
  timer = setTimeout(() => {
    if (current?.id === toast.id) set(null);
  }, SHOW_MS);
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
}

export function useToast(): Toast | null {
  return useSyncExternalStore(subscribe, () => current);
}
