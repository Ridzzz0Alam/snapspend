/**
 * Daily total notification (D98), app side: keep the native alarm set, and on Android 13+ ask once
 * for permission to post notifications (the feature is on by default).
 */
import Storage from 'expo-sqlite/kv-store';
import { PermissionsAndroid, Platform } from 'react-native';

import {
  dailyTotalAvailable,
  ensureDailyTotalScheduled,
  getDailyTotalSettings,
} from '../../modules/daily-total/src';

const ASKED_KEY = 'daily_total_permission_asked';

/** Android 13+ needs the runtime permission; older versions allow notifications by default. */
export async function requestNotificationPermission(): Promise<boolean> {
  if (Platform.OS !== 'android' || Platform.Version < 33) return true;
  const result = await PermissionsAndroid.request(
    PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS,
  );
  return result === PermissionsAndroid.RESULTS.GRANTED;
}

/** Once per launch. Never throws. */
export function startDailyTotal(): void {
  if (!dailyTotalAvailable) return;
  ensureDailyTotalScheduled();
  try {
    if (!getDailyTotalSettings().enabled || Storage.getItemSync(ASKED_KEY)) return;
    Storage.setItemSync(ASKED_KEY, '1');
    requestNotificationPermission().catch(() => undefined);
  } catch {
    // best effort
  }
}
