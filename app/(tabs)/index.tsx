/**
 * Home (SPEC §2.1, reworked on the owner's request 2026-11-29, D86): a month card with the month
 * total (arrows step through months), Scan / Add expense, then one card per day: date on the
 * left, day total on the right. Tapping a day opens it into the owner's notes format
 * (`STORE => items = total`, then `TOTAL`); tapping a store opens that receipt.
 * After saving a receipt the app lands here with `?saved=<id>&date=<iso>` (D89): Home jumps to
 * that month, opens and scrolls to the day, pops its card and makes the new line glow.
 * Tapping the month title opens a calendar to jump to any day (D90); "Back to this month" returns.
 */
import * as Clipboard from 'expo-clipboard';
import { router, useLocalSearchParams } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { useEffect, useMemo, useRef, useState, type ComponentRef } from 'react';
import { Pressable, ScrollView, StyleSheet, useWindowDimensions } from 'react-native';

import { openDatePicker } from '@/components/dialogs';
import { Glow, Pop } from '@/components/Highlight';
import { ScanQueueList } from '@/components/ScanQueueList';
import { useBalance } from '@/hooks/useBalance';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { listByDateRange, type StoredReceipt } from '@/db/repository';
import { listNeedsReceipt } from '@/db/wallet';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import { groupDays, shareOfMonth, shiftMonth, weekdayShort, type HomeDay } from '@/lib/homeDays';
import { monthLabel, sumTotals } from '@/lib/insights';
import { formatAmount, formatFt } from '@/lib/money';
import { importReceiptsFromGallery, scanReceipt } from '@/media/scanner';
import { listWalletDuplicates, reviewWalletDuplicates } from '@/wallet/walletReview';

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

  const { days, monthTotal, todayTotal, count } = useMemo(() => {
    void version;
    const list = listByDateRange(db, `${month}-01`, `${month}-31`);
    const grouped = groupDays(list);
    return {
      days: grouped,
      monthTotal: sumTotals(list),
      todayTotal: sumTotals(list.filter((r) => r.date === today)),
      count: list.length,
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
    setTimeout(() => setCopied((d) => (d === day.date ? null : d)), 2000);
  }

  const needsReceipt = useMemo(() => {
    void version;
    return listNeedsReceipt(db).length;
  }, [version]);
  // Wallet payments that look like a receipt already saved (D100). `reviewed` re-reads after a
  // review, since "Keep both" answers aren't in the database.
  const [reviewed, setReviewed] = useState(0);
  const duplicates = useMemo(() => {
    void version;
    void reviewed;
    return listWalletDuplicates().length;
  }, [version, reviewed]);

  const [scanError, setScanError] = useState<string | null>(null);

  // Long receipt: several pages in one scan. Several receipts: pick them all from the gallery,
  // each photo becomes its own expense. Both join the queue shown below the buttons.
  async function scan() {
    setScanError(null);
    try {
      await scanReceipt();
    } catch (e) {
      setScanError(e instanceof Error ? e.message : String(e));
    }
  }

  async function fromGallery() {
    setScanError(null);
    await importReceiptsFromGallery();
  }
  const atCurrent = month >= thisMonth;

  return (
    <ScrollView ref={scrollRef} contentContainerStyle={styles.container}>
      <View style={[styles.monthCard, { backgroundColor: c.card, borderColor: c.border }]}>
        <BalanceHeader />
        <View style={[styles.divider, { backgroundColor: c.border }]} />
        <View style={[styles.monthRow, { backgroundColor: 'transparent' }]}>
          <ArrowButton direction="left" label="Previous month" onPress={() => changeMonth(-1)} />
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Expenses, ${monthLabel(month)}. Choose a date`}
            onPress={pickDate}
            hitSlop={8}
            style={({ pressed }) => [styles.monthTitleButton, pressed && { opacity: 0.6 }]}
          >
            <Text style={[styles.monthTitle, { color: c.muted }]}>
              Expenses in {monthLabel(month)}
            </Text>
            <SymbolView
              name={{ android: 'calendar_month', ios: 'calendar', web: 'calendar_month' } as never}
              tintColor={c.muted}
              size={18}
            />
          </Pressable>
          <ArrowButton
            direction="right"
            label="Next month"
            onPress={() => changeMonth(1)}
            disabled={atCurrent}
          />
        </View>
        <Text style={styles.monthTotal}>{formatFt(monthTotal)}</Text>
        <Text style={{ color: c.muted, fontSize: 13, textAlign: 'center' }}>
          {count} expense{count === 1 ? '' : 's'} on {days.length} day
          {days.length === 1 ? '' : 's'}
        </Text>
        {month === thisMonth ? (
          <Text style={{ color: c.muted, fontSize: 13, textAlign: 'center' }}>
            Today {formatFt(todayTotal)}
          </Text>
        ) : null}
        {month !== thisMonth && (
          <Pressable
            accessibilityRole="button"
            onPress={backToThisMonth}
            hitSlop={10}
            style={styles.backLink}
          >
            <Text style={{ color: c.link, fontSize: 14 }}>Back to this month</Text>
          </Pressable>
        )}
      </View>

      {/* Adding expenses lives on Home (D104, the Scan tab was removed). */}
      <Button label="Scan receipt" onPress={scan} style={styles.scan} />
      <View style={[styles.actions, { backgroundColor: 'transparent' }]}>
        <Button
          label="From gallery"
          kind="secondary"
          onPress={fromGallery}
          style={[styles.flex, styles.scan]}
        />
        <Button
          label="Add expense"
          kind="secondary"
          onPress={() => router.push('/expense/new')}
          style={[styles.flex, styles.scan]}
        />
      </View>
      {scanError ? <Text style={{ color: c.error }}>{scanError}</Text> : null}

      <ScanQueueList />

      {duplicates > 0 && (
        <BannerLink
          tone="warn"
          onPress={() => reviewWalletDuplicates(() => setReviewed((n) => n + 1))}
          text={
            duplicates === 1
              ? '1 Google Wallet payment looks like an expense you already saved, so it may be counted twice. Tap to review.'
              : `${duplicates} Google Wallet payments look like expenses you already saved, so they may be counted twice. Tap to review.`
          }
        />
      )}

      {needsReceipt > 0 && (
        <BannerLink
          tone="link"
          onPress={() => router.push('/settings/wallet')}
          text={`${needsReceipt} Google Wallet payment${needsReceipt === 1 ? '' : 's'} ${
            needsReceipt === 1 ? 'needs' : 'need'
          } a receipt`}
        />
      )}

      {days.length === 0 && (
        <Text style={[styles.empty, { color: c.muted }]}>
          {month === thisMonth
            ? 'No expenses this month yet. Scan a receipt to get started.'
            : 'No expenses in this month.'}
        </Text>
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
              isFreshDay && day.receipts.length === 1 && day.receipts[0]?.receipt.id === fresh.id
            }
            style={[
              styles.day,
              {
                backgroundColor: c.card,
                borderColor: isFreshDay ? c.warn : open ? c.primary : c.border,
              },
            ]}
          >
            <Pressable
              accessibilityRole="button"
              accessibilityState={{ expanded: open }}
              accessibilityLabel={`${formatLogDate(day.date)}, ${formatFt(day.total)}`}
              onPress={() => toggle(day.date, open)}
              style={({ pressed }) => [styles.dayHead, pressed && { opacity: 0.7 }]}
            >
              <View style={[styles.badge, { backgroundColor: c.field }]}>
                <Text style={styles.badgeDay}>{day.date.slice(8)}</Text>
                <Text style={[styles.badgeWeek, { color: c.muted }]}>{weekdayShort(day.date)}</Text>
              </View>
              <View style={[styles.flex, { backgroundColor: 'transparent', gap: 2 }]}>
                <Text style={styles.dayDate}>
                  {day.date === today ? 'Today, ' : ''}
                  {formatLogDate(day.date)}
                </Text>
                <Text style={{ color: c.muted, fontSize: 13 }} numberOfLines={1}>
                  {day.stores.join(', ')}
                </Text>
              </View>
              <View style={[styles.totalCol, { backgroundColor: 'transparent' }]}>
                <Text style={styles.dayTotal}>{formatFt(day.total)}</Text>
                <Text style={{ color: c.muted, fontSize: 12 }}>
                  {shareOfMonth(day.total, monthTotal)}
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
              <View style={[styles.dayBody, { borderColor: c.border }]}>
                {day.receipts.map(({ receipt, body, total }) => (
                  <Glow
                    key={`${receipt.id}-${fresh?.id === receipt.id ? fresh.at : 0}`}
                    active={fresh?.id === receipt.id}
                    color={c.warnBg}
                    style={styles.glow}
                  >
                    <Pressable
                      accessibilityRole="button"
                      accessibilityLabel={`${receipt.store}, ${formatFt(total)}. Open expense`}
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
                  <Text style={styles.footerTotal}>TOTAL - {formatAmount(day.total)} Ft</Text>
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
              </View>
            )}
          </Pop>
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

/**
 * Main balance at the top of Home's first card (D105, D106), above the month's expenses.
 * Tap for the details, Add money and Set balance.
 */
function BalanceHeader() {
  const c = usePalette();
  const summary = useBalance();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={
        summary ? `Main balance ${formatFt(summary.balance)}. Open` : 'Set your main balance'
      }
      onPress={() => router.push('/balance')}
      style={({ pressed }) => [styles.balance, pressed && { opacity: 0.7 }]}
    >
      <View style={[styles.balanceTitleRow, { backgroundColor: 'transparent' }]}>
        <Text style={[styles.monthTitle, { color: c.muted }]}>Main balance</Text>
        <SymbolView
          name={{ android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never}
          tintColor={c.muted}
          size={18}
        />
      </View>
      {summary ? (
        <Text style={[styles.big, summary.balance < 0 && { color: c.error }]}>
          {formatFt(summary.balance)}
        </Text>
      ) : (
        <Text style={{ color: c.link, fontSize: 20, textAlign: 'center' }}>Set your balance</Text>
      )}
    </Pressable>
  );
}

/** A tappable notice on Home: text on the left, a chevron on the right. */
function BannerLink({
  text,
  tone,
  onPress,
}: {
  text: string;
  tone: 'warn' | 'link';
  onPress: () => void;
}) {
  const c = usePalette();
  const color = tone === 'warn' ? c.warn : c.link;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={text}
      onPress={onPress}
      style={({ pressed }) => [
        styles.queue,
        styles.bannerRow,
        tone === 'warn'
          ? { borderColor: c.warn, backgroundColor: c.warnBg }
          : { borderColor: c.border, backgroundColor: c.card },
        pressed && { opacity: 0.7 },
      ]}
    >
      <Text style={{ color, flex: 1 }}>{text}</Text>
      <SymbolView
        name={{ android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never}
        tintColor={color}
        size={22}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 12, paddingBottom: 40 },
  flex: { flex: 1 },
  monthCard: { borderWidth: 1, borderRadius: 14, padding: 14, gap: 4 },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  monthTitleButton: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    minHeight: 40,
  },
  monthTitle: { fontSize: 15, textAlign: 'center' },
  backLink: { alignSelf: 'center', paddingTop: 6 },
  arrow: { width: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  big: { fontSize: 32, fontWeight: '700', textAlign: 'center' },
  actions: { flexDirection: 'row', gap: 10 },
  scan: { minHeight: 56 },
  queue: { borderWidth: 1, borderRadius: 8, padding: 12, minHeight: 44, justifyContent: 'center' },
  bannerRow: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  balance: { alignItems: 'center', gap: 2, paddingVertical: 6, minHeight: 44 },
  balanceTitleRow: { flexDirection: 'row', alignItems: 'center', gap: 4 },
  divider: { height: StyleSheet.hairlineWidth, marginVertical: 6 },
  monthTotal: { fontSize: 20, fontWeight: '700', textAlign: 'center' },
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
  totalCol: { alignItems: 'flex-end', gap: 2 },
  dayTotal: { fontSize: 17, fontWeight: '700' },
  dayBody: { borderTopWidth: StyleSheet.hairlineWidth, paddingHorizontal: 12, paddingBottom: 10 },
  line: { paddingVertical: 8, paddingHorizontal: 6, borderRadius: 6 },
  glow: { borderRadius: 6, marginHorizontal: -6 },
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
