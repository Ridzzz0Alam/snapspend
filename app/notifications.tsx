/**
 * The notification box (D109), opened from the bell on Home. One block per thing to do, handled
 * right here:
 * - a Google Wallet payment that may be counted twice: Merge (one button per saved expense when
 *   several match) or Keep both (D100);
 * - a Google Wallet payment waiting for its receipt: Scan receipt, No receipt, or Open (D94).
 * A block goes away as soon as it's handled.
 */
import { router } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useState } from 'react';
import { Pressable, ScrollView, StyleSheet, View } from 'react-native';

import { showToast } from '@/components/dialogs';
import { Text } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { mergeWalletIntoReceipt, setWalletNoReceipt } from '@/db/wallet';
import { useNotifications } from '@/hooks/useNotifications';
import { isoFromDate } from '@/lib/dates';
import { whenLabel } from '@/lib/notifications';
import { formatFt } from '@/lib/money';
import type { MatchableExpense } from '@/lib/wallet';
import { scanReceipt } from '@/media/scanner';
import { rememberKeepBoth } from '@/wallet/walletReview';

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

  const describe = (e: MatchableExpense) =>
    `${e.store}, ${whenLabel(e.date, e.time, today)}, ${formatFt(e.total)}`;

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

      {list.map((n) => {
        const w = n.wallet;
        const warn = n.kind === 'duplicate';
        return (
          <View key={n.key} style={[styles.card, cardSurface(c)]}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`${w.store}, ${formatFt(w.total)}, ${whenLabel(w.date, w.time, today)}. Open`}
              onPress={() => open(w.id)}
              style={({ pressed }) => [styles.head, pressed && styles.pressed]}
            >
              <View style={[styles.icon, { backgroundColor: warn ? c.warnBg : c.primarySoft }]}>
                <SymbolView
                  name={
                    {
                      android: warn ? 'warning' : 'wallet',
                      ios: warn ? 'exclamationmark.triangle' : 'wallet.pass',
                      web: warn ? 'warning' : 'wallet',
                    } as never
                  }
                  tintColor={warn ? c.warn : c.primary}
                  size={20}
                />
              </View>
              <View style={styles.headText}>
                <Text style={[styles.store, { color: c.text }]} numberOfLines={1}>
                  {w.store}
                </Text>
                <Text style={[styles.when, { color: c.muted }]}>
                  {whenLabel(w.date, w.time, today)}
                </Text>
              </View>
              <Text style={[styles.amount, { color: c.text }]}>{formatFt(w.total)}</Text>
            </Pressable>

            <Text style={[styles.message, { color: c.text }]}>
              {n.kind === 'duplicate'
                ? n.receipts.length === 1
                  ? `This Google Wallet payment looks like an expense you already saved.\n${describe(n.receipts[0]!)}\nMerge them so it's counted once?`
                  : `This Google Wallet payment has the same amount as ${n.receipts.length} saved expenses. Merge it with one of them?`
                : 'Google Wallet payment, waiting for its receipt.'}
            </Text>

            {n.kind === 'duplicate' ? (
              <View style={styles.buttons}>
                {n.receipts.length === 1 ? (
                  <Button
                    label="Merge"
                    style={styles.button}
                    onPress={() => mergeWalletIntoReceipt(db, w.id, n.receipts[0]!.id)}
                  />
                ) : (
                  n.receipts
                    .slice(0, 3)
                    .map((r) => (
                      <Button
                        key={r.id}
                        label={`Merge with ${describe(r)}`}
                        style={styles.wide}
                        onPress={() => mergeWalletIntoReceipt(db, w.id, r.id)}
                      />
                    ))
                )}
                <Button
                  label="Keep both"
                  kind="secondary"
                  style={styles.button}
                  onPress={() => {
                    rememberKeepBoth(n);
                  }}
                />
                <Button
                  label="Open"
                  kind="secondary"
                  style={styles.button}
                  onPress={() => open(w.id)}
                />
              </View>
            ) : (
              <View style={styles.buttons}>
                <Button label="Scan receipt" style={styles.button} onPress={() => scan(w.id)} />
                <Button
                  label="No receipt"
                  kind="secondary"
                  style={styles.button}
                  accessibilityLabel="No receipt for this payment"
                  onPress={() => {
                    setWalletNoReceipt(db, w.id, true);
                    showToast('Saved, no receipt for this payment');
                  }}
                />
                <Button
                  label="Open"
                  kind="secondary"
                  style={styles.button}
                  onPress={() => open(w.id)}
                />
              </View>
            )}
          </View>
        );
      })}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 12, paddingBottom: 40 },
  card: { borderRadius: 20, padding: 14, gap: 12 },
  head: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 44 },
  pressed: { opacity: 0.7 },
  icon: { width: 38, height: 38, borderRadius: 19, alignItems: 'center', justifyContent: 'center' },
  headText: { flex: 1, gap: 2 },
  store: { fontSize: 16, fontWeight: '700' },
  when: { fontSize: 13 },
  amount: { fontSize: 16, fontWeight: '700' },
  message: { fontSize: 14, lineHeight: 20 },
  buttons: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  button: { flexGrow: 1, paddingHorizontal: 14 },
  wide: { width: '100%', paddingHorizontal: 14 },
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
