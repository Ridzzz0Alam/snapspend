/**
 * Match a saved expense (D103): a Google Wallet payment without a receipt is matched to an
 * expense already saved for the same purchase. The payment is shown at the top; below are saved
 * expenses around that date (same amount first) with their receipt photo when it is still on this
 * phone (photo retention, D74 / D99), so the owner can compare and confirm. Matching merges the
 * payment into that expense (`mergeWalletIntoReceipt`, D100).
 */
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useMemo, useState } from 'react';
import { FlatList, Image, Pressable, StyleSheet } from 'react-native';

import { showAlert } from '@/components/dialogs';
import { Text, View } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { ImageViewer } from '@/components/ZoomableImage';
import { FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { getReceipt, type StoredReceipt } from '@/db/repository';
import { matchCandidates, mergeWalletIntoReceipt } from '@/db/wallet';
import { formatLogDate } from '@/lib/format';
import { formatFt } from '@/lib/money';
import { receiptTotal } from '@/lib/totals';
import { localPhotoUris } from '@/media/receiptPhotos';

const RANGES = [
  { days: 1, label: '1 day' },
  { days: 7, label: '1 week' },
  { days: 31, label: '1 month' },
] as const;

/** "Coca-Cola 330ml, Window paper bag and 2 more", or the category for an expense without items. */
function itemsSummary(r: StoredReceipt): string {
  if (!r.items.length) return r.category ?? 'No items';
  const names = r.items.slice(0, 2).map((i) => i.nameEn);
  const more = r.items.length - names.length;
  return more > 0 ? `${names.join(', ')} and ${more} more` : names.join(', ');
}

const when = (r: { date: string; time: string | null }) =>
  `${formatLogDate(r.date)}${r.time ? ` at ${r.time}` : ''}`;

export default function WalletMatchScreen() {
  const c = usePalette();
  const { id } = useLocalSearchParams<{ id: string }>();
  const wallet = useMemo(() => (id ? getReceipt(db, id) : null), [id]);
  const [days, setDays] = useState<number>(7);
  const candidates = useMemo(() => (id ? matchCandidates(db, id, days) : []), [id, days]);
  const [viewer, setViewer] = useState<{ uris: string[]; index: number } | null>(null);

  if (!wallet || !wallet.walletKey) {
    return (
      <View style={styles.center}>
        <Text>This payment no longer exists.</Text>
      </View>
    );
  }

  function confirm(r: StoredReceipt) {
    const total = receiptTotal(r);
    const differs = r.printedTotal !== wallet!.printedTotal;
    showAlert(
      'Match this expense?',
      `${r.store}, ${formatFt(total)}, ${when(r)}.\n\nThe Google Wallet payment of ${formatFt(
        wallet!.printedTotal,
      )} is merged into it, so the purchase is counted once.${
        differs
          ? `\n\nThe amounts differ. The expense keeps its own total of ${formatFt(total)}.`
          : ''
      }`,
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Match',
          onPress: () => {
            if (!mergeWalletIntoReceipt(db, wallet!.id, r.id)) {
              showAlert('Could not match', 'The payment or the expense has changed. Try again.');
              return;
            }
            // Leave the payment's screen (it is gone now) and show the merged expense.
            router.dismiss(2);
            router.push({ pathname: '/receipt/[id]', params: { id: r.id } });
          },
        },
      ],
    );
  }

  return (
    <View style={{ flex: 1 }}>
      <Stack.Screen options={{ title: 'Match a saved expense' }} />
      <FlatList
        data={candidates}
        keyExtractor={(r) => r.id}
        contentContainerStyle={styles.container}
        ListHeaderComponent={
          <View style={styles.header}>
            <View style={[styles.payment, { backgroundColor: c.card, borderColor: c.border }]}>
              <Text style={[styles.overline, { color: c.muted }]}>Google Wallet payment</Text>
              <Text style={styles.paymentStore}>{wallet.store}</Text>
              <Text style={styles.paymentAmount}>{formatFt(wallet.printedTotal)}</Text>
              <Text style={{ color: c.muted }}>{when(wallet)}</Text>
            </View>
            <Text style={{ color: c.muted }}>
              Pick the saved expense for this payment. Tap a photo to check the receipt.
            </Text>
            <View style={styles.ranges}>
              {RANGES.map((r) => {
                const selected = r.days === days;
                return (
                  <Pressable
                    key={r.days}
                    accessibilityRole="radio"
                    accessibilityState={{ selected }}
                    accessibilityLabel={`Within ${r.label}`}
                    onPress={() => setDays(r.days)}
                    style={[styles.range, { backgroundColor: selected ? c.primary : c.field }]}
                  >
                    <Text style={[styles.rangeText, selected && styles.onPrimary]}>
                      Within {r.label}
                    </Text>
                  </Pressable>
                );
              })}
            </View>
          </View>
        }
        ListEmptyComponent={
          <Text style={[styles.empty, { color: c.muted }]}>
            No saved expense within {RANGES.find((r) => r.days === days)?.label} of this payment.
            Try a longer range, or scan the receipt instead.
          </Text>
        }
        renderItem={({ item }) => {
          const photos = localPhotoUris(item.imagePaths);
          const same = item.printedTotal === wallet.printedTotal;
          return (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`${item.store}, ${formatFt(receiptTotal(item))}, ${when(item)}. Match`}
              onPress={() => confirm(item)}
              android_ripple={{ color: c.border }}
              style={[
                styles.row,
                { backgroundColor: c.card, borderColor: same ? c.primary : c.border },
              ]}
            >
              {photos.length ? (
                <Pressable
                  accessibilityRole="imagebutton"
                  accessibilityLabel={`Receipt photo of ${item.store}`}
                  onPress={() => setViewer({ uris: photos, index: 0 })}
                >
                  <Image source={{ uri: photos[0] }} style={styles.thumb} resizeMode="cover" />
                </Pressable>
              ) : (
                <View style={[styles.thumb, styles.noPhoto, { backgroundColor: c.field }]}>
                  <SymbolView
                    name={{ android: 'receipt_long', ios: 'doc', web: 'receipt_long' } as never}
                    tintColor={c.muted}
                    size={26}
                  />
                  <Text style={[styles.noPhotoText, { color: c.muted }]}>No photo</Text>
                </View>
              )}
              <View style={styles.rowText}>
                <Text style={styles.rowStore} numberOfLines={1}>
                  {item.store}
                </Text>
                <Text style={{ color: c.muted, fontSize: 13 }}>{when(item)}</Text>
                <Text style={{ color: c.muted, fontSize: 13 }} numberOfLines={2}>
                  {itemsSummary(item)}
                </Text>
                {same ? <Text style={[styles.same, { color: c.primary }]}>Same amount</Text> : null}
              </View>
              <Text style={styles.rowAmount}>{formatFt(receiptTotal(item))}</Text>
            </Pressable>
          );
        }}
      />
      <ImageViewer
        uris={viewer?.uris ?? []}
        index={viewer ? viewer.index : null}
        onClose={() => setViewer(null)}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 12 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24 },
  header: { gap: 12, marginBottom: 4, backgroundColor: 'transparent' },
  payment: { borderWidth: 1, borderRadius: 12, padding: 16, alignItems: 'center', gap: 2 },
  overline: { fontSize: 13, fontFamily: FONT.medium },
  paymentStore: { fontSize: 18, fontFamily: FONT.semibold },
  paymentAmount: { fontSize: 28, fontFamily: FONT.bold },
  ranges: { flexDirection: 'row', gap: 8, backgroundColor: 'transparent' },
  range: {
    flex: 1,
    minHeight: 40,
    borderRadius: 20,
    alignItems: 'center',
    justifyContent: 'center',
  },
  rangeText: { fontSize: 14 },
  onPrimary: { color: '#fff', fontFamily: FONT.semibold },
  empty: { textAlign: 'center', marginTop: 16, lineHeight: 20 },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    borderWidth: 1,
    borderRadius: 12,
    padding: 10,
    overflow: 'hidden',
  },
  thumb: { width: 64, height: 84, borderRadius: 8 },
  noPhoto: { alignItems: 'center', justifyContent: 'center', gap: 2 },
  noPhotoText: { fontSize: 11 },
  rowText: { flex: 1, gap: 2, backgroundColor: 'transparent' },
  rowStore: { fontSize: 16, fontFamily: FONT.semibold },
  same: { fontSize: 12, fontFamily: FONT.semibold, marginTop: 2 },
  rowAmount: { fontSize: 16, fontFamily: FONT.semibold },
});
