/**
 * Lightweight floating pill toast (Revolut/Wise style) for instant confirmations
 * like "Copied day log", "Synced", or "Switched to Wise". Mounted once in app/_layout.tsx.
 */
import { SymbolView } from 'expo-symbols';
import { useSyncExternalStore } from 'react';
import { StyleSheet, View } from 'react-native';
import Animated, { FadeInDown, FadeOutDown } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { hapticSuccess } from '@/lib/haptics';

import { Text } from './Themed';
import { usePalette } from './ui';

export type ToastTone = 'default' | 'ok' | 'warn';

interface ToastItem {
  id: number;
  message: string;
  tone: ToastTone;
}

let current: ToastItem | null = null;
let seq = 0;
let timer: ReturnType<typeof setTimeout> | null = null;
const listeners = new Set<() => void>();

function notify() {
  for (const fn of listeners) fn();
}

export function showToast(message: string, tone: ToastTone = 'default', durationMs = 2200): void {
  if (tone === 'ok') hapticSuccess();
  if (timer) clearTimeout(timer);
  const id = ++seq;
  current = { id, message, tone };
  notify();
  timer = setTimeout(() => {
    if (current?.id === id) {
      current = null;
      notify();
    }
  }, durationMs);
}

function subscribe(fn: () => void) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

function snapshot() {
  return current;
}

export function ToastHost() {
  const toast = useSyncExternalStore(subscribe, snapshot, snapshot);
  const c = usePalette();
  const insets = useSafeAreaInsets();

  if (!toast) return null;

  const icon =
    toast.tone === 'ok' ? 'check_circle' : toast.tone === 'warn' ? 'error_outline' : 'info';
  const iconColor = toast.tone === 'ok' ? c.ok : toast.tone === 'warn' ? c.warn : c.onPrimary;

  return (
    <View pointerEvents="none" style={[styles.wrap, { bottom: Math.max(insets.bottom, 12) + 68 }]}>
      <Animated.View
        key={toast.id}
        entering={FadeInDown.duration(180)}
        exiting={FadeOutDown.duration(160)}
        style={[
          styles.pill,
          {
            backgroundColor: c.dark ? '#232734' : '#111827',
          },
        ]}
      >
        <SymbolView
          name={{ android: icon, ios: icon, web: icon } as never}
          tintColor={iconColor}
          size={17}
        />
        <Text style={styles.text} numberOfLines={2}>
          {toast.message}
        </Text>
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {
    position: 'absolute',
    left: 16,
    right: 16,
    alignItems: 'center',
    zIndex: 999,
  },
  pill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    paddingHorizontal: 16,
    paddingVertical: 10,
    borderRadius: 999,
    maxWidth: '92%',
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.22,
    shadowRadius: 10,
    elevation: 6,
  },
  text: { color: '#FFFFFF', fontSize: 13, fontWeight: '600', flexShrink: 1 },
});
