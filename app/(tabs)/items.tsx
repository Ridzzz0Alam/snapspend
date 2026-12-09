/**
 * Items tracker (SPEC §2.5): every item across receipts in a FlashList, with sort, filters
 * (date range, stores, categories), text search and a footer total of the rows shown.
 * Tap an item for its price history.
 */
import { FlashList } from '@shopify/flash-list';
import { LinearGradient } from 'expo-linear-gradient';
import { router, useFocusEffect } from 'expo-router';
import { setStatusBarStyle } from 'expo-status-bar';
import { SymbolView } from 'expo-symbols';
import { memo, useCallback, useMemo, useState } from 'react';
import { Modal, Pressable, ScrollView, StyleSheet, TextInput } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { openDatePicker } from '@/components/dialogs';
import { CategoryBadge, EmptyStateGraphic, HeroBackdrop } from '@/components/Graphics';

import { Text, View } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listItems, listStores, type ItemListRow, type ItemSortKey } from '@/db/repository';
import { useCategories } from '@/hooks/useLists';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import { formatFt } from '@/lib/money';
import { effectiveUnitPrice, sumLineTotals } from '@/lib/priceHistory';
import { formatRange, normalizeRange, presetRange, type DateRange } from '@/lib/ranges';
import { matchesSearch } from '@/lib/search';

/** The sort direction in words (D102: no arrow symbols). */
function sortDirection(key: ItemSortKey, dir: 'asc' | 'desc'): string {
  if (key === 'date') return dir === 'asc' ? 'oldest first' : 'newest first';
  if (key === 'amount') return dir === 'asc' ? 'lowest first' : 'highest first';
  return dir === 'asc' ? 'A to Z' : 'Z to A';
}

const SORTS: readonly { key: ItemSortKey; label: string }[] = [
  { key: 'date', label: 'Date' },
  { key: 'amount', label: 'Amount' },
  { key: 'name', label: 'Name' },
  { key: 'store', label: 'Store' },
  { key: 'category', label: 'Category' },
];
const DEFAULT_DIR: Record<ItemSortKey, 'asc' | 'desc'> = {
  date: 'desc',
  amount: 'desc',
  name: 'asc',
  store: 'asc',
  category: 'asc',
};

type RangeChoice = 'all' | 'thisWeek' | 'thisMonth' | 'lastMonth' | 'custom';
const RANGE_CHOICES: readonly { key: RangeChoice; label: string }[] = [
  { key: 'all', label: 'All time' },
  { key: 'thisWeek', label: 'This week' },
  { key: 'thisMonth', label: 'This month' },
  { key: 'lastMonth', label: 'Last month' },
  { key: 'custom', label: 'Custom' },
];

interface Filters {
  range: RangeChoice;
  custom: DateRange;
  stores: string[];
  categories: string[];
}

function rangeOf(f: Filters, today: string): DateRange | null {
  if (f.range === 'all') return null;
  if (f.range === 'custom') return normalizeRange(f.custom);
  return presetRange(f.range, today);
}

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';

