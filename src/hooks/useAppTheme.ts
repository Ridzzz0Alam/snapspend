/**
 * Device-local appearance store: visual theme (Revolut, Wise, Aurora) and color mode
 * (System, Light, Dark). Persisted in expo-sqlite's kv-store and subscribed with
 * useSyncExternalStore so switching updates every screen immediately.
 */
import Storage from 'expo-sqlite/kv-store';
import { useSyncExternalStore } from 'react';

import { parseColorMode, parseThemeId, type AppThemeId, type ColorMode } from '@/lib/themes';

const THEME_KEY = 'app_theme';
const MODE_KEY = 'app_color_mode';

let currentTheme: AppThemeId | null = null;
let currentMode: ColorMode | null = null;
const themeListeners = new Set<() => void>();
const modeListeners = new Set<() => void>();

export function getAppTheme(): AppThemeId {
  if (currentTheme !== null) return currentTheme;
  try {
    currentTheme = parseThemeId(Storage.getItemSync(THEME_KEY));
  } catch {
    currentTheme = parseThemeId(null);
  }
  return currentTheme;
}

export function setAppTheme(theme: AppThemeId): void {
  currentTheme = theme;
  try {
    Storage.setItemSync(THEME_KEY, theme);
  } catch {
    // Tests or environments without kv-store still update in-memory state.
  }
  for (const fn of themeListeners) fn();
}

function subscribeTheme(listener: () => void): () => void {
  themeListeners.add(listener);
  return () => themeListeners.delete(listener);
}

export function useAppTheme(): AppThemeId {
  return useSyncExternalStore(subscribeTheme, getAppTheme, getAppTheme);
}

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
