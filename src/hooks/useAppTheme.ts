/**
 * Device-local colour mode (System, Light, Dark). Persisted in expo-sqlite's kv-store and
 * subscribed with useSyncExternalStore so switching updates every screen immediately.
 * There is one look (the Monex kit, D115); the old theme choice (Revolut, Wise, Aurora) is gone.
 */
import Storage from 'expo-sqlite/kv-store';
import { useSyncExternalStore } from 'react';

import { parseColorMode, type ColorMode } from '@/lib/themes';

const MODE_KEY = 'app_color_mode';

let currentMode: ColorMode | null = null;
const modeListeners = new Set<() => void>();

export function getColorMode(): ColorMode {
  if (currentMode !== null) return currentMode;
  try {
    currentMode = parseColorMode(Storage.getItemSync(MODE_KEY));
  } catch {
    currentMode = parseColorMode(null);
  }
  return currentMode;
}

export function setColorMode(mode: ColorMode): void {
  currentMode = mode;
  try {
    Storage.setItemSync(MODE_KEY, mode);
  } catch {
    // Tests or environments without kv-store still update in-memory state.
  }
  for (const fn of modeListeners) fn();
}

function subscribeMode(listener: () => void): () => void {
  modeListeners.add(listener);
  return () => modeListeners.delete(listener);
}

export function useColorMode(): ColorMode {
  return useSyncExternalStore(subscribeMode, getColorMode, getColorMode);
}
