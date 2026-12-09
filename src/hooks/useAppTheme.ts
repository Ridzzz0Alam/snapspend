/**
 * Device-local visual theme store (Revolut, Wise, Aurora). Persisted in expo-sqlite's kv-store
 * and subscribed with useSyncExternalStore so switching updates every screen immediately.
 */
import Storage from 'expo-sqlite/kv-store';
import { useSyncExternalStore } from 'react';

import { parseThemeId, type AppThemeId } from '@/lib/themes';

const THEME_KEY = 'app_theme';

let current: AppThemeId | null = null;
const listeners = new Set<() => void>();

export function getAppTheme(): AppThemeId {
  if (current !== null) return current;
  try {
    current = parseThemeId(Storage.getItemSync(THEME_KEY));
  } catch {
    current = parseThemeId(null);
  }
  return current;
}

export function setAppTheme(theme: AppThemeId): void {
  current = theme;
  try {
    Storage.setItemSync(THEME_KEY, theme);
  } catch {
    // Tests or environments without kv-store still update in-memory state.
  }
  for (const fn of listeners) fn();
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function useAppTheme(): AppThemeId {
  return useSyncExternalStore(subscribe, getAppTheme, getAppTheme);
}
