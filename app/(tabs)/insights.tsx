/**
 * Insights (SPEC §2.6): a chart that switches between the last 12 months and the selected month
 * day by day (D87); spending by store, category and card for the selected month; the 10
 * most-bought items over the last 12 months (D68).
 */
import { LinearGradient } from 'expo-linear-gradient';
import { router, useFocusEffect } from 'expo-router';
import { setStatusBarStyle } from 'expo-status-bar';
import { SymbolView } from 'expo-symbols';
import { useCallback, useMemo, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, useWindowDimensions } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import { BarChart, PieChart } from 'react-native-gifted-charts';
import { useSharedValue } from 'react-native-reanimated';

import { CategoryBadge, EmptyStateGraphic, HeroBackdrop, StoreAvatar } from '@/components/Graphics';
import { Text, View } from '@/components/Themed';
import {
  cardSurface,
  ScrollStatusBarShield,
  useHeroTopPadding,
  usePalette,
  type Palette,
} from '@/components/ui';
import { hapticTap } from '@/lib/haptics';
import { categoryVisual } from '@/lib/themes';
import { FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listByDateRange } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import {
  ADJUSTMENTS_LABEL,
  lastNMonths,
  monthLabel,
  monthlyTotals,
  sumTotals,
  topItems,
  totalsByCard,
  totalsByCategory,
  totalsByStore,
  type LabelTotal,
} from '@/lib/insights';
import { formatLogDate } from '@/lib/format';
import { weekdayShort } from '@/lib/homeDays';
import { formatFt } from '@/lib/money';
import { dailyTotals, monthStats, paceLabel } from '@/lib/monthView';

type InsightReceiptRow = ReturnType<typeof listByDateRange>[number];

