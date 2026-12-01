/**
 * Daily total notification (D98). The native module exists only in Android builds; everywhere
 * else (Jest, iOS) these calls are harmless no-ops.
 */
import { requireOptionalNativeModule } from 'expo';

export interface DailyTotalSettings {
  enabled: boolean;
  hour: number;
  minute: number;
  /** Epoch ms of the next notification, 0 when off. */
  nextAt: number;
}

interface DailyTotalNative {
  getSettings(): DailyTotalSettings;
  setSettings(enabled: boolean, hour: number, minute: number): DailyTotalSettings;
  ensureScheduled(): DailyTotalSettings;
  showNow(): { count: number; total: number };
  notificationsAllowed(): boolean;
  exactAlarmsAllowed(): boolean;
  openNotificationSettings(): void;
}

const native = requireOptionalNativeModule<DailyTotalNative>('DailyTotal');

export const dailyTotalAvailable = native != null;

const OFF: DailyTotalSettings = { enabled: false, hour: 23, minute: 30, nextAt: 0 };

export function getDailyTotalSettings(): DailyTotalSettings {
  try {
    return native?.getSettings() ?? OFF;
  } catch {
    return OFF;
  }
}

export function setDailyTotalSettings(
  enabled: boolean,
  hour: number,
  minute: number,
): DailyTotalSettings {
  return native?.setSettings(enabled, hour, minute) ?? OFF;
}

export function ensureDailyTotalScheduled(): void {
  try {
    native?.ensureScheduled();
  } catch {
    // best effort
  }
}

export function showDailyTotalNow(): { count: number; total: number } | null {
  return native?.showNow() ?? null;
}

export function notificationsAllowed(): boolean {
  try {
    return native?.notificationsAllowed() ?? false;
  } catch {
    return false;
  }
}

export function exactAlarmsAllowed(): boolean {
  try {
    return native?.exactAlarmsAllowed() ?? false;
  } catch {
    return false;
  }
}

export function openNotificationSettings(): void {
  native?.openNotificationSettings();
}
