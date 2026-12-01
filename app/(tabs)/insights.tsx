/**
 * Insights (SPEC §2.6): a chart that switches between the last 12 months and the selected month
 * day by day (D87); spending by store, category and card for the selected month; the 10
 * most-bought items over the last 12 months (D68).
 */
import { router } from 'expo-router';
import { useMemo, useState } from 'react';
import { SymbolView } from 'expo-symbols';
import { Pressable, ScrollView, StyleSheet, useWindowDimensions } from 'react-native';
import { BarChart } from 'react-native-gifted-charts';

import { Text, View } from '@/components/Themed';
import { usePalette, type Palette } from '@/components/ui';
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

export default function InsightsScreen() {
  const c = usePalette();
  const version = useReceiptsVersion();
  const { width } = useWindowDimensions();
  const today = isoFromDate(new Date());
  const months = useMemo(() => lastNMonths(today, 12), [today]);
  const [selected, setSelected] = useState(months[months.length - 1]!);
  const [view, setView] = useState<'year' | 'month'>('year');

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
  const chartWidth = width - 32 - 24 - 44;
  const barSpace = chartWidth / 12;
  const maxMonth = Math.max(...monthly.map((m) => m.total), 1);

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <View style={[styles.segment, { backgroundColor: c.field }]}>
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
            style={[styles.segmentItem, view === key && { backgroundColor: c.primary }]}
          >
            <Text style={[styles.segmentText, { color: view === key ? '#fff' : c.text }]}>
              {label}
            </Text>
          </Pressable>
        ))}
      </View>

      {view === 'year' ? (
        <View style={[styles.chartBox, { borderColor: c.border, backgroundColor: c.card }]}>
          <BarChart
            data={monthly.map((m) => ({
              value: m.total,
              label: monthLabel(m.month, { short: true }).slice(0, 1),
              frontColor: m.month === selected ? c.primary : c.dark ? '#3a4a6b' : '#b8c8ee',
              onPress: () => setSelected(m.month),
            }))}
            width={chartWidth}
            height={160}
            barWidth={barSpace * 0.6}
            spacing={barSpace * 0.4}
            initialSpacing={barSpace * 0.2}
            barBorderRadius={3}
            noOfSections={4}
            maxValue={Math.ceil((maxMonth * 1.1) / 1000) * 1000 || 1000}
            yAxisLabelWidth={44}
            formatYLabel={(v) => compact(Number(v))}
            yAxisTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
            xAxisLabelTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
            rulesColor={c.border}
            yAxisColor={c.border}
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

      <View style={[styles.monthRow, { backgroundColor: 'transparent' }]}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Previous month"
          disabled={index <= 0}
          onPress={() => setSelected(months[index - 1]!)}
          style={[styles.arrow, { backgroundColor: c.field }, index <= 0 && styles.dim]}
        >
          <SymbolView
            name={{ android: 'chevron_left', ios: 'chevron.left', web: 'chevron_left' } as never}
            tintColor={c.text}
            size={26}
          />
        </Pressable>
        <View style={{ alignItems: 'center', backgroundColor: 'transparent' }}>
          <Text style={styles.monthTitle}>{monthLabel(selected)}</Text>
          <Text style={{ color: c.muted }}>
            {formatFt(monthTotal)}, {inMonth.length} expense{inMonth.length === 1 ? '' : 's'}
          </Text>
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Next month"
          disabled={index >= months.length - 1}
          onPress={() => setSelected(months[index + 1]!)}
          style={[
            styles.arrow,
            { backgroundColor: c.field },
            index >= months.length - 1 && styles.dim,
          ]}
        >
          <SymbolView
            name={{ android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never}
            tintColor={c.text}
            size={26}
          />
        </Pressable>
      </View>

      {inMonth.length === 0 ? (
        <Text style={{ color: c.muted, textAlign: 'center' }}>No spending this month.</Text>
      ) : (
        <>
          <Section title="By store" rows={stores} c={c} />
          <Section title="By category" rows={categories} c={c} />
          <Section
            title="By card"
            rows={cards.map((k) => ({
              label: k.card ? `•••• ${k.card}` : 'No card (cash / unknown)',
              total: k.total,
              note: `${k.count} expense${k.count === 1 ? '' : 's'}`,
            }))}
            c={c}
          />
        </>
      )}

      <Text style={styles.heading}>Most bought (last 12 months)</Text>
      {top.length === 0 && <Text style={{ color: c.muted }}>No items yet.</Text>}
      {top.map((t, i) => (
        <Pressable
          key={t.key}
          accessibilityRole="button"
          accessibilityLabel={`${t.name}, bought ${t.count} times. Price history`}
          onPress={() => router.push({ pathname: '/item/[key]', params: { key: t.key } })}
          style={({ pressed }) => [
            styles.topRow,
            { borderColor: c.border, backgroundColor: pressed ? c.field : 'transparent' },
          ]}
        >
          <Text style={[styles.rank, { color: c.muted }]}>{i + 1}</Text>
          <View style={{ flex: 1, backgroundColor: 'transparent' }}>
            <Text style={styles.topName} numberOfLines={1}>
              {t.name}
            </Text>
            <Text style={{ color: c.muted, fontSize: 13 }}>
              Bought {t.count} time{t.count === 1 ? '' : 's'}, average {formatFt(t.averagePrice)}
              {t.unit === 'kg' ? '/kg' : ''}
            </Text>
          </View>
          <Text style={styles.amount}>{formatFt(t.totalSpent)}</Text>
        </Pressable>
      ))}
    </ScrollView>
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
    <View style={{ gap: 10, backgroundColor: 'transparent' }}>
      <View style={[styles.chartBox, { borderColor: c.border, backgroundColor: c.card }]}>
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
          barBorderRadius={2}
          noOfSections={4}
          maxValue={Math.ceil((max * 1.15) / 1000) * 1000 || 1000}
          yAxisLabelWidth={44}
          formatYLabel={(v) => compact(Number(v))}
          yAxisTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
          xAxisLabelTextStyle={{ color: c.muted, fontSize: 10, fontFamily: FONT.regular }}
          labelWidth={slot * 2}
          rulesColor={c.border}
          yAxisColor={c.border}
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
    <View style={[styles.tile, { backgroundColor: c.card, borderColor: c.border }]}>
      <Text style={{ color: c.muted, fontSize: 12 }}>{label}</Text>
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

function Section({
  title,
  rows,
  c,
}: {
  title: string;
  rows: (LabelTotal & { note?: string })[];
  c: Palette;
}) {
  const max = Math.max(...rows.map((r) => Math.abs(r.total)), 1);
  return (
    <View style={[styles.section, { backgroundColor: 'transparent' }]}>
      <Text style={styles.heading}>{title}</Text>
      {rows.map((r) => {
        const negative = r.total < 0;
        return (
          <View key={r.label} style={[styles.barRow, { backgroundColor: 'transparent' }]}>
            <View style={[styles.barLabels, { backgroundColor: 'transparent' }]}>
              <Text style={styles.barLabel} numberOfLines={1}>
                {r.label}
                {r.note ? <Text style={{ color: c.muted }}>{`  ${r.note}`}</Text> : null}
              </Text>
              <Text style={[styles.barAmount, negative && { color: c.ok }]}>
                {formatFt(r.total)}
              </Text>
            </View>
            <View style={[styles.track, { backgroundColor: c.field }]}>
              <View
                style={[
                  styles.fill,
                  {
                    width: `${Math.max(2, (Math.abs(r.total) / max) * 100)}%`,
                    backgroundColor:
                      r.label === ADJUSTMENTS_LABEL ? c.ok : negative ? c.ok : c.primary,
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
  container: { padding: 16, gap: 12, paddingBottom: 40 },
  heading: { fontSize: 17, fontWeight: '600', marginTop: 8 },
  chartBox: {
    borderWidth: 1,
    borderRadius: 10,
    paddingVertical: 12,
    paddingLeft: 4,
    overflow: 'hidden',
  },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  arrow: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
  arrowText: { fontSize: 24 },
  dim: { opacity: 0.3 },
  monthTitle: { fontSize: 20, fontWeight: '700' },
  section: { gap: 10 },
  barRow: { gap: 4 },
  barLabels: { flexDirection: 'row', justifyContent: 'space-between', gap: 12 },
  barLabel: { flex: 1, fontSize: 14 },
  barAmount: { fontSize: 14, fontWeight: '600' },
  track: { height: 8, borderRadius: 4, overflow: 'hidden' },
  fill: { height: 8, borderRadius: 4 },
  segment: { flexDirection: 'row', borderRadius: 10, padding: 3, marginTop: 4 },
  segmentItem: { flex: 1, borderRadius: 8, paddingVertical: 8, alignItems: 'center' },
  segmentText: { fontSize: 14, fontWeight: '600' },
  picked: { fontSize: 13, marginLeft: 12, marginBottom: 6 },
  tiles: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  tile: { width: '48%', flexGrow: 1, borderWidth: 1, borderRadius: 12, padding: 12, gap: 2 },
  tileValue: { fontSize: 18, fontWeight: '700' },
  topRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    minHeight: 56,
    paddingVertical: 8,
    borderBottomWidth: StyleSheet.hairlineWidth,
  },
  rank: { width: 20, fontSize: 15, fontWeight: '600', textAlign: 'right' },
  topName: { fontSize: 15, fontWeight: '500' },
  amount: { fontSize: 15, fontWeight: '600' },
});
