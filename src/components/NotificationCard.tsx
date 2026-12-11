/**
 * One in-app notification (D109) as a card with its buttons, used by the notification box
 * (`app/notifications.tsx`) and the popup on opening the app (D111). Merge, Keep both and
 * No receipt are done here; opening and scanning are left to the caller (the popup marks the
 * notification as shown first).
 */
import { SymbolView } from 'expo-symbols';
import { Pressable, StyleSheet, View, type StyleProp, type ViewStyle } from 'react-native';

import { showToast } from '@/components/Toast';
import { Text } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { mergeWalletIntoReceipt, setWalletNoReceipt, type WalletExpense } from '@/db/wallet';
import { formatFt } from '@/lib/money';
import { whenLabel, type AppNotification } from '@/lib/notifications';
import type { MatchableExpense } from '@/lib/wallet';
import { rememberKeepBoth } from '@/wallet/walletReview';

export type WalletNotification = AppNotification<WalletExpense, MatchableExpense>;

export function NotificationCard({
  n,
  today,
  onOpen,
  onScan,
  style,
}: {
  n: WalletNotification;
  /** ISO date of today, for "Today at 13:02". */
  today: string;
  onOpen: (id: string) => void;
  onScan: (id: string) => void;
  style?: StyleProp<ViewStyle>;
}) {
  const c = usePalette();
  const w = n.wallet;
  const warn = n.kind === 'duplicate';
  const describe = (e: MatchableExpense) =>
    `${e.store}, ${whenLabel(e.date, e.time, today)}, ${formatFt(e.total)}`;

  return (
    <View style={[styles.card, cardSurface(c), style]}>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${w.store}, ${formatFt(w.total)}, ${whenLabel(w.date, w.time, today)}. Open`}
        onPress={() => onOpen(w.id)}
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
          <Text style={[styles.when, { color: c.muted }]}>{whenLabel(w.date, w.time, today)}</Text>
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
              size="small"
              label="Merge"
              style={styles.button}
              onPress={() => mergeWalletIntoReceipt(db, w.id, n.receipts[0]!.id)}
            />
          ) : (
            n.receipts
              .slice(0, 3)
              .map((r) => (
                <Button
                  size="small"
                  key={r.id}
                  label={`Merge with ${describe(r)}`}
                  style={styles.wide}
                  onPress={() => mergeWalletIntoReceipt(db, w.id, r.id)}
                />
              ))
          )}
          <Button
            size="small"
            label="Keep both"
            kind="secondary"
            style={styles.button}
            onPress={() => {
              rememberKeepBoth(n);
            }}
          />
          <Button
            size="small"
            label="Open"
            kind="secondary"
            style={styles.button}
            onPress={() => onOpen(w.id)}
          />
        </View>
      ) : (
        <View style={styles.buttons}>
          <Button
            size="small"
            label="Scan receipt"
            style={styles.button}
            onPress={() => onScan(w.id)}
          />
          <Button
            size="small"
            label="No receipt"
            kind="secondary"
            style={styles.button}
            accessibilityLabel="No receipt for this payment"
            onPress={() => {
              setWalletNoReceipt(db, w.id, true);
              showToast('Saved, no receipt for this payment', 'ok');
            }}
          />
          <Button
            size="small"
            label="Open"
            kind="secondary"
            style={styles.button}
            onPress={() => onOpen(w.id)}
          />
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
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
  button: { flexGrow: 1 },
  wide: { width: '100%' },
});
