/**
 * Home (SPEC §2.1, reworked on the owner's request 2026-11-29, D86): a month card with the month
 * total (arrows step through months), Scan / Add expense, then one card per day: date on the
 * left, day total on the right. Tapping a day opens it into the owner's notes format
 * (`STORE => items = total`, then `TOTAL`); tapping a store opens that receipt.
 * After saving a receipt the app lands here with `?saved=<id>&date=<iso>` (D89): Home jumps to
 * that month, opens and scrolls to the day, pops its card and makes the new line glow.
 * Tapping the month title opens a calendar to jump to any day (D90); "Back to this month" returns.
 * The top is the Monex kit Overview (D115, `HomeHero`): top bar, month switcher, stat cards; the
 * days sit on a white panel with rounded top corners. Scan, gallery and Add expense are behind
 * the "+" in the tab bar. Google Wallet notices are in the notification box behind the bell (D109).
 */
import * as Clipboard from 'expo-clipboard';
import { router, useLocalSearchParams } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useEffect, useMemo, useRef, useState, type ComponentRef } from 'react';
import {
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  useWindowDimensions,
} from 'react-native';
import Animated, { FadeIn, useSharedValue } from 'react-native-reanimated';

import { openDatePicker } from '@/components/dialogs';
import { EmptyStateGraphic } from '@/components/Graphics';
import { Glow, Pop } from '@/components/Highlight';
import { HomeHero } from '@/components/HomeHero';
import { ScanQueueList } from '@/components/ScanQueueList';
import { Text, View } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { IconBox, ScrollStatusBarShield, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { listByDateRange, type StoredReceipt } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import {
  dayHeadline,
  dayTotalLines,
  groupDays,
  lineTotalText,
  otherTotals,
  shiftMonth,
  weekdayShort,
  type HomeDay,
} from '@/lib/homeDays';
import { monthLabel, sumTotals } from '@/lib/insights';
import { currencyOf, formatFt } from '@/lib/money';
import { summarizeTransfers } from '@/lib/transfers';
import { syncNow, useSyncState } from '@/sync/syncService';

export default function HomeScreen() {
  const c = usePalette();
  const version = useReceiptsVersion();
  const today = isoFromDate(new Date());
  const thisMonth = today.slice(0, 7);
  const [month, setMonth] = useState(thisMonth);
  // One day open at a time (accordion); none until the owner taps one (D91).
  const [openDate, setOpenDate] = useState<string | null>(null);
  const [copied, setCopied] = useState<string | null>(null);
  // The receipt that was just saved (D89); `at` re-triggers the animation for repeat saves.
  const [fresh, setFresh] = useState<{ id: string; date: string; at: number } | null>(null);
  const params = useLocalSearchParams<{ saved?: string; date?: string; day?: string }>();
  const scrollRef = useRef<ComponentRef<typeof ScrollView>>(null);
  const { height: screenHeight } = useWindowDimensions();
  const dayY = useRef(new Map<string, number>());
  const scrolledFor = useRef<number | null>(null);

  // Take in a new `saved` param once (adjusting state during render, not in an effect).
  const [handled, setHandled] = useState<string | null>(null);
  const { saved, date: savedDate } = params;
  if (saved && savedDate && saved !== handled && /^\d{4}-\d{2}-\d{2}$/.test(savedDate)) {
    setHandled(saved);
    setMonth(savedDate.slice(0, 7));
    setOpenDate(savedDate);
    setFresh((f) => ({ id: saved, date: savedDate, at: (f?.at ?? 0) + 1 }));
  }
  // The daily total notification opens Home with `?day=<iso>` (D98): open that day, like a calendar
  // pick. The param is cleared below, so the same day can be opened again from a later tap.
  const [handledDay, setHandledDay] = useState<string | null>(null);
  const { day: linkedDay } = params;
  if (linkedDay && linkedDay !== handledDay && /^\d{4}-\d{2}-\d{2}$/.test(linkedDay)) {
    setHandledDay(linkedDay);
    openDay(linkedDay);
  } else if (!linkedDay && handledDay) {
    setHandledDay(null);
  }
  useEffect(() => {
    if (linkedDay) router.setParams({ day: undefined });
  }, [linkedDay]);
  // The highlight (amber border, glow) ends after a few seconds.
  const freshAt = fresh?.at;
  useEffect(() => {
    if (freshAt == null) return;
    const timer = setTimeout(() => setFresh((f) => (f?.at === freshAt ? null : f)), 4000);
    return () => clearTimeout(timer);
  }, [freshAt]);
  // Clear the params so going back to Home later doesn't replay the animation.
  useEffect(() => {
    if (saved) router.setParams({ saved: undefined, date: undefined });
  }, [saved]);

  // Remember where each day card sits, so the picked / saved day can be scrolled into view.
  function onDayLayout(date: string, y: number) {
    dayY.current.set(date, y);
    if (fresh && fresh.date === date) scrollToFresh();
  }

  // Scroll the fresh day (saved, picked in the calendar, or opened from the daily total
  // notification) near the top, once per `fresh.at`. Tried when its card is laid out and again
  // shortly after, because a card that was already laid out reports no new layout.
  function scrollToFresh() {
    if (!fresh || scrolledFor.current === fresh.at) return;
    const y = dayY.current.get(fresh.date);
    if (y == null) return;
    scrolledFor.current = fresh.at;
    setTimeout(
      () =>
        scrollRef.current?.scrollTo({ y: Math.max(0, y - screenHeight * 0.15), animated: true }),
      150,
    );
  }
  useEffect(() => {
    if (freshAt == null) return;
    const timer = setTimeout(scrollToFresh, 400);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- once per fresh.at
  }, [freshAt]);

  const { days, monthTotal, todayTotal, count, monthOthers, transfers } = useMemo(() => {
    void version;
    // Every currency in the day list; the totals and stat cards are HUF only (D117).
    const all = listByDateRange(db, `${month}-01`, `${month}-31`, { currencies: 'all' });
    const list = all.filter((r) => currencyOf(r) === 'HUF');
    const grouped = groupDays(all);
    return {
      days: grouped,
      monthTotal: sumTotals(list),
      todayTotal: sumTotals(list.filter((r) => r.date === today)),
      count: all.length,
      monthOthers: otherTotals(grouped.flatMap((d) => d.others)),
      // Transfers aren't spending (D113): one row here, the list on their own screen.
      transfers: summarizeTransfers(
        listByDateRange(db, `${month}-01`, `${month}-31`, { transfers: 'only' }),
      ),
    };
  }, [version, month, today]);

  const isOpen = (date: string) => openDate === date;
  const toggle = (date: string, open: boolean) => setOpenDate(open ? null : date);
  const changeMonth = (delta: number) => {
    setMonth((m) => shiftMonth(m, delta));
    setOpenDate(null);
    setFresh(null);
  };

  // Jump to any day (D90): open that month; if the day has expenses, open, scroll to and pop it.
  function pickDate() {
    const current = openDate && openDate.startsWith(month) ? openDate : null;
    openDatePicker({
      value: current ?? (month === thisMonth ? today : `${month}-01`),
      max: today,
      title: 'Go to a day',
      // A dot under each day that has expenses.
      markedDays: (m) => new Set(listByDateRange(db, `${m}-01`, `${m}-31`).map((r) => r.date)),
      onPick: openDay,
    });
  }

  // Open that month; if the day has expenses, open, scroll to and pop it.
  function openDay(iso: string) {
    const hasDay = listByDateRange(db, iso, iso).length > 0;
    setMonth(iso.slice(0, 7));
    setOpenDate(hasDay ? iso : null);
    setFresh((f) => (hasDay ? { id: '', date: iso, at: (f?.at ?? 0) + 1 } : null));
  }

  function backToThisMonth() {
    setMonth(thisMonth);
    setOpenDate(null);
    setFresh(null);
    scrollRef.current?.scrollTo({ y: 0, animated: true });
  }

  async function copyDay(day: HomeDay<StoredReceipt>) {
    await Clipboard.setStringAsync(day.logText);
    setCopied(day.date);
    showToast(`Copied ${formatLogDate(day.date)}`, 'ok');
    setTimeout(() => setCopied((d) => (d === day.date ? null : d)), 2000);
  }

  const sync = useSyncState();
  const [refreshing, setRefreshing] = useState(false);
  const scrollY = useSharedValue(0);

  async function onRefresh() {
    if (!sync.signedIn) {
      showToast('Sign in to Sync in Settings to sync phones');
      return;
    }
    setRefreshing(true);
    try {
      await syncNow();
      showToast('Synced', 'ok');
    } finally {
      setRefreshing(false);
    }
  }

  const atCurrent = month >= thisMonth;

  return (
    <View style={{ flex: 1 }}>
      <ScrollStatusBarShield scrollY={scrollY} threshold={20} color={c.card} />
      <ScrollView
        ref={scrollRef}
        contentContainerStyle={styles.container}
        scrollEventThrottle={16}
        onScroll={(e) => {
          scrollY.set(e.nativeEvent.contentOffset.y);
        }}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={() => void onRefresh()}
            tintColor={c.primary}
            colors={[c.primary]}
          />
        }
      >
        <HomeHero
          month={month}
          isThisMonth={month === thisMonth}
          atCurrent={atCurrent}
          monthTotal={monthTotal}
          monthOthers={monthOthers}
          todayTotal={todayTotal}
          count={count}
          dayCount={days.length}
          onPrev={() => changeMonth(-1)}
          onNext={() => changeMonth(1)}
          onPickDate={pickDate}
          onBackToThisMonth={backToThisMonth}
        />
        <View style={[styles.body, { backgroundColor: c.card, minHeight: screenHeight * 0.6 }]}>
          <ScanQueueList />

          <View style={[styles.heading, { backgroundColor: 'transparent' }]}>
            <Text style={styles.headingText}>Days</Text>
            <Text style={{ color: c.muted, fontSize: 14 }}>
              {monthLabel(month, { short: true })}
            </Text>
          </View>

          {transfers.count > 0 && (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Transfers in ${monthLabel(month)}, ${formatFt(transfers.total)}. Open transfers`}
              onPress={() => router.push({ pathname: '/transfers', params: { month } })}
              style={({ pressed }) => [
                styles.day,
                styles.dayHead,
                pressed && { backgroundColor: c.field },
              ]}
            >
              <IconBox tint={c.primarySoft}>
                <SymbolView
                  name={{ android: 'send_money', ios: 'paperplane', web: 'send_money' } as never}
                  tintColor={c.onPrimarySoft}
                  size={24}
                />
              </IconBox>
              <View style={[styles.flex, { backgroundColor: 'transparent', gap: 2 }]}>
                <Text style={styles.dayDate}>Transfers</Text>
                <Text style={{ color: c.muted, fontSize: 13 }} numberOfLines={1}>
                  {transfers.count} in {monthLabel(month, { short: true })}, not spending
                </Text>
              </View>
              <Text style={styles.dayTotal}>{formatFt(transfers.total)}</Text>
              <SymbolView
                name={
                  { android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never
                }
                tintColor={c.muted}
                size={22}
              />
            </Pressable>
          )}

          {days.length === 0 && (
            <EmptyStateGraphic
              kind="receipts"
              title={
                month === thisMonth ? 'No expenses this month yet' : 'No expenses in this month'
              }
              subtitle={
                month === thisMonth ? 'Tap + to scan a receipt or add one by hand.' : undefined
              }
            />
          )}

          {days.map((day) => {
            const open = isOpen(day.date);
            const isFreshDay = fresh?.date === day.date;
            return (
              <Pop
                key={day.date}
                trigger={isFreshDay ? fresh.at : null}
                onLayout={(y) => onDayLayout(day.date, y)}
                enter={
                  isFreshDay &&
                  day.receipts.length === 1 &&
                  day.receipts[0]?.receipt.id === fresh.id
                }
                style={[
                  styles.day,
                  open && { backgroundColor: c.canvas },
                  isFreshDay
                    ? { borderWidth: 1.5, borderColor: c.warn }
                    : open
                      ? { borderWidth: 1, borderColor: c.inputBorder }
                      : { borderWidth: 1, borderColor: 'transparent' },
                ]}
              >
                <Pressable
                  accessibilityRole="button"
                  accessibilityState={{ expanded: open }}
                  accessibilityLabel={`${formatLogDate(day.date)}, ${dayHeadline(day, monthTotal).main}`}
                  onPress={() => toggle(day.date, open)}
                  style={({ pressed }) => [styles.dayHead, pressed && { opacity: 0.7 }]}
                >
                  <IconBox tint={open ? c.primarySoft : undefined}>
                    <Text style={[styles.badgeDay, open && { color: c.onPrimarySoft }]}>
                      {day.date.slice(8)}
                    </Text>
                    <Text style={[styles.badgeWeek, { color: open ? c.onPrimarySoft : c.muted }]}>
                      {weekdayShort(day.date)}
                    </Text>
                  </IconBox>
                  <View style={[styles.flex, { backgroundColor: 'transparent', gap: 2 }]}>
                    <Text style={styles.dayDate}>
                      {day.date === today ? 'Today, ' : ''}
                      {formatLogDate(day.date)}
                    </Text>
                    <Text style={{ color: c.muted, fontSize: 14 }} numberOfLines={1}>
                      {day.stores.join(', ')}
                    </Text>
                  </View>
                  <View style={[styles.totalCol, { backgroundColor: 'transparent' }]}>
                    <Text style={styles.dayTotal}>{dayHeadline(day, monthTotal).main}</Text>
                    <Text style={{ color: c.muted, fontSize: 14 }}>
                      {dayHeadline(day, monthTotal).sub}
                    </Text>
                  </View>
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
                  <Animated.View
                    entering={FadeIn.duration(180)}
                    style={[styles.dayBody, { borderColor: c.inputBorder }]}
                  >
                    {day.receipts.map(({ receipt, body, total, currency }) => (
                      <Glow
                        key={`${receipt.id}-${fresh?.id === receipt.id ? fresh.at : 0}`}
                        active={fresh?.id === receipt.id}
                        color={c.warnBg}
                        style={styles.glow}
                      >
                        <Pressable
                          accessibilityRole="button"
                          accessibilityLabel={`${receipt.store}, ${lineTotalText(total, currency)}. Open expense`}
                          onPress={() =>
                            router.push({ pathname: '/receipt/[id]', params: { id: receipt.id } })
                          }
                          style={({ pressed }) => [
                            styles.line,
                            { backgroundColor: pressed ? c.card : 'transparent' },
                          ]}
                        >
                          <Text style={styles.lineText}>
                            <Text style={styles.store}>{receipt.store}</Text>
                            <Text style={{ color: c.muted }}>{' => '}</Text>
                            {body ? <Text>{body}</Text> : null}
                            {body ? <Text style={{ color: c.muted }}>{' = '}</Text> : null}
                            <Text style={styles.lineTotal}>{lineTotalText(total, currency)}</Text>
                            {receipt.walletKey ? (
                              <Text style={{ color: c.muted, fontSize: 12 }}>
                                {receipt.kind === 'manual' && !receipt.walletNoReceipt
                                  ? '   Wallet, no receipt yet'
                                  : '   Wallet'}
                              </Text>
                            ) : null}
                          </Text>
                        </Pressable>
                      </Glow>
                    ))}
                    <View style={[styles.footer, { backgroundColor: 'transparent' }]}>
                      <Text style={styles.footerTotal}>{dayTotalLines(day).join('\n')}</Text>
                      <Pressable
                        accessibilityRole="button"
                        onPress={() => void copyDay(day)}
                        hitSlop={10}
                      >
                        <Text style={{ color: c.link }}>
                          {copied === day.date ? 'Copied' : 'Copy day'}
                        </Text>
                      </Pressable>
                    </View>
                  </Animated.View>
                )}
              </Pop>
            );
          })}
        </View>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { paddingBottom: 0, flexGrow: 1 },
  body: {
    flexGrow: 1,
    borderTopLeftRadius: 24,
    borderTopRightRadius: 24,
    paddingHorizontal: 16,
    paddingTop: 24,
    paddingBottom: 56,
    gap: 6,
  },
  heading: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 8,
    marginBottom: 8,
  },
  headingText: { fontSize: 16, lineHeight: 20, fontWeight: '600' },
  flex: { flex: 1 },
  empty: { textAlign: 'center', marginTop: 20, fontSize: 14 },
  day: { borderRadius: 16, overflow: 'hidden' },
  dayHead: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 14,
    paddingVertical: 10,
    paddingHorizontal: 8,
    minHeight: 64,
    borderRadius: 16,
  },
  badgeDay: { fontSize: 16, lineHeight: 18, fontWeight: '600' },
  badgeWeek: { fontSize: 10, lineHeight: 12, textTransform: 'uppercase', fontWeight: '600' },
  dayDate: { fontSize: 16, lineHeight: 20, fontWeight: '600' },
  totalCol: { alignItems: 'flex-end' },
  dayTotal: { fontSize: 16, lineHeight: 20, fontWeight: '600' },
  dayBody: { borderTopWidth: StyleSheet.hairlineWidth, paddingHorizontal: 12, paddingBottom: 10 },
  line: { paddingVertical: 7, paddingHorizontal: 6, borderRadius: 8 },
  glow: { borderRadius: 8, marginHorizontal: -6 },
  lineText: { fontSize: 14, lineHeight: 20 },
  store: { fontWeight: '700' },
  lineTotal: { fontWeight: '600' },
  footer: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingTop: 8,
  },
  footerTotal: { fontSize: 14, fontWeight: '700' },
});
