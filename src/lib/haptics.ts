/**
 * Lightweight tactile feedback (Android VIBRATE permission is already present).
 * Safe no-op on web or in Jest.
 */
import { Platform, Vibration } from 'react-native';

/** Subtle light tap for theme switches, month swipes, and key buttons. */
export function hapticTap(): void {
  if (Platform.OS !== 'android') return;
  try {
    Vibration.vibrate(10);
  } catch {
    // ignore
  }
}

/** Short crisp confirmation pulse for saves, copies, and sync success. */
export function hapticSuccess(): void {
  if (Platform.OS !== 'android') return;
  try {
    Vibration.vibrate(14);
  } catch {
    // ignore
  }
}
