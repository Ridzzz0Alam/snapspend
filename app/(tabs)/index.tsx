/**
 * Home (SPEC §2.1, reworked on the owner's request 2026-11-29, D86): a month card with the month
 * total (arrows step through months), Scan / Add expense, then one card per day: date on the
 * left, day total on the right. Tapping a day opens it into the owner's notes format
 * (`STORE => items = total`, then `TOTAL`); tapping a store opens that receipt.
 */
import * as Clipboard from 'expo-clipboard';
import { router } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useMemo, useState } from 'react';
import { Pressable, ScrollView, StyleSheet } from 'react-native';

import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { listByDateRange, type StoredReceipt } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { useScanQueue } from '@/hooks/useScanQueue';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import { groupDays, shiftMonth, weekdayShort, type HomeDay } from '@/lib/homeDays';
import { monthLabel, sumTotals } from '@/lib/insights';
import { formatAmount, formatFt } from '@/lib/money';

export default function HomeScreen() {
  const c = usePalette();
  const version = useReceiptsVersion();
  const { jobs } = useScanQueue();
  const today = isoFromDate(new Date());
  const thisMonth = today.slice(0, 7);
  const [month, setMonth] = useState(thisMonth);
  // Days the user opened or closed; the newest day starts open.
  const [toggled, setToggled] = useState<Set<string>>(new Set());
  const [copied, setCopied] = useState<string | null>(null);

  const { days, monthTotal, todayTotal, count, biggest } = useMemo(() => {
    void version;
    const list = listByDateRange(db, `${month}-01`, `${month}-31`);
    const grouped = groupDays(list);
    return {
      days: grouped,
      monthTotal: sumTotals(list),
      todayTotal: sumTotals(list.filter((r) => r.date === today)),
      count: list.length,
      biggest: Math.max(0, ...grouped.map((d) => d.total)),
    };
  }, [version, month, today]);

  const isOpen = (date: string, index: number) => (index === 0) !== toggled.has(date);
  const toggle = (date: string) =>
    setToggled((prev) => {
      const next = new Set(prev);
      if (next.has(date)) next.delete(date);
      else next.add(date);
      return next;
    });
  const changeMonth = (delta: number) => {
    setMonth((m) => shiftMonth(m, delta));
    setToggled(new Set());
  };

  async function copyDay(day: HomeDay<StoredReceipt>) {
    await Clipboard.setStringAsync(day.logText);
    setCopied(day.date);
    setTimeout(() => setCopied((d) => (d === day.date ? null : d)), 2000);
  }

  const waiting = jobs.filter((j) => j.status === 'ready').length;
  const busy = jobs.filter((j) => j.status !== 'ready' && j.status !== 'failed').length;
  const atCurrent = month >= thisMonth;

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <View style={[styles.monthCard, { backgroundColor: c.card, borderColor: c.border }]}>
        <View style={[styles.monthRow, { backgroundColor: 'transparent' }]}>
          <ArrowButton direction="left" label="Previous month" onPress={() => changeMonth(-1)} />
          <Text style={[styles.monthTitle, { color: c.muted }]}>
            Expenses · {monthLabel(month)}
          </Text>
          <ArrowButton
            direction="right"
            label="Next month"
            onPress={() => changeMonth(1)}
            disabled={atCurrent}
          />
        </View>
        <Text style={styles.big}>{formatFt(monthTotal)}</Text>
        <Text style={{ color: c.muted, fontSize: 13, textAlign: 'center' }}>
          {count} receipt{count === 1 ? '' : 's'} on {days.length} day
          {days.length === 1 ? '' : 's'}
          {month === thisMonth ? ` · Today ${formatFt(todayTotal)}` : ''}
        </Text>
      </View>

      <View style={[styles.actions, { backgroundColor: 'transparent' }]}>
        <Button
          label="Scan receipt"
          onPress={() => router.navigate('/scan')}
          style={[styles.flex, styles.scan]}
        />
        <Button
          label="Add expense"
          kind="secondary"
          onPress={() => router.push('/expense/new')}
          style={[styles.flex, styles.scan]}
        />
      </View>

      {(waiting > 0 || busy > 0) && (
        <Pressable
          accessibilityRole="button"
          onPress={() => router.navigate('/scan')}
          style={[styles.queue, { borderColor: c.warn, backgroundColor: c.warnBg }]}
        >
          <Text style={{ color: c.warn }}>
            {waiting > 0
              ? `${waiting} receipt${waiting === 1 ? '' : 's'} ready to review →`
              : `${busy} receipt${busy === 1 ? '' : 's'} being read…`}
          </Text>
        </Pressable>
      )}

      {days.length === 0 && (
        <Text style={[styles.empty, { color: c.muted }]}>
          {month === thisMonth
            ? 'No expenses this month yet. Scan a receipt to get started.'
            : 'No expenses in this month.'}
        </Text>
      )}

      {days.map((day, index) => {
        const open = isOpen(day.date, index);
        const share = biggest > 0 ? day.total / biggest : 0;
        return (
          <View
            key={day.date}
            style={[
              styles.day,
              { backgroundColor: c.card, borderColor: open ? c.primary : c.border },
            ]}
          >
            <Pressable
              accessibilityRole="button"
              accessibilityState={{ expanded: open }}
              accessibilityLabel={`${formatLogDate(day.date)}, ${formatFt(day.total)}`}
              onPress={() => toggle(day.date)}
              style={({ pressed }) => [styles.dayHead, pressed && { opacity: 0.7 }]}
            >
              <View style={[styles.badge, { backgroundColor: c.field }]}>
                <Text style={styles.badgeDay}>{day.date.slice(8)}</Text>
                <Text style={[styles.badgeWeek, { color: c.muted }]}>{weekdayShort(day.date)}</Text>
              </View>
              <View style={[styles.flex, { backgroundColor: 'transparent', gap: 6 }]}>
                <Text style={styles.dayDate}>
                  {formatLogDate(day.date)}
                  {day.date === today ? '  · Today' : ''}
                </Text>
                {/* How this day compares with the month's biggest day. */}
                <View style={[styles.track, { backgroundColor: c.field }]}>
                  <View
                    style={[
                      styles.fill,
                      { width: `${Math.max(4, share * 100)}%`, backgroundColor: c.primary },
                    ]}
                  />
                </View>
              </View>
              <Text style={styles.dayTotal}>{formatFt(day.total)}</Text>
              <SymbolView
                name={
                  {
                    android: open ? 'expand_less' : 'expand_more',
                    ios: open ? 'chevron.up' : 'chevron.down',
                    web: open ? 'expand_less' : 'expand_more',
                  } as never
                }
                tintColor={c.muted}
                size={22}
              />
            </Pressable>

            {open && (
              <View style={[styles.dayBody, { borderColor: c.border }]}>
                {day.receipts.map(({ receipt, body, total }) => (
                  <Pressable
                    key={receipt.id}
                    accessibilityRole="button"
                    accessibilityLabel={`${receipt.store}, ${formatFt(total)}. Open receipt`}
                    onPress={() =>
                      router.push({ pathname: '/receipt/[id]', params: { id: receipt.id } })
                    }
                    style={({ pressed }) => [
                      styles.line,
                      { backgroundColor: pressed ? c.field : 'transparent' },
                    ]}
                  >
                    <Text style={styles.lineText}>
                      <Text style={styles.store}>{receipt.store}</Text>
                      <Text style={{ color: c.muted }}>{' => '}</Text>
                      {body ? <Text>{body}</Text> : null}
                      {body ? <Text style={{ color: c.muted }}>{' = '}</Text> : null}
                      <Text style={styles.lineTotal}>{formatAmount(total)} Ft</Text>
                    </Text>
                  </Pressable>
                ))}
                <View style={[styles.footer, { backgroundColor: 'transparent' }]}>
                  <Text style={styles.footerTotal}>TOTAL - {formatAmount(day.total)} Ft</Text>
                  <Pressable
                    accessibilityRole="button"
                    onPress={() => void copyDay(day)}
                    hitSlop={10}
                  >
                    <Text style={{ color: c.link }}>
                      {copied === day.date ? 'Copied ✓' : 'Copy day'}
                    </Text>
                  </Pressable>
                </View>
              </View>
            )}
          </View>
        );
      })}
    </ScrollView>
  );
}