export default function ItemsScreen() {
  const c = usePalette();
  const insets = useSafeAreaInsets();
  const version = useReceiptsVersion();
  const today = isoFromDate(new Date());

  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );

  const [search, setSearch] = useState('');
  const [sortBy, setSortBy] = useState<ItemSortKey>('date');
  const [dir, setDir] = useState<'asc' | 'desc'>('desc');
  const [filters, setFilters] = useState<Filters>(() => ({
    range: 'all',
    custom: presetRange('thisMonth', today),
    stores: [],
    categories: [],
  }));
  const [showFilters, setShowFilters] = useState(false);

  const range = rangeOf(filters, today);

  // SQL does filters + sort; text search runs in JS (accent-insensitive, D40) on top.
  const queried = useMemo(() => {
    void version;
    return listItems(
      db,
      {
        from: range?.from,
        to: range?.to,
        stores: filters.stores,
        categories: filters.categories,
      },
      { by: sortBy, dir },
    );
  }, [version, range?.from, range?.to, filters.stores, filters.categories, sortBy, dir]);

  const rows = useMemo(() => {
    const q = search.trim();
    return q ? queried.filter((r) => matchesSearch([r.nameEn, r.nameOriginal], q)) : queried;
  }, [queried, search]);

  const total = sumLineTotals(rows);
  const activeFilters =
    (filters.range !== 'all' ? 1 : 0) + filters.stores.length + filters.categories.length;

  function chooseSort(key: ItemSortKey) {
    if (key === sortBy) setDir((d) => (d === 'asc' ? 'desc' : 'asc'));
    else {
      setSortBy(key);
      setDir(DEFAULT_DIR[key]);
    }
  }

  return (
    <View style={styles.screen}>
      <LinearGradient
        colors={c.heroGradient}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[styles.hero, { paddingTop: insets.top + 10 }]}
      >
        <HeroBackdrop />
        <View style={[styles.heroTop, { backgroundColor: 'transparent' }]}>
          <Text style={styles.heroTitle}>Items</Text>
          <Text style={styles.heroSub}>
            {rows.length} item{rows.length === 1 ? '' : 's'}, {formatFt(total)}
          </Text>
        </View>
        <View style={[styles.row, { backgroundColor: 'transparent' }]}>
          <View style={styles.searchBox}>
            <SymbolView
              name={{ android: 'search', ios: 'magnifyingglass', web: 'search' } as never}
              tintColor={SOFT}
              size={18}
            />
            <TextInput
              value={search}
              onChangeText={setSearch}
              placeholder="Search English or Hungarian name"
              placeholderTextColor={SOFT}
              autoCorrect={false}
              accessibilityLabel="Search items"
              style={styles.search}
            />
          </View>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={activeFilters ? `Filters, ${activeFilters} active` : 'Filters'}
            onPress={() => setShowFilters(true)}
            style={({ pressed }) => [
              styles.filterPill,
              activeFilters > 0 && {
                backgroundColor: c.themeId === 'wise' ? c.primary : WHITE,
              },
              pressed && { opacity: 0.75 },
            ]}
          >
            <SymbolView
              name={{ android: 'tune', ios: 'slider.horizontal.3', web: 'tune' } as never}
              tintColor={
                activeFilters > 0 ? (c.themeId === 'wise' ? c.onPrimary : c.primary) : WHITE
              }
              size={18}
            />
            {activeFilters > 0 ? (
              <Text
                style={{
                  color: c.themeId === 'wise' ? c.onPrimary : c.primary,
                  fontSize: 12,
                  fontWeight: '700',
                }}
              >
                {activeFilters}
              </Text>
            ) : null}
          </Pressable>
        </View>
      </LinearGradient>

      <View style={[styles.sortBar, { backgroundColor: 'transparent' }]}>
        <ScrollView
          horizontal
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={styles.chips}
        >
          {SORTS.map((s) => (
            <Chip
              key={s.key}
              label={s.key === sortBy ? `${s.label}, ${sortDirection(s.key, dir)}` : s.label}
              selected={s.key === sortBy}
              onPress={() => chooseSort(s.key)}
              accessibilityLabel={`Sort by ${s.label}`}
            />
          ))}
        </ScrollView>
        {range && <Text style={[styles.rangeNote, { color: c.muted }]}>{formatRange(range)}</Text>}
      </View>

      <FlashList
        data={rows}
        keyExtractor={(r) => r.id}
        renderItem={({ item }) => <ItemRow row={item} />}
        ListEmptyComponent={
          <EmptyStateGraphic
            kind="items"
            title={queried.length === 0 && activeFilters === 0 ? 'No items yet' : 'No items match'}
            subtitle={
              queried.length === 0 && activeFilters === 0
                ? 'Scan a receipt to build your item tracker and price history.'
                : 'Try clearing a filter or changing your search.'
            }
          />
        }
        contentContainerStyle={{ paddingTop: 4, paddingBottom: 16 }}
      />

      <View style={[styles.footerWrap, { backgroundColor: 'transparent' }]}>
        <View style={[styles.footer, cardSurface(c)]}>
          <Text style={{ color: c.muted, fontWeight: '500' }}>
            {rows.length} item{rows.length === 1 ? '' : 's'}
          </Text>
          <Text style={[styles.footerTotal, { color: c.link }]}>{formatFt(total)}</Text>
        </View>
      </View>

      <FilterSheet
        visible={showFilters}
        onClose={() => setShowFilters(false)}
        filters={filters}
        setFilters={setFilters}
        version={version}
      />
    </View>
  );
}