/** Axis labels: `12,500` → `12.5k`. */
function compact(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1).replace(/\.0$/, '')}M`;
  if (n >= 1000) return `${(n / 1000).toFixed(1).replace(/\.0$/, '')}k`;
  return String(Math.round(n));
}

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';

export default function InsightsScreen() {
  const c = usePalette();
  const topPad = useHeroTopPadding(20);
  const version = useReceiptsVersion();
  const { width } = useWindowDimensions();
  const today = isoFromDate(new Date());
  const months = useMemo(() => lastNMonths(today, 12), [today]);
  const [selected, setSelected] = useState(months[months.length - 1]!);
  const [view, setView] = useState<'year' | 'month'>('year');
  const [focusedCat, setFocusedCat] = useState<string | null>(null);
  const scrollY = useSharedValue(0);

  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );

  const all = useMemo(() => {
    void version;
    return listByDateRange(db, `${months[0]}-01`, today);
  }, [version, months, today]);

  const monthly = useMemo(() => monthlyTotals(all, months), [all, months]);
  const inMonth = useMemo(() => all.filter((r) => r.date.startsWith(selected)), [all, selected]);
  const stores = useMemo(() => totalsByStore(inMonth), [inMonth]);
  const categories = useMemo(() => totalsByCategory(inMonth), [inMonth]);
  const cards = useMemo(() => totalsByCard(inMonth), [inMonth]);
  const top = useMemo(() => topItems(all, 10), [all]);
  const monthTotal = sumTotals(inMonth);

  const index = months.indexOf(selected);
  const chartWidth = width - 32 - 28 - 44;
  const barSpace = chartWidth / 12;
  const maxMonth = Math.max(...monthly.map((m) => m.total), 1);

  const swipeMonth = useMemo(
    () =>
      Gesture.Pan()
        .activeOffsetX([-24, 24])
        .failOffsetY([-18, 18])
        .runOnJS(true)
        .onEnd((e) => {
          if (e.translationX > 40 && index > 0) {
            hapticTap();
            setSelected(months[index - 1]!);
          } else if (e.translationX < -40 && index < months.length - 1) {
            hapticTap();
            setSelected(months[index + 1]!);
          }
        }),
    [index, months],
  );

  return (
    <View style={{ flex: 1 }}>
      <ScrollStatusBarShield scrollY={scrollY} threshold={90} />
      <ScrollView
        contentContainerStyle={styles.container}
        scrollEventThrottle={16}
        onScroll={(e) => {
          scrollY.set(e.nativeEvent.contentOffset.y);
        }}
      >
        <LinearGradient
          colors={c.heroGradient}
          start={{ x: 0, y: 0 }}
          end={{ x: 1, y: 1 }}
          style={[styles.hero, { paddingTop: topPad, overflow: 'hidden' }]}
        >
          <HeroBackdrop />
          <Text style={styles.heroTitle}>Insights</Text>

          <View style={styles.segment}>
            {(
              [
                ['year', '12 months'],
                ['month', 'Month'],
              ] as const
            ).map(([key, label]) => (
              <Pressable
                key={key}
                accessibilityRole="tab"
                accessibilityState={{ selected: view === key }}
                onPress={() => setView(key)}
                style={[
                  styles.segmentItem,
                  view === key && { backgroundColor: c.themeId === 'wise' ? c.primary : WHITE },
                ]}
              >
                <Text
                  style={[
                    styles.segmentText,
                    {
                      color:
                        view === key ? (c.themeId === 'wise' ? c.onPrimary : c.primary) : WHITE,
                    },
                  ]}
                >
                  {label}
                </Text>
              </Pressable>
            ))}
          </View>

          <GestureDetector gesture={swipeMonth}>
            <View style={styles.monthRow}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Previous month"
                disabled={index <= 0}
                onPress={() => setSelected(months[index - 1]!)}
                style={[styles.arrow, index <= 0 && styles.dim]}
              >
                <SymbolView
                  name={
                    { android: 'chevron_left', ios: 'chevron.left', web: 'chevron_left' } as never
                  }
                  tintColor={WHITE}
                  size={26}
                />
              </Pressable>
              <View style={styles.monthCenter}>
                <Text style={styles.monthLabel}>{monthLabel(selected)}</Text>
                <Text style={styles.monthAmount} adjustsFontSizeToFit numberOfLines={1}>
                  {formatFt(monthTotal)}
                </Text>
                <Text style={styles.monthSub}>
                  {inMonth.length} expense{inMonth.length === 1 ? '' : 's'}
                </Text>
              </View>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Next month"
                disabled={index >= months.length - 1}
                onPress={() => setSelected(months[index + 1]!)}
                style={[styles.arrow, index >= months.length - 1 && styles.dim]}
              >
                <SymbolView
                  name={
                    {
                      android: 'chevron_right',
                      ios: 'chevron.right',
                      web: 'chevron_right',
                    } as never
                  }
                  tintColor={WHITE}
                  size={26}
                />
              </Pressable>
            </View>
          </GestureDetector>
        </LinearGradient>

        <View style={[styles.body, { backgroundColor: 'transparent' }]}>
          {view === 'year' ? (
            <View style={[styles.chartBox, cardSurface(c)]}>
              <Text style={[styles.cardTitle, { color: c.text }]}>Last 12 months</Text>
              <BarChart
                data={monthly.map((m) => ({
                  value: m.total,
                  label: monthLabel(m.month, { short: true }).slice(0, 1),
                  frontColor: m.month === selected ? c.primary : c.dark ? '#334155' : '#CBD5E1',
                  onPress: () => setSelected(m.month),
                }))}
                width={chartWidth}
                height={160}
                barWidth={barSpace * 0.6}
                spacing={barSpace * 0.4}
                initialSpacing={barSpace * 0.2}
                barBorderRadius={5}
                noOfSections={4}
                maxValue={Math.ceil((maxMonth * 1.1) / 1000) * 1000 || 1000}
                yAxisLabelWidth={44}
                formatYLabel={(v) => compact(Number(v))}
                yAxisTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
                xAxisLabelTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
                rulesColor={c.border}
                yAxisColor="transparent"
                xAxisColor={c.border}
                isAnimated
              />
            </View>
          ) : (
            <MonthChart
              key={selected}
              receipts={all}
              month={selected}
              today={today}
              width={chartWidth}
              c={c}
            />
          )}

          {inMonth.length === 0 ? (
            <View style={[styles.emptyCard, cardSurface(c)]}>
              <EmptyStateGraphic
                kind="insights"
                title="No spending this month"
                subtitle="Scan a receipt or switch months to see your breakdown."
              />
            </View>
          ) : (
            <>
              <CategoryDonut
                categories={categories}
                monthTotal={monthTotal}
                focused={focusedCat}
                onFocus={setFocusedCat}
                c={c}
              />
              <Section title="By store" kind="store" rows={stores} monthTotal={monthTotal} c={c} />
              <Section
                title="By category"
                kind="category"
                rows={categories}
                monthTotal={monthTotal}
                c={c}
              />
              <Section
                title="By card"
                rows={cards.map((k) => ({
                  label: k.card ? `•••• ${k.card}` : 'No card (cash / unknown)',
                  total: k.total,
                  note: `${k.count} expense${k.count === 1 ? '' : 's'}`,
                }))}
                monthTotal={monthTotal}
                c={c}
              />
            </>
          )}

          <View style={[styles.sectionCard, cardSurface(c)]}>
            <Text style={styles.cardTitle}>Most bought (last 12 months)</Text>
            {top.length === 0 && <Text style={{ color: c.muted }}>No items yet.</Text>}
            {top.map((t, i) => (
              <Pressable
                key={t.key}
                accessibilityRole="button"
                accessibilityLabel={`${t.name}, bought ${t.count} times. Price history`}
                onPress={() => router.push({ pathname: '/item/[key]', params: { key: t.key } })}
                style={({ pressed }) => [
                  styles.topRow,
                  i > 0 && { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: c.border },
                  pressed && { backgroundColor: c.field },
                ]}
              >
                <View style={[styles.rankBadge, { backgroundColor: c.primarySoft }]}>
                  <Text style={[styles.rank, { color: c.onPrimarySoft }]}>{i + 1}</Text>
                </View>
                <View style={{ flex: 1, backgroundColor: 'transparent' }}>
                  <Text style={styles.topName} numberOfLines={1}>
                    {t.name}
                  </Text>
                  <Text style={{ color: c.muted, fontSize: 13 }}>
                    Bought {t.count} time{t.count === 1 ? '' : 's'}, average{' '}
                    {formatFt(t.averagePrice)}
                    {t.unit === 'kg' ? '/kg' : ''}
                  </Text>
                </View>
                <Text style={styles.amount}>{formatFt(t.totalSpent)}</Text>
              </Pressable>
            ))}
          </View>
        </View>
      </ScrollView>
    </View>
  );
}

/** Day-by-day bars for one month, a dashed daily-average line, and four small stat tiles (D87). */
function MonthChart({
  receipts,
  month,
  today,
  width,
  c,
}: {
  receipts: readonly InsightReceiptRow[];
  month: string;
  today: string;
  width: number;
  c: Palette;
}) {
  const days = useMemo(() => dailyTotals(receipts, month), [receipts, month]);
  const stats = useMemo(() => monthStats(receipts, month, today), [receipts, month, today]);
  const [picked, setPicked] = useState<number | null>(null);
  const slot = width / (days.length + 1.5);
  const max = Math.max(...days, 1);
  const todayIndex = today.startsWith(month) ? Number(today.slice(8, 10)) - 1 : -1;
  const pickedDate = picked != null ? `${month}-${String(picked + 1).padStart(2, '0')}` : null;
  const pace = paceLabel(stats.total, stats.previousSamePoint);
  const biggest = stats.biggest;

  return (
    <View style={{ gap: 12, backgroundColor: 'transparent' }}>
      <View style={[styles.chartBox, cardSurface(c)]}>
        <Text style={[styles.picked, { color: pickedDate ? c.text : c.muted }]}>
          {pickedDate
            ? `${weekdayShort(pickedDate)} ${formatLogDate(pickedDate)}, ${formatFt(days[picked!] ?? 0)}`
            : 'Tap a day to see its total'}
        </Text>
        <BarChart
          data={days.map((total, i) => ({
            value: total,
            label: i === 0 || (i + 1) % 5 === 0 ? String(i + 1) : '',
            frontColor:
              i === picked
                ? c.warn
                : i === todayIndex
                  ? c.primary
                  : total > 0
                    ? c.dark
                      ? '#5b7bc0'
                      : '#7f9fe6'
                    : 'transparent',
            onPress: () => setPicked((p) => (p === i ? null : i)),
          }))}
          width={width}
          height={160}
          barWidth={Math.max(3, slot * 0.62)}
          spacing={slot * 0.38}
          initialSpacing={slot * 0.2}
          endSpacing={slot * 1.2}
          barBorderRadius={4}
          noOfSections={4}
          maxValue={Math.ceil((max * 1.15) / 1000) * 1000 || 1000}
          yAxisLabelWidth={44}
          formatYLabel={(v) => compact(Number(v))}
          yAxisTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
          xAxisLabelTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
          labelWidth={slot * 2}
          rulesColor={c.border}
          yAxisColor="transparent"
          xAxisColor={c.border}
          showReferenceLine1={stats.dailyAverage > 0}
          referenceLine1Position={stats.dailyAverage}
          referenceLine1Config={{
            color: c.ok,
            dashWidth: 4,
            dashGap: 4,
            thickness: 1,
            labelText: `avg ${compact(stats.dailyAverage)}`,
            labelTextStyle: { color: c.ok, fontSize: 10, fontFamily: FONT.regular },
          }}
          isAnimated
        />
      </View>

      <View style={[styles.tiles, { backgroundColor: 'transparent' }]}>
        <Tile c={c} label="Daily average" value={formatFt(stats.dailyAverage)} />
        <Tile
          c={c}
          label="Biggest day"
          value={biggest ? formatFt(biggest.total) : 'None'}
          note={
            biggest
              ? `${weekdayShort(biggest.date)} ${formatLogDate(biggest.date).slice(0, 5)}`
              : undefined
          }
        />
        <Tile
          c={c}
          label="Spending days"
          value={`${stats.activeDays} of ${stats.elapsedDays || days.length}`}
          note={
            stats.elapsedDays > 0
              ? `${stats.elapsedDays - stats.activeDays} no-spend day${stats.elapsedDays - stats.activeDays === 1 ? '' : 's'}`
              : undefined
          }
        />
        <Tile
          c={c}
          label="Pace vs last month"
          value={pace ?? 'No data'}
          tone={pace == null || pace === 'same' ? undefined : pace.startsWith('+') ? 'up' : 'down'}
          note={
            pace != null
              ? `${formatFt(stats.previousSamePoint)} by day ${stats.elapsedDays}`
              : undefined
          }
        />
      </View>
    </View>
  );
}

function Tile({
  c,
  label,
  value,
  note,
  tone,
}: {
  c: Palette;
  label: string;
  value: string;
  note?: string;
  tone?: 'up' | 'down';
}) {
  const color = tone === 'up' ? c.error : tone === 'down' ? c.ok : c.text;
  return (
    <View style={[styles.tile, cardSurface(c)]}>
      <Text style={{ color: c.muted, fontSize: 12, fontWeight: '500' }}>{label}</Text>
      <Text style={[styles.tileValue, { color }]} numberOfLines={1}>
        {value}
      </Text>
      {note ? (
        <Text style={{ color: c.muted, fontSize: 11 }} numberOfLines={1}>
          {note}
        </Text>
      ) : null}
    </View>
  );
}

/** Interactive category donut chart (Revolut Analytics style): tap a slice to inspect it. */
function CategoryDonut({
  categories,
  monthTotal,
  focused,
  onFocus,
  c,
}: {
  categories: LabelTotal[];
  monthTotal: number;
  focused: string | null;
  onFocus: (label: string | null) => void;
  c: Palette;
}) {
  const positive = categories.filter((r) => r.total > 0 && r.label !== ADJUSTMENTS_LABEL);
  if (positive.length === 0) return null;
  const sum = positive.reduce((s, r) => s + r.total, 0);
  const active = positive.find((r) => r.label === focused) ?? null;

  return (
    <View style={[styles.sectionCard, cardSurface(c)]}>
      <Text style={styles.cardTitle}>Spending mix</Text>
      <View style={styles.donutWrap}>
        <PieChart
          donut
          radius={78}
          innerRadius={52}
          innerCircleColor={c.card}
          data={positive.map((r) => ({
            value: r.total,
            color: categoryVisual(r.label).color,
            focused: r.label === active?.label,
            onPress: () => onFocus(r.label === focused ? null : r.label),
          }))}
          centerLabelComponent={() => (
            <View
              style={{ alignItems: 'center', backgroundColor: 'transparent', paddingHorizontal: 6 }}
            >
              <Text style={{ color: c.muted, fontSize: 11 }} numberOfLines={1}>
                {active ? active.label : 'Total'}
              </Text>
              <Text style={{ fontSize: 14, fontWeight: '700' }} numberOfLines={1}>
                {formatFt(active ? active.total : monthTotal)}
              </Text>
              {active && sum > 0 ? (
                <Text style={{ color: c.link, fontSize: 11, fontWeight: '600' }}>
                  {Math.round((active.total / sum) * 100)}%
                </Text>
              ) : null}
            </View>
          )}
        />
      </View>
      <Text style={{ color: c.muted, fontSize: 11, textAlign: 'center' }}>
        Tap a slice to highlight a category
      </Text>
    </View>
  );
}

function Section({
  title,
  kind,
  rows,
  monthTotal,
  c,
}: {
  title: string;
  kind?: 'category' | 'store';
  rows: (LabelTotal & { note?: string })[];
  monthTotal: number;
  c: Palette;
}) {
  const max = Math.max(...rows.map((r) => Math.abs(r.total)), 1);
  return (
    <View style={[styles.sectionCard, cardSurface(c)]}>
      <Text style={styles.cardTitle}>{title}</Text>
      {rows.map((r, i) => {
        const negative = r.total < 0;
        const barColor =
          r.label === ADJUSTMENTS_LABEL || negative
            ? c.ok
            : kind === 'category'
              ? categoryVisual(r.label).color
              : c.chartColors[i % c.chartColors.length]!;
        const pct = monthTotal > 0 ? Math.round((Math.abs(r.total) / monthTotal) * 100) : 0;
        return (
          <View key={r.label} style={[styles.barRow, { backgroundColor: 'transparent' }]}>
            <View
              style={[styles.barLabels, { backgroundColor: 'transparent', alignItems: 'center' }]}
            >
              {kind === 'category' && r.label !== ADJUSTMENTS_LABEL ? (
                <CategoryBadge category={r.label} size={26} />
              ) : kind === 'store' ? (
                <StoreAvatar store={r.label} size={26} />
              ) : null}
              <Text style={styles.barLabel} numberOfLines={1}>
                {r.label}
                {r.note ? <Text style={{ color: c.muted }}>{`  ${r.note}`}</Text> : null}
              </Text>
              <Text style={[styles.barAmount, negative && { color: c.ok }]}>
                {formatFt(r.total)}
                {pct > 0 ? (
                  <Text style={{ color: c.muted, fontWeight: '400' }}>{`  ${pct}%`}</Text>
                ) : null}
              </Text>
            </View>
            <View style={[styles.track, { backgroundColor: c.field }]}>
              <View
                style={[
                  styles.fill,
                  {
                    width: `${Math.max(2, (Math.abs(r.total) / max) * 100)}%`,
                    backgroundColor: barColor,
                  },
                ]}
              />
            </View>
          </View>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  container: { paddingBottom: 32 },
  hero: {
    paddingHorizontal: 14,
    paddingBottom: 16,
    borderBottomLeftRadius: 24,
    borderBottomRightRadius: 24,
    gap: 10,
  },
  heroTitle: { color: WHITE, fontSize: 18, fontWeight: '700', textAlign: 'center' },
  body: { padding: 12, gap: 10 },
  cardTitle: { fontSize: 15, fontWeight: '700', marginBottom: 2 },
  chartBox: {
    borderRadius: 16,
    paddingVertical: 12,
    paddingHorizontal: 12,
    overflow: 'hidden',
    gap: 4,
  },
  emptyCard: { borderRadius: 16, padding: 12 },
  sectionCard: { borderRadius: 16, padding: 12, gap: 10 },
  donutWrap: { alignItems: 'center', paddingVertical: 4, backgroundColor: 'transparent' },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  monthCenter: { alignItems: 'center', flex: 1, backgroundColor: 'transparent' },
  monthLabel: { color: SOFT, fontSize: 13, fontWeight: '500' },
  monthAmount: { color: WHITE, fontSize: 26, fontWeight: '700', marginTop: 1 },
  monthSub: { color: SOFT, fontSize: 12, marginTop: 1 },
  arrow: {
    width: 38,
    height: 38,
    borderRadius: 19,
    backgroundColor: GLASS,
    alignItems: 'center',
    justifyContent: 'center',
  },
  dim: { opacity: 0.35 },
  barRow: { gap: 4 },
  barLabels: { flexDirection: 'row', justifyContent: 'space-between', gap: 10 },
  barLabel: { flex: 1, fontSize: 13, fontWeight: '500' },
  barAmount: { fontSize: 13, fontWeight: '600' },
  track: { height: 6, borderRadius: 999, overflow: 'hidden' },
  fill: { height: 6, borderRadius: 999 },
  segment: {
    flexDirection: 'row',
    borderRadius: 999,
    padding: 3,
    backgroundColor: GLASS,
  },
  segmentItem: {
    flex: 1,
    borderRadius: 999,
    minHeight: 34,
    alignItems: 'center',
    justifyContent: 'center',
  },
  segmentActive: { backgroundColor: WHITE },
  segmentText: { fontSize: 13, fontWeight: '600' },
  picked: { fontSize: 12, fontWeight: '500', marginBottom: 4 },
  tiles: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  tile: { width: '48%', flexGrow: 1, borderRadius: 14, padding: 11, gap: 2 },
  tileValue: { fontSize: 16, fontWeight: '700' },
  topRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    minHeight: 50,
    paddingVertical: 8,
    marginHorizontal: -4,
    paddingHorizontal: 4,
    borderRadius: 10,
  },
  rankBadge: {
    width: 26,
    height: 26,
    borderRadius: 13,
    alignItems: 'center',
    justifyContent: 'center',
  },
  rank: { fontSize: 12, fontWeight: '700' },
  topName: { fontSize: 14, fontWeight: '600' },
  amount: { fontSize: 14, fontWeight: '700' },
});