function ArrowButton({
  direction,
  label,
  onPress,
  disabled,
}: {
  direction: 'left' | 'right';
  label: string;
  onPress: () => void;
  disabled?: boolean;
}) {
  const c = usePalette();
  const android = direction === 'left' ? 'chevron_left' : 'chevron_right';
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled }}
      onPress={onPress}
      disabled={disabled}
      hitSlop={12}
      style={[styles.arrow, { opacity: disabled ? 0.25 : 1 }]}
    >
      <SymbolView
        name={
          {
            android,
            ios: direction === 'left' ? 'chevron.left' : 'chevron.right',
            web: android,
          } as never
        }
        tintColor={c.text}
        size={26}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 12, paddingBottom: 40 },
  flex: { flex: 1 },
  monthCard: { borderWidth: 1, borderRadius: 14, padding: 14, gap: 4 },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  monthTitle: { fontSize: 15, flex: 1, textAlign: 'center' },
  arrow: { width: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  big: { fontSize: 32, fontWeight: '700', textAlign: 'center' },
  actions: { flexDirection: 'row', gap: 10 },
  scan: { minHeight: 56 },
  queue: { borderWidth: 1, borderRadius: 8, padding: 12, minHeight: 44, justifyContent: 'center' },
  empty: { textAlign: 'center', marginTop: 24 },
  day: { borderWidth: 1, borderRadius: 12, overflow: 'hidden' },
  dayHead: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: 10,
    paddingHorizontal: 12,
    minHeight: 64,
  },
  badge: { width: 46, borderRadius: 10, paddingVertical: 4, alignItems: 'center' },
  badgeDay: { fontSize: 18, fontWeight: '700' },
  badgeWeek: { fontSize: 11, textTransform: 'uppercase' },
  dayDate: { fontSize: 15, fontWeight: '600' },
  track: { height: 4, borderRadius: 2, overflow: 'hidden' },
  fill: { height: 4, borderRadius: 2 },
  dayTotal: { fontSize: 17, fontWeight: '700' },
  dayBody: { borderTopWidth: StyleSheet.hairlineWidth, paddingHorizontal: 12, paddingBottom: 10 },
  line: { paddingVertical: 8, borderRadius: 6 },
  lineText: { fontSize: 15, lineHeight: 22 },
  store: { fontWeight: '700' },
  lineTotal: { fontWeight: '600' },
  footer: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingTop: 8,
  },
  footerTotal: { fontSize: 15, fontWeight: '700' },
});