const ItemRow = memo(function ItemRow({ row }: { row: ItemListRow }) {
  const c = usePalette();
  const qty =
    row.unit === 'kg'
      ? `${row.quantity.toFixed(3)} kg × ${formatFt(effectiveUnitPrice(row))}/kg`
      : row.quantity !== 1
        ? `${row.quantity} × ${formatFt(effectiveUnitPrice(row))}`
        : null;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${row.nameEn}, ${formatFt(row.lineTotal)}, ${row.store}. Price history`}
      onPress={() => router.push({ pathname: '/item/[key]', params: { key: row.normalizedKey } })}
      style={({ pressed }) => [styles.item, cardSurface(c), pressed && { opacity: 0.78 }]}
    >
      <CategoryBadge category={row.category} size={34} />
      <View style={{ flex: 1, gap: 2, backgroundColor: 'transparent' }}>
        <View style={[styles.itemTop, { backgroundColor: 'transparent' }]}>
          <Text style={styles.itemName} numberOfLines={1}>
            {row.nameEn}
            {row.sizeLabel && !row.nameEn.toLowerCase().includes(row.sizeLabel.toLowerCase())
              ? ` ${row.sizeLabel}`
              : ''}
          </Text>
          <Text style={styles.itemAmount}>{formatFt(row.lineTotal)}</Text>
        </View>
        <Text style={[styles.itemMeta, { color: c.muted }]} numberOfLines={1}>
          {formatLogDate(row.date)}, {row.store}, {row.category}
          {qty ? `, ${qty}` : ''}
        </Text>
      </View>
    </Pressable>
  );
});

function Chip({
  label,
  selected,
  onPress,
  accessibilityLabel,
}: {
  label: string;
  selected: boolean;
  onPress: () => void;
  accessibilityLabel?: string;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ selected }}
      accessibilityLabel={accessibilityLabel ?? label}
      onPress={onPress}
      style={[styles.chip, { backgroundColor: selected ? c.primary : c.card }]}
    >
      <Text style={{ color: selected ? c.onPrimary : c.text, fontWeight: '600', fontSize: 13 }}>
        {label}
      </Text>
    </Pressable>
  );
}

function toggle(list: string[], value: string): string[] {
  return list.includes(value) ? list.filter((v) => v !== value) : [...list, value];
}

function FilterSheet({
  visible,
  onClose,
  filters,
  setFilters,
  version,
}: {
  visible: boolean;
  onClose: () => void;
  filters: Filters;
  setFilters: (update: (f: Filters) => Filters) => void;
  version: string;
}) {
  const c = usePalette();
  const categories = useCategories();
  const stores = useMemo(() => {
    void version;
    return visible ? listStores(db) : [];
  }, [visible, version]);

  function pickDate(which: 'from' | 'to') {
    openDatePicker({
      value: filters.custom[which],
      max: isoFromDate(new Date()),
      title: which === 'from' ? 'From' : 'To',
      onPick: (iso) => setFilters((f) => ({ ...f, custom: { ...f.custom, [which]: iso } })),
    });
  }

  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose}>
      <View style={styles.sheetBackdrop}>
        <Pressable style={StyleSheet.absoluteFill} onPress={onClose} />
        <View style={[styles.sheet, { backgroundColor: c.canvas }]}>
          <View style={styles.handleWrap}>
            <View style={[styles.handle, { backgroundColor: c.muted }]} />
          </View>
          <ScrollView contentContainerStyle={styles.sheetContent}>
            <Text style={styles.sheetTitle}>Filters</Text>

            <Text style={styles.sheetHeading}>Date</Text>
            <View style={[styles.wrap, { backgroundColor: 'transparent' }]}>
              {RANGE_CHOICES.map((r) => (
                <Chip
                  key={r.key}
                  label={r.label}
                  selected={filters.range === r.key}
                  onPress={() => setFilters((f) => ({ ...f, range: r.key }))}
                />
              ))}
            </View>
            {filters.range === 'custom' && (
              <View style={[styles.row, { backgroundColor: 'transparent' }]}>
                <Button
                  label={`From ${formatLogDate(filters.custom.from)}`}
                  kind="secondary"
                  onPress={() => pickDate('from')}
                  style={styles.flex}
                />
                <Button
                  label={`To ${formatLogDate(filters.custom.to)}`}
                  kind="secondary"
                  onPress={() => pickDate('to')}
                  style={styles.flex}
                />
              </View>
            )}

            <Text style={styles.sheetHeading}>Stores</Text>
            {stores.length === 0 && <Text style={{ color: c.muted }}>No stores yet.</Text>}
            <View style={[styles.wrap, { backgroundColor: 'transparent' }]}>
              {stores.map((s) => (
                <Chip
                  key={s}
                  label={s}
                  selected={filters.stores.includes(s)}
                  onPress={() => setFilters((f) => ({ ...f, stores: toggle(f.stores, s) }))}
                />
              ))}
            </View>

            <Text style={styles.sheetHeading}>Categories</Text>
            <View style={[styles.wrap, { backgroundColor: 'transparent' }]}>
              {categories.map((cat) => (
                <Chip
                  key={cat}
                  label={cat}
                  selected={filters.categories.includes(cat)}
                  onPress={() =>
                    setFilters((f) => ({ ...f, categories: toggle(f.categories, cat) }))
                  }
                />
              ))}
            </View>
          </ScrollView>
          <View style={[styles.sheetButtons, { borderColor: c.border, backgroundColor: c.card }]}>
            <Button
              label="Clear all"
              kind="secondary"
              onPress={() =>
                setFilters((f) => ({ ...f, range: 'all', stores: [], categories: [] }))
              }
              style={styles.flex}
            />
            <Button label="Show items" onPress={onClose} style={styles.flex} />
          </View>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1 },
  hero: {
    paddingHorizontal: 14,
    paddingBottom: 14,
    borderBottomLeftRadius: 24,
    borderBottomRightRadius: 24,
    gap: 10,
    overflow: 'hidden',
  },
  heroTop: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between',
    gap: 8,
  },
  heroTitle: { color: WHITE, fontSize: 22, fontWeight: '700' },
  heroSub: { color: SOFT, fontSize: 12, fontWeight: '500' },
  sortBar: { paddingHorizontal: 12, paddingTop: 10, paddingBottom: 6, gap: 6 },
  row: { flexDirection: 'row', gap: 8, alignItems: 'center' },
  flex: { flex: 1 },
  searchBox: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    minHeight: 40,
    borderRadius: 999,
    paddingHorizontal: 12,
    backgroundColor: GLASS,
  },
  search: {
    flex: 1,
    minHeight: 38,
    fontSize: 14,
    color: WHITE,
    fontFamily: FONT.regular,
  },
  filterPill: {
    minWidth: 40,
    height: 40,
    paddingHorizontal: 12,
    borderRadius: 999,
    backgroundColor: GLASS,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 4,
  },
  chips: { gap: 6, paddingVertical: 2 },
  chip: {
    minHeight: 34,
    paddingHorizontal: 12,
    borderRadius: 999,
    justifyContent: 'center',
  },
  rangeNote: { fontSize: 12 },
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: 54,
    marginHorizontal: 12,
    marginBottom: 8,
    paddingHorizontal: 12,
    paddingVertical: 9,
    borderRadius: 14,
    gap: 10,
  },
  itemTop: { flexDirection: 'row', justifyContent: 'space-between', gap: 10 },
  itemName: { flex: 1, fontSize: 14, fontWeight: '600' },
  itemAmount: { fontSize: 14, fontWeight: '700' },
  itemMeta: { fontSize: 12 },
  empty: { padding: 20, textAlign: 'center', fontSize: 14 },
  footerWrap: { paddingHorizontal: 12, paddingVertical: 8 },
  footer: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingHorizontal: 16,
    minHeight: 44,
    borderRadius: 999,
  },
  footerTotal: { fontSize: 15, fontWeight: '700' },
  sheetBackdrop: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.45)',
    justifyContent: 'flex-end',
  },
  sheet: {
    maxHeight: '84%',
    borderTopLeftRadius: 24,
    borderTopRightRadius: 24,
    overflow: 'hidden',
  },
  handleWrap: {
    alignItems: 'center',
    paddingTop: 10,
    paddingBottom: 4,
    backgroundColor: 'transparent',
  },
  handle: { width: 38, height: 4, borderRadius: 2, opacity: 0.35 },
  sheetContent: { padding: 14, gap: 10 },
  sheetTitle: { fontSize: 20, fontWeight: '700' },
  sheetHeading: { fontSize: 15, fontWeight: '600', marginTop: 6 },
  wrap: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  sheetButtons: {
    flexDirection: 'row',
    gap: 10,
    padding: 12,
    borderTopWidth: StyleSheet.hairlineWidth,
  },
});
