/**
 * From Cloud (D114): "Receipt available" on a Google Wallet payment without a receipt offers the
 * receipt photos synced to the cloud (D93) from both phones, newest first, grouped by month, three
 * to a row. Each tile is a saved expense showing its first page. Picking one merges the payment
 * into that expense (`mergeWalletIntoReceipt`, D100), so the purchase is counted once, like
 * "Match a saved expense" (D103) but chosen by photo. Expenses already linked to a payment are
 * dimmed. Pages that aren't on this phone (photo retention, or not downloaded yet) are loaded from
 * the sync server into the cache.
 */
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Image,
  Pressable,
  RefreshControl,
  SectionList,
  StyleSheet,
  useWindowDimensions,
} from 'react-native';

import { showAlert } from '@/components/dialogs';
import { EmptyStateGraphic } from '@/components/Graphics';
import { Text, View } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { ImageViewer } from '@/components/ZoomableImage';
import { FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listGalleryRows } from '@/db/photos';
import { getReceipt } from '@/db/repository';
import { mergeWalletIntoReceipt } from '@/db/wallet';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { formatLogDate } from '@/lib/format';
import { monthLabel } from '@/lib/insights';
import { formatFt } from '@/lib/money';
import { buildGallery, photoCountLabel, type GalleryTile } from '@/lib/photoGallery';
import { receiptTotal } from '@/lib/totals';
import { cachedPhotoUri, usePhoto } from '@/media/photoCache';
import { fileExists } from '@/media/receiptPhotos';

const COLUMNS = 3;
const GAP = 6;
const PADDING = 12;

const when = (r: { date: string; time: string | null }) =>
  `${formatLogDate(r.date)}${r.time ? ` at ${r.time}` : ''}`;

export default function FromCloudScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const version = useReceiptsVersion();
  const c = usePalette();
  const { width } = useWindowDimensions();
  const size = Math.floor((width - PADDING * 2 - GAP * (COLUMNS - 1)) / COLUMNS);
  // Bumped by pull-to-refresh: re-reads the list and retries photos that failed to load.
  const [attempt, setAttempt] = useState(0);
  const [viewer, setViewer] = useState<string[] | null>(null);
  const wallet = useMemo(() => (id ? getReceipt(db, id) : null), [id]);

  const months = useMemo(() => {
    void version;
    void attempt;
    return buildGallery(listGalleryRows(db), fileExists);
  }, [version, attempt]);

  const sections = useMemo(
    () =>
      months.map((m) => {
        const rows: GalleryTile[][] = [];
        for (let i = 0; i < m.tiles.length; i += COLUMNS) rows.push(m.tiles.slice(i, i + COLUMNS));
        return {
          key: m.month,
          title: monthLabel(m.month),
          count: m.tiles.reduce((n, t) => n + t.pages.length, 0),
          data: rows,
        };
      }),
    [months],
  );

  if (!wallet || !wallet.walletKey) {
    return (
      <View style={styles.center}>
        <Text>This payment no longer exists.</Text>
      </View>
    );
  }

  /** The pages of a tile that can be shown now (on this phone or already in the cache). */
  const viewable = (tile: GalleryTile) =>
    tile.pages.map((p) => p.localUri ?? cachedPhotoUri(p.key)).filter((u): u is string => !!u);

  function pick(tile: GalleryTile) {
    const pages = viewable(tile);
    const view = pages.length ? [{ text: 'View photo', onPress: () => setViewer(pages) }] : [];
    if (tile.linked) {
      showAlert(
        'Already has a payment',
        `${tile.store}, ${formatLogDate(tile.date)} is already linked to a Google Wallet payment, so this payment can't be added to it.`,
        [...view, { text: 'OK', style: 'cancel' }],
      );
      return;
    }
    const r = getReceipt(db, tile.receiptId);
    if (!r) return;
    const total = receiptTotal(r);
    const differs = r.printedTotal !== wallet!.printedTotal;
    showAlert(
      'Use this receipt?',
      `${r.store}, ${formatFt(total)}, ${when(r)}.\n\nThe Google Wallet payment of ${formatFt(
        wallet!.printedTotal,
      )} is merged into this expense, so the purchase is counted once.${
        differs
          ? `\n\nThe amounts differ. The expense keeps its own total of ${formatFt(total)}.`
          : ''
      }`,
      [
        {
          text: 'Use this receipt',
          onPress: () => {
            if (!mergeWalletIntoReceipt(db, wallet!.id, r.id)) {
              showAlert('Could not add', 'The payment or the expense has changed. Try again.');
              return;
            }
            // Leave the payment's screen (it is gone now) and show the merged expense.
            router.dismiss(2);
            router.push({ pathname: '/receipt/[id]', params: { id: r.id } });
          },
        },
        ...view,
        { text: 'Cancel', style: 'cancel' },
      ],
    );
  }

  return (
    <View style={{ flex: 1 }}>
      <Stack.Screen options={{ title: 'From Cloud' }} />
      <SectionList
        sections={sections}
        keyExtractor={(row) => row.map((t) => t.receiptId).join('|')}
        contentContainerStyle={styles.container}
        stickySectionHeadersEnabled={false}
        refreshControl={
          <RefreshControl
            refreshing={false}
            onRefresh={() => setAttempt((a) => a + 1)}
            tintColor={c.primary}
            colors={[c.primary]}
          />
        }
        ListHeaderComponent={
          <View style={styles.header}>
            <View style={[styles.payment, { backgroundColor: c.card, borderColor: c.border }]}>
              <Text style={[styles.overline, { color: c.muted }]}>Google Wallet payment</Text>
              <Text style={styles.paymentStore}>{wallet.store}</Text>
              <Text style={styles.paymentAmount}>{formatFt(wallet.printedTotal)}</Text>
              <Text style={{ color: c.muted }}>{when(wallet)}</Text>
            </View>
            <Text style={{ color: c.muted }}>
              Receipt photos from both phones. Tap the receipt for this payment.
            </Text>
          </View>
        }
        ListEmptyComponent={
          <EmptyStateGraphic
            kind="receipts"
            title="No receipt photos yet"
            subtitle="Photos of the receipts you scan on either phone show up here."
          />
        }
        renderSectionHeader={({ section }) => (
          <View style={[styles.sectionHead, { backgroundColor: 'transparent' }]}>
            <Text style={styles.sectionTitle}>{section.title}</Text>
            <Text style={{ color: c.muted, fontSize: 13 }}>{photoCountLabel(section.count)}</Text>
          </View>
        )}
        renderItem={({ item: row }) => (
          <View style={[styles.row, { backgroundColor: 'transparent' }]}>
            {row.map((tile) => (
              <Tile
                key={tile.receiptId}
                tile={tile}
                size={size}
                attempt={attempt}
                onPress={() => pick(tile)}
              />
            ))}
          </View>
        )}
      />
      <ImageViewer uris={viewer ?? []} index={viewer ? 0 : null} onClose={() => setViewer(null)} />
    </View>
  );
}

