/**
 * The notification popup (D111): notifications this phone hasn't shown yet pop up once, all in
 * one scrollable popup, each card with its own buttons (`NotificationCard`), and **Skip all** at
 * the bottom. Skipped, opened or scanned ones stay in the bell and don't pop up again; handled
 * ones (Merge, Keep both, No receipt) simply leave the list. Appears when the app opens or comes
 * back, and when a payment arrives while it's open, but only on the main tabs, never over the
 * scanner, a review, a form or another popup. Mounted once in `app/_layout.tsx`.
 */
import { router, usePathname } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useEffect, useState } from 'react';
import { AppState, Modal, ScrollView, StyleSheet, useWindowDimensions, View } from 'react-native';
import Animated, { FadeIn, ZoomIn } from 'react-native-reanimated';

import { useDialogRequest } from '@/components/dialogs';
import { NotificationCard } from '@/components/NotificationCard';
import { Text } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { useNotifications } from '@/hooks/useNotifications';
import { isoFromDate } from '@/lib/dates';
import { notShownYet, popupAllowedOn } from '@/lib/notifications';
import { scanReceipt } from '@/media/scanner';
import { markShown, useShownNotifications } from '@/notifications/shown';

export function NotificationPopup() {
  const c = usePalette();
  const list = useNotifications();
  const shown = useShownNotifications();
  const pathname = usePathname();
  const dialog = useDialogRequest();
  const { height } = useWindowDimensions();
  const [active, setActive] = useState(AppState.currentState === 'active');
  // While the scanner is open (it's a separate screen on top), the popup waits.
  const [scanning, setScanning] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const sub = AppState.addEventListener('change', (s) => setActive(s === 'active'));
    return () => sub.remove();
  }, []);

  const pending = notShownYet(list, shown);
  const visible = pending.length > 0 && active && !scanning && !dialog && popupAllowedOn(pathname);
  if (!visible) return null;

  const today = isoFromDate(new Date());
  const skipAll = () => markShown(pending.map((n) => n.key));

  function open(key: string, id: string) {
    markShown([key]);
    router.push({ pathname: '/receipt/[id]', params: { id } });
  }

  async function scan(key: string, id: string) {
    setError(null);
    markShown([key]);
    setScanning(true);
    try {
      // The scan joins the queue on Home and saves straight into this payment.
      if (await scanReceipt(id)) router.navigate('/');
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setScanning(false);
    }
  }

  const count = pending.length;
  return (
    <Modal visible transparent animationType="none" statusBarTranslucent onRequestClose={skipAll}>
      <Animated.View entering={FadeIn.duration(150)} style={styles.backdrop}>
        <Animated.View
          entering={ZoomIn.duration(170)}
          style={[styles.sheet, { backgroundColor: c.canvas, maxHeight: height * 0.82 }]}
        >
          <View style={styles.header}>
            <View style={[styles.bell, { backgroundColor: c.primarySoft }]}>
              <SymbolView
                name={{ android: 'notifications', ios: 'bell', web: 'notifications' } as never}
                tintColor={c.primary}
                size={22}
              />
            </View>
            <View style={styles.headerText}>
              <Text style={[styles.title, { color: c.text }]} accessibilityRole="header">
                {count === 1 ? 'New notification' : `${count} new notifications`}
              </Text>
              <Text style={[styles.subtitle, { color: c.muted }]}>
                Anything you skip stays in the bell on Home.
              </Text>
            </View>
          </View>
          {error ? <Text style={{ color: c.error }}>{error}</Text> : null}

          <ScrollView style={styles.list} contentContainerStyle={styles.listContent}>
            {pending.map((n) => (
              <NotificationCard
                key={n.key}
                n={n}
                today={today}
                onOpen={(id) => open(n.key, id)}
                onScan={(id) => void scan(n.key, id)}
              />
            ))}
          </ScrollView>

          <Button
            label="Skip all"
            kind="secondary"
            accessibilityLabel="Skip all, they stay in the bell"
            onPress={skipAll}
          />
        </Animated.View>
      </Animated.View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.55)',
    justifyContent: 'center',
    padding: 16,
  },
  sheet: { borderRadius: 26, padding: 16, gap: 12 },
  header: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  bell: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  headerText: { flex: 1, gap: 2 },
  title: { fontSize: 19, fontWeight: '700' },
  subtitle: { fontSize: 13 },
  list: { flexGrow: 0 },
  listContent: { gap: 10 },
});
