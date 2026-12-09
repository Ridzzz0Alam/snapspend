/**
 * The notification box (D109), opened from the bell on Home. One card per thing to do, handled
 * right here (`NotificationCard`):
 * - a Google Wallet payment that may be counted twice: Merge (one button per saved expense when
 *   several match) or Keep both (D100);
 * - a Google Wallet payment waiting for its receipt: Scan receipt, No receipt, or Open (D94).
 * A card goes away as soon as it's handled.
 */
import { router } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';

import { NotificationCard } from '@/components/NotificationCard';
import { Text } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { useNotifications } from '@/hooks/useNotifications';
import { isoFromDate } from '@/lib/dates';
import { scanReceipt } from '@/media/scanner';

export default function NotificationsScreen() {
  const c = usePalette();
  const list = useNotifications();
  const today = isoFromDate(new Date());
  const [error, setError] = useState<string | null>(null);

  const open = (id: string) => router.push({ pathname: '/receipt/[id]', params: { id } });

  async function scan(id: string) {
    setError(null);
    try {
      // The scan joins the queue on Home and saves straight into this payment.
      if (await scanReceipt(id)) router.navigate('/');
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    }
  }

  return (
    <ScrollView style={{ backgroundColor: c.canvas }} contentContainerStyle={styles.container}>
      {error ? <Text style={{ color: c.error }}>{error}</Text> : null}

      {list.length === 0 && (
        <View style={styles.empty}>
          <View style={[styles.emptyIcon, { backgroundColor: c.primarySoft }]}>
            <SymbolView
              name={{ android: 'notifications', ios: 'bell', web: 'notifications' } as never}
              tintColor={c.primary}
              size={30}
            />
          </View>
          <Text style={[styles.emptyTitle, { color: c.text }]}>No notifications</Text>
          <Text style={[styles.emptyText, { color: c.muted }]}>
            Google Wallet payments that need a receipt show up here.
          </Text>
        </View>
      )}

      {list.map((n) => (
        <NotificationCard key={n.key} n={n} today={today} onOpen={open} onScan={scan} />
      ))}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 12, paddingBottom: 40 },
  empty: { alignItems: 'center', gap: 10, marginTop: 60, paddingHorizontal: 24 },
  emptyIcon: {
    width: 64,
    height: 64,
    borderRadius: 32,
    alignItems: 'center',
    justifyContent: 'center',
  },
  emptyTitle: { fontSize: 18, fontWeight: '700' },
  emptyText: { fontSize: 14, textAlign: 'center', lineHeight: 20 },
});