function Tile({
  tile,
  size,
  attempt,
  onPress,
}: {
  tile: GalleryTile;
  size: number;
  attempt: number;
  onPress: () => void;
}) {
  const c = usePalette();
  const first = tile.pages[0]!;
  const photo = usePhoto(first.localUri, first.key, attempt);
  const day = `${tile.date.slice(8, 10)}/${tile.date.slice(5, 7)}`;
  const pages = tile.pages.length;

  return (
    <Pressable
      accessibilityRole="imagebutton"
      accessibilityLabel={`${tile.store}, ${day}${pages > 1 ? `, ${pages} pages` : ''}${
        tile.linked ? ', already has a payment' : ''
      }. Use this receipt`}
      onPress={onPress}
      style={({ pressed }) => [
        styles.tile,
        { width: size, height: Math.round(size * 1.3), backgroundColor: c.field },
        tile.linked && styles.linked,
        pressed && { opacity: 0.7 },
      ]}
    >
      {photo.status === 'ready' ? (
        <Image source={{ uri: photo.uri }} style={StyleSheet.absoluteFill} resizeMode="cover" />
      ) : (
        <View style={[styles.placeholder, { backgroundColor: 'transparent' }]}>
          {photo.status === 'loading' ? (
            <ActivityIndicator color={c.muted} />
          ) : (
            <>
              <SymbolView
                name={{ android: 'cloud_off', ios: 'icloud.slash', web: 'cloud_off' } as never}
                tintColor={c.muted}
                size={24}
              />
              <Text style={[styles.placeholderText, { color: c.muted }]}>
                {photo.status === 'missing' ? 'Not on the server' : 'Could not load'}
              </Text>
            </>
          )}
        </View>
      )}
      {pages > 1 ? (
        <View style={styles.pagesBadge}>
          <Text style={styles.caption}>{pages}</Text>
        </View>
      ) : null}
      <View style={styles.label}>
        <Text style={[styles.caption, styles.store]} numberOfLines={1}>
          {tile.store}
        </Text>
        <Text style={styles.caption}>{tile.linked ? `${day}, paid` : day}</Text>
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  container: { padding: PADDING, paddingBottom: 32 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24 },
  header: { gap: 12, marginBottom: 4, backgroundColor: 'transparent' },
  payment: { borderWidth: 1, borderRadius: 12, padding: 16, alignItems: 'center', gap: 2 },
  overline: { fontSize: 13, fontFamily: FONT.medium },
  paymentStore: { fontSize: 18, fontFamily: FONT.semibold },
  paymentAmount: { fontSize: 28, fontFamily: FONT.bold },
  // An expense already linked to a Wallet payment can't take another one.
  linked: { opacity: 0.45 },
  sectionHead: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'baseline',
    marginTop: 14,
    marginBottom: 8,
  },
  sectionTitle: { fontSize: 16, fontFamily: FONT.bold },
  row: { flexDirection: 'row', gap: GAP, marginBottom: GAP },
  tile: { borderRadius: 12, overflow: 'hidden' },
  // Kept clear of the store label at the bottom.
  placeholder: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 4,
    padding: 6,
    paddingBottom: 52,
  },
  placeholderText: { fontSize: 11, textAlign: 'center' },
  label: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    paddingHorizontal: 6,
    paddingVertical: 4,
    backgroundColor: 'rgba(0,0,0,0.55)',
  },
  caption: { color: '#FFFFFF', fontSize: 11 },
  store: { fontFamily: FONT.bold },
  pagesBadge: {
    position: 'absolute',
    top: 6,
    right: 6,
    minWidth: 22,
    paddingHorizontal: 6,
    paddingVertical: 2,
    borderRadius: 11,
    alignItems: 'center',
    backgroundColor: 'rgba(0,0,0,0.55)',
  },
});
