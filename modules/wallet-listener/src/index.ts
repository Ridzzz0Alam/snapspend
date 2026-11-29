/**
 * Google Wallet notification queue (D78, D94). The native module exists only in Android builds;
 * everywhere else (Jest, iOS) these calls are harmless no-ops.
 */
import { requireOptionalNativeModule } from 'expo';

interface WalletListenerNative {
  hasAccess(): boolean;
  openAccessSettings(): void;
  openAppInfo(): void;
  readQueue(): string[];
  dropQueue(count: number): void;
}

const native = requireOptionalNativeModule<WalletListenerNative>('WalletListener');

export const walletListenerAvailable = native != null;

export function hasNotificationAccess(): boolean {
  try {
    return native?.hasAccess() ?? false;
  } catch {
    return false;
  }
}

export function openNotificationAccessSettings(): void {
  native?.openAccessSettings();
}

export function openAppInfo(): void {
  native?.openAppInfo();
}

export function readWalletQueue(): string[] {
  try {
    return native?.readQueue() ?? [];
  } catch {
    return [];
  }
}

export function dropWalletQueue(count: number): void {
  if (count > 0) native?.dropQueue(count);
}
